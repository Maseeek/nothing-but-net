package com.nothingbutnet.live.ui.live

import android.Manifest
import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.speech.tts.TextToSpeech
import android.view.HapticFeedbackConstants
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nothingbutnet.live.capture.CameraSource
import com.nothingbutnet.live.domain.Shot
import com.nothingbutnet.live.domain.percent
import com.nothingbutnet.live.ui.components.ButtonStyle
import com.nothingbutnet.live.ui.components.Glass
import com.nothingbutnet.live.ui.components.IconButton
import com.nothingbutnet.live.ui.components.Icons
import com.nothingbutnet.live.ui.components.NbnButton
import com.nothingbutnet.live.ui.components.ShotStrip
import com.nothingbutnet.live.ui.theme.Ash
import com.nothingbutnet.live.ui.theme.Bone
import com.nothingbutnet.live.ui.theme.Canvas
import com.nothingbutnet.live.ui.theme.EaseOut
import com.nothingbutnet.live.ui.theme.Ember
import com.nothingbutnet.live.ui.theme.EmberBright
import com.nothingbutnet.live.ui.theme.Scrim
import com.nothingbutnet.live.ui.theme.scoreboard
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun LiveScreen(onClose: () -> Unit, onFinished: (Long) -> Unit, viewModel: LiveViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings by viewModel.settings.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val view = LocalView.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }

    if (!state.isClip && !granted) {
        CameraPermission(onGranted = { granted = true }, onClose = onClose)
        return
    }

    KeepAwakeAndStill(running = state.stage == Stage.RUNNING && !state.isClip)

    // The camera reports here too, so a failure shows up in the same place as a bad clip.
    var cameraError by remember { mutableStateOf<String?>(null) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var camera by remember { mutableStateOf<CameraSource?>(null) }
    val placement = Placement.of(state.imageW, state.imageH, size.width, size.height, fill = !state.isClip)

    val say = rememberVoice(settings.voice)
    var flash by remember { mutableStateOf<Shot?>(null) }
    LaunchedEffect(Unit) {
        viewModel.calls.collect { shot ->
            flash = shot
            if (settings.haptics && !state.isClip) {
                view.performHapticFeedback(if (shot.made) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.REJECT)
            }
            val all = viewModel.state.value
            say("${if (shot.made) "Make" else "Miss"}. ${all.makes} for ${all.shots.size}")
        }
    }
    LaunchedEffect(flash) {
        if (flash != null) {
            delay(900)
            flash = null
        }
    }

    fun end() = viewModel.finish { id -> if (id != null) onFinished(id) else onClose() }
    BackHandler { if (state.stage == Stage.RUNNING || state.shots.isNotEmpty()) end() else onClose() }
    LaunchedEffect(state.stage, state.isClip) {
        if (state.isClip && state.stage == Stage.DONE && state.error == null && state.shots.isNotEmpty()) {
            delay(700)
            end()
        }
    }

    Box(Modifier.fillMaxSize().background(Canvas).onSizeChanged { size = it }) {
        if (state.isClip) ClipPicture(viewModel)
        else CameraPicture(viewModel, onReady = { camera = it }, onError = { cameraError = it })

        if (state.stage != Stage.AIM) TrackingOverlay(viewModel, placement, state.rim, Modifier.fillMaxSize())
        if (state.stage == Stage.AIM && state.rim != null && size != IntSize.Zero) {
            RimAimer(state.rim!!, placement, size, { viewModel.closeUp }, viewModel::aim, viewModel::moveRim, Modifier.fillMaxSize())
        }
        VerdictFlash(flash)

        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp)) {
            val error = cameraError ?: state.error
            when {
                error != null -> ErrorPanel(error, onClose = { if (state.shots.isEmpty()) onClose() else end() })
                state.stage == Stage.AIM -> AimPanel(
                    state,
                    onClose = { if (state.shots.isNotEmpty()) end() else onClose() },
                    onStart = {
                        state.rim?.let { rim ->
                            camera?.lockOn(placement.x((rim.leftX + rim.rightX) / 2), placement.y((rim.leftY + rim.rightY) / 2))
                        }
                        viewModel.start()
                    },
                )
                else -> Hud(
                    state = state,
                    stats = if (settings.showEngineStats) viewModel.stats else null,
                    voice = settings.voice,
                    onVoice = { viewModel.settings.update { it.copy(voice = !it.voice) } },
                    onAdjust = {
                        camera?.unlock()
                        viewModel.adjustRim()
                    },
                    onFlip = viewModel::flipLast,
                    onDrop = viewModel::dropLast,
                    onDismissMoved = viewModel::dismissCameraMoved,
                    onFinish = ::end,
                )
            }
        }
    }
}

