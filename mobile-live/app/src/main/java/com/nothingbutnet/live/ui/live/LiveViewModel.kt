package com.nothingbutnet.live.ui.live

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nothingbutnet.live.capture.ClipSource
import com.nothingbutnet.live.capture.CloseUp
import com.nothingbutnet.live.capture.Magnifier
import com.nothingbutnet.live.data.SessionRepository
import com.nothingbutnet.live.data.local.Settings
import com.nothingbutnet.live.domain.Shot
import com.nothingbutnet.live.engine.EngineFrame
import com.nothingbutnet.live.engine.LumaFrame
import com.nothingbutnet.live.engine.Rim
import com.nothingbutnet.live.engine.ShotEngine
import com.nothingbutnet.live.engine.ShotEvent
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

enum class Stage { AIM, RUNNING, DONE }

data class LiveState(
    val isClip: Boolean,
    val stage: Stage = Stage.AIM,
    val imageW: Int = 0,
    val imageH: Int = 0,
    val rim: Rim? = null,
    val shots: List<Shot> = emptyList(),
    val cameraMoved: Boolean = false,
    /** Frames are arriving too slowly to follow a ball. Dim light does this. */
    val tooSlow: Boolean = false,
    val progress: Float = 0f,
    val error: String? = null,
    val sessionId: Long? = null,
) {
    val makes get() = shots.count { it.made }
    val rimIsSmall get() = rim != null && rim.rightX - rim.leftX < 28
}

class EngineStats(val micros: Float, val fps: Float)

@HiltViewModel
class LiveViewModel @Inject constructor(
    @ApplicationContext context: Context,
    saved: SavedStateHandle,
    private val sessions: SessionRepository,
    private val appScope: CoroutineScope,
    val settings: Settings,
) : ViewModel() {
    private val clip: ClipSource? = saved.get<String>("clip")?.let { ClipSource(context, Uri.parse(it)) }

    private val _state = MutableStateFlow(LiveState(isClip = clip != null))
    val state: StateFlow<LiveState> = _state

    /** Read only while drawing, so a new frame redraws the overlay without recomposing anything. */
    var frame by mutableStateOf<EngineFrame?>(null)
        private set
    var picture by mutableStateOf<Bitmap?>(null)
        private set
    var stats by mutableStateOf<EngineStats?>(null)
        private set

    /** A close-up of the ring being dragged, or null when neither is. */
    var closeUp by mutableStateOf<CloseUp?>(null)
        private set
    private val magnifier = Magnifier()

    @Volatile
    private var aimingLeft: Boolean? = null

    private val _calls = Channel<Shot>(Channel.BUFFERED)
    /** Each call the engine makes, for the flash, the buzz and the voice. */
    val calls = _calls.receiveAsFlow()

    private val engineLock = Any()
    private var engine: ShotEngine? = null
    private var clipJob: Job? = null
    private var saveJob: Job? = null
    private val saveLock = Mutex()
    private var startedAt = 0L
    private var firstNs = 0L
    private var lastNs = 0L
    private var micros = 0f
    private var interval = 0f
    private var count = 0

    init {
        clip?.let { source ->
            viewModelScope.launch {
                try {
                    val poster = source.poster()
                    picture = poster.bitmap
                    setImageSize(poster.width, poster.height)
                } catch (e: IOException) {
                    _state.update { it.copy(error = e.message) }
                }
            }
        }
    }

    private fun setImageSize(w: Int, h: Int) = _state.update {
        if (it.imageW == w && it.imageH == h) it
        else it.copy(
            imageW = w,
            imageH = h,
            rim = Rim(w * 0.42f, h * 0.38f, w * 0.58f, h * 0.38f),
        )
    }

    fun moveRim(rim: Rim) {
        _state.update { it.copy(rim = rim) }
        // A camera draws its own close-ups as frames arrive. A clip only has its first frame.
        if (clip != null) aim(aimingLeft)
    }

    /** True while the left ring is held, false for the right one, null when neither is. */
    fun aim(left: Boolean?) {
        aimingLeft = left
        val still = picture
        closeUp = if (left == null || clip == null || still == null) null else _state.value.run {
            rim?.let { magnifier.cut(still, still.width.toFloat() / imageW, if (left) it.leftX else it.rightX, if (left) it.leftY else it.rightY) }
        }
    }

    /** Called on the capture thread for every camera frame. */
    fun onCameraFrame(luma: LumaFrame) {
        val s = _state.value
        if (s.stage == Stage.AIM) {
            setImageSize(luma.uprightWidth, luma.uprightHeight)
            val left = aimingLeft
            val rim = _state.value.rim
            val cut = if (left == null || rim == null) null
            else magnifier.cut(luma, if (left) rim.leftX else rim.rightX, if (left) rim.leftY else rim.rightY)
            // The finger may have lifted while this was being cut.
            closeUp = if (aimingLeft == null) null else cut
        }
        if (s.stage == Stage.RUNNING) analyse(luma, 0f)
    }

    fun start() {
        val s = _state.value
        val rim = s.rim ?: return
        synchronized(engineLock) {
            val running = engine
            if (running != null) running.setRim(rim) else engine = ShotEngine(rim, settings.state.value.engineConfig())
        }
        _state.update { it.copy(stage = Stage.RUNNING, cameraMoved = false, error = null) }
        if (startedAt == 0L) startedAt = System.currentTimeMillis()
        if (clip != null && clipJob == null) clipJob = viewModelScope.launch { playClip(clip) }
    }

    private suspend fun playClip(source: ClipSource) {
        try {
            source.play(
                realTime = false,
                onFrame = { luma, progress -> analyse(luma, progress) },
                onPicture = { picture = it },
            )
            _state.update { it.copy(stage = Stage.DONE, progress = 1f) }
        } catch (e: IOException) {
            _state.update { it.copy(error = e.message, stage = Stage.DONE) }
        }
    }

    private fun analyse(luma: LumaFrame, progress: Float) {
        val result = synchronized(engineLock) { engine?.step(luma) } ?: return
        frame = result
        if (firstNs == 0L) firstNs = luma.timestampNs
        if (lastNs != 0L && luma.timestampNs > lastNs) {
            val dt = (luma.timestampNs - lastNs) / 1e9f
            interval = if (interval == 0f) dt else interval + 0.1f * (dt - interval)
        }
        lastNs = luma.timestampNs
        micros = if (micros == 0f) result.stepMicros else micros + 0.05f * (result.stepMicros - micros)
        if (++count % 15 == 0) {
            if (interval > 0) stats = EngineStats(micros, 1 / interval)
            if (clip != null) _state.update { it.copy(progress = progress) }
            // Clips are exempt: they are analysed at whatever rate they were filmed.
            else if (count > 45) _state.update { it.copy(tooSlow = 1 / interval < MIN_FPS) }
        }
        // A few frames of adjustment right after the start are normal.
        if (result.sceneChanged && count > 30 && clip == null) _state.update { it.copy(cameraMoved = true) }
        if (result.event != ShotEvent.NONE) {
            val shot = Shot(
                made = result.event == ShotEvent.MAKE,
                atMs = (luma.timestampNs - firstNs) / 1_000_000,
                releaseDeg = result.releaseDeg.toDouble(),
                entryDeg = result.entryDeg.toDouble(),
                confidence = result.confidence.toDouble(),
            )
            _state.update { it.copy(shots = it.shots + shot) }
            _calls.trySend(shot)
            save()
        }
    }

    fun adjustRim() = _state.update { it.copy(stage = Stage.AIM, cameraMoved = false) }

    /**
     * Swaps between the back and front cameras. The rim goes until the new camera's first frame puts
     * it back in the middle: the old position means nothing in a different picture.
     */
    fun flipCamera() {
        settings.update { it.copy(frontCamera = !it.frontCamera) }
        aimingLeft = null
        closeUp = null
        _state.update { it.copy(stage = Stage.AIM, imageW = 0, imageH = 0, rim = null, cameraMoved = false) }
    }

    fun dismissCameraMoved() = _state.update { it.copy(cameraMoved = false) }

    /** The engine called the last shot wrong. */
    fun flipLast() {
        _state.update { s ->
            val last = s.shots.lastOrNull() ?: return@update s
            s.copy(shots = s.shots.dropLast(1) + last.copy(made = !last.made, corrected = true))
        }
        save()
    }

    /** The last call was not a shot at all. */
    fun dropLast() {
        _state.update { it.copy(shots = it.shots.dropLast(1)) }
        save()
    }

    /**
     * Saves after every call, on the app's scope, so leaving the screen cannot lose a shot. The
     * session row is only created once there is a shot to put in it.
     */
    private fun save() {
        saveJob = appScope.launch {
            saveLock.withLock {
                val shots = _state.value.shots
                val id = _state.value.sessionId
                    ?: if (shots.isEmpty()) return@withLock else sessions.start(startedAt)
                _state.update { it.copy(sessionId = id) }
                sessions.saveShots(id, shots)
            }
        }
    }

    /** Ends the session. Calls back with its id, or null when there was nothing worth keeping. */
    fun finish(then: (Long?) -> Unit) {
        clipJob?.cancel()
        _state.update { it.copy(stage = Stage.DONE) }
        viewModelScope.launch {
            saveJob?.join()
            val s = _state.value
            if (s.shots.isEmpty()) {
                s.sessionId?.let { sessions.delete(it) }
                then(null)
            } else {
                then(s.sessionId)
            }
        }
    }

    private companion object {
        const val MIN_FPS = 14f
    }

    override fun onCleared() {
        synchronized(engineLock) {
            engine?.close()
            engine = null
        }
    }
}