@Composable
private fun CameraPicture(viewModel: LiveViewModel, onReady: (CameraSource) -> Unit, onError: (String) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = LocalView.current
    val preview = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    val source = remember { CameraSource(context.applicationContext, viewModel::onCameraFrame) }
    DisposableEffect(source) { onDispose { source.close() } }
    LaunchedEffect(source) {
        try {
            source.start(owner, preview)
            onReady(source)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            onError(e.message ?: "The camera could not be started.")
        }
    }
    // Not the configuration: turning the phone right over does not change that.
    DisposableEffect(source) {
        val displays = context.getSystemService(DisplayManager::class.java)
        fun update() = source.setRotation(view.display?.rotation ?: 0)
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(id: Int) = Unit
            override fun onDisplayRemoved(id: Int) = Unit
            override fun onDisplayChanged(id: Int) = update()
        }
        update()
        displays.registerDisplayListener(listener, null)
        onDispose { displays.unregisterDisplayListener(listener) }
    }
    AndroidView({ preview }, Modifier.fillMaxSize())
}

@Composable
private fun ClipPicture(viewModel: LiveViewModel) {
    val picture = viewModel.picture ?: return
    Image(picture.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
}

@Composable
private fun BoxScope.AimPanel(state: LiveState, onClose: () -> Unit, onStart: () -> Unit) {
    IconButton(Icons.Close, "Close", onClose, Modifier.align(Alignment.TopStart), overlay = true)
    val wide = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val label = when {
        state.shots.isNotEmpty() -> "Carry on"
        state.isClip -> "Analyse clip"
        else -> "Start"
    }
    val help = when {
        state.rim == null -> if (state.isClip) "Opening the clip." else "Starting the camera."
        state.rimIsSmall -> "The rim is small from here. Tracking works better from closer."
        wide || state.isClip -> "Drag the rings to the two ends of the rim, not its bracket."
        else -> "Stand the phone side-on to the hoop, somewhere it will not move. Drag the rings to the two ends of the rim itself, leaving out the bracket that holds it."
    }
    if (wide) {
        // Keep the picture clear: one line of help and the button, side by side.
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Glass(Modifier.weight(1f)) { Text(help, style = MaterialTheme.typography.bodyLarge, color = Bone) }
            NbnButton(label, onStart, Modifier.widthIn(min = 160.dp), enabled = state.rim != null)
        }
    } else {
        Column(
            Modifier.align(Alignment.BottomCenter).widthIn(max = 520.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Glass(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Line up the rim", style = MaterialTheme.typography.titleLarge, color = Bone)
                    Text(help, style = MaterialTheme.typography.bodyLarge, color = Bone.copy(alpha = 0.8f))
                }
            }
            NbnButton(label, onStart, Modifier.fillMaxWidth(), enabled = state.rim != null)
        }
    }
}

@Composable
private fun BoxScope.Hud(
    state: LiveState,
    stats: EngineStats?,
    voice: Boolean,
    onVoice: () -> Unit,
    onAdjust: () -> Unit,
    onFlip: () -> Unit,
    onDrop: () -> Unit,
    onDismissMoved: () -> Unit,
    onFinish: () -> Unit,
) {
    Glass(Modifier.align(Alignment.TopStart)) {
        Column {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("${state.makes}", style = scoreboard(88), color = Bone)
                Text("/${state.shots.size}", Modifier.padding(start = 2.dp, bottom = 6.dp), style = scoreboard(44), color = Ash)
            }
            Text(
                if (state.shots.isEmpty()) "Waiting for a shot" else (100.0 * state.makes / state.shots.size).percent(),
                style = MaterialTheme.typography.titleLarge,
                color = if (state.shots.isEmpty()) Ash else Bone,
            )
        }
    }

    Row(Modifier.align(Alignment.TopEnd), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!state.isClip) {
            IconButton(if (voice) Icons.VoiceOn else Icons.VoiceOff, if (voice) "Turn voice off" else "Turn voice on", onVoice, overlay = true)
            IconButton(Icons.Target, "Adjust the rim", onAdjust, overlay = true)
        }
        NbnButton(if (state.isClip && state.stage == Stage.RUNNING) "Stop" else "Finish", onFinish, style = ButtonStyle.OVERLAY)
    }

    if (stats != null) {
        Text(
            "${stats.fps.roundToInt()} fps, ${stats.micros.roundToInt()} µs a frame",
            Modifier.align(Alignment.CenterEnd).background(Scrim).padding(horizontal = 8.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            color = Bone,
        )
    }

    Column(
        Modifier.align(Alignment.BottomStart).widthIn(max = 460.dp).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (state.cameraMoved) {
            Glass(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("The camera moved. Check that the rim still lines up.", style = MaterialTheme.typography.bodyLarge, color = Bone)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NbnButton("Adjust rim", onAdjust)
                        NbnButton("It is fine", onDismissMoved, style = ButtonStyle.ON_GLASS)
                    }
                }
            }
        }
        if (state.tooSlow && !state.cameraMoved) {
            Glass(Modifier.fillMaxWidth()) {
                Text("The camera is running too slowly to trust the calls. More light usually fixes it.", style = MaterialTheme.typography.bodyLarge, color = Bone)
            }
        }
        if (state.isClip && state.stage == Stage.RUNNING) {
            Box(
                Modifier.fillMaxWidth().height(4.dp).drawBehind {
                    drawRect(Scrim)
                    drawRect(Ember, size = size.copy(width = size.width * state.progress))
                },
            )
        }
        if (state.isClip && state.stage == Stage.DONE && state.shots.isEmpty()) {
            Glass(Modifier.fillMaxWidth()) {
                Text("No shots found in this clip. Check that the rings were on the rim, then try again.", style = MaterialTheme.typography.bodyLarge, color = Bone)
            }
        }
        state.shots.lastOrNull()?.let { last ->
            Glass(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ShotStrip(state.shots, mark = 13.dp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            buildString {
                                append(if (last.made) "Make" else "Miss")
                                if (last.unsure) append(", not sure")
                                else if (last.releaseDeg > 0) append(", ${last.releaseDeg.roundToInt()}° release")
                            },
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium,
                            color = Bone,
                        )
                        NbnButton(if (last.made) "It missed" else "It went in", onFlip, style = ButtonStyle.ON_GLASS)
                        Spacer(Modifier.padding(4.dp))
                        IconButton(Icons.Trash, "That was not a shot", onDrop)
                    }
                }
            }
        }
    }
}

/** Readable from the free-throw line: the whole edge of the screen lights up. */
@Composable
private fun BoxScope.VerdictFlash(shot: Shot?) {
    var shown by remember { mutableStateOf<Shot?>(null) }
    LaunchedEffect(shot) { if (shot != null) shown = shot }
    AnimatedVisibility(
        visible = shot != null,
        modifier = Modifier.fillMaxSize(),
        enter = fadeIn(tween(80, easing = EaseOut)) + scaleIn(tween(160, easing = EaseOut), initialScale = 0.96f),
        exit = fadeOut(tween(160, easing = EaseOut)),
    ) {
        val made = shown?.made == true
        val color = if (made) EmberBright else Ash
        Box(
            Modifier.fillMaxSize().drawBehind {
                val edge = Brush.radialGradient(
                    0.55f to Color.Transparent,
                    1f to color.copy(alpha = if (made) 0.85f else 0.5f),
                    radius = size.maxDimension * 0.62f,
                )
                drawRect(edge)
            },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (made) "MAKE" else "MISS",
                Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                style = scoreboard(132),
                color = if (made) Color.White else Bone,
            )
        }
    }
}

@Composable
private fun BoxScope.ErrorPanel(message: String, onClose: () -> Unit) {
    Column(
        Modifier.align(Alignment.Center).widthIn(max = 420.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(message, style = MaterialTheme.typography.bodyLarge, color = Bone, textAlign = TextAlign.Center)
        NbnButton("Close", onClose, style = ButtonStyle.QUIET)
    }
}

@Composable
private fun CameraPermission(onGranted: () -> Unit, onClose: () -> Unit) {
    var refused by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) onGranted() else refused = true
    }
    LaunchedEffect(Unit) { ask.launch(Manifest.permission.CAMERA) }
    Column(
        Modifier.fillMaxSize().background(Canvas).windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text("Nothing But Net watches the rim through your camera", style = MaterialTheme.typography.headlineLarge, color = Bone)
        Text(
            if (refused) "Camera access is off. Turn it on in Android settings, under Apps, Nothing But Net Live, Permissions."
            else "Video is analysed on this phone and is never saved or uploaded.",
            style = MaterialTheme.typography.bodyLarge,
            color = Ash,
        )
        if (!refused) NbnButton("Allow camera", { ask.launch(Manifest.permission.CAMERA) })
        NbnButton("Back", onClose, style = ButtonStyle.QUIET)
    }
}

/** The screen must not sleep or turn while a session is running: the rim position depends on it. */
@Composable
private fun KeepAwakeAndStill(running: Boolean) {
    val activity = LocalContext.current as? Activity ?: return
    DisposableEffect(Unit) {
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    DisposableEffect(running) {
        if (running) activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED
        onDispose { activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }
}

/** Speech is only loaded once it is switched on. */
@Composable
private fun rememberVoice(enabled: Boolean): (String) -> Unit {
    val context = LocalContext.current
    var speech by remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(enabled) {
        val tts = if (enabled) TextToSpeech(context.applicationContext) {} else null
        speech = tts
        onDispose {
            tts?.shutdown()
            speech = null
        }
    }
    return { text -> speech?.speak(text, TextToSpeech.QUEUE_FLUSH, null, text) }
}
