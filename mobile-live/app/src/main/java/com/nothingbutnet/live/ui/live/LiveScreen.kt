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
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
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
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nothingbutnet.live.capture.CameraSource
import com.nothingbutnet.live.domain.Shot
import com.nothingbutnet.live.ui.components.ButtonStyle
import com.nothingbutnet.live.ui.components.CircleButton
import com.nothingbutnet.live.ui.components.Eyebrow
import com.nothingbutnet.live.ui.components.HeaderPill
import com.nothingbutnet.live.ui.components.IconWell
import com.nothingbutnet.live.ui.components.Icons
import com.nothingbutnet.live.ui.components.NbnButton
import com.nothingbutnet.live.ui.components.PulseDot
import com.nothingbutnet.live.ui.components.RollingNumber
import com.nothingbutnet.live.ui.components.ShotStrip
import com.nothingbutnet.live.ui.components.cameraGlass
import com.nothingbutnet.live.ui.components.shotMark
import com.nothingbutnet.live.ui.theme.Canvas
import com.nothingbutnet.live.ui.theme.CameraGlass
import com.nothingbutnet.live.ui.theme.Chalk
import com.nothingbutnet.live.ui.theme.Blaze
import com.nothingbutnet.live.ui.theme.Down
import com.nothingbutnet.live.ui.theme.EaseOut
import com.nothingbutnet.live.ui.theme.Ember
import com.nothingbutnet.live.ui.theme.EmberDeep
import com.nothingbutnet.live.ui.theme.EmberLight
import com.nothingbutnet.live.ui.theme.Gold
import com.nothingbutnet.live.ui.theme.Silver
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
    val front = settings.frontCamera && !state.isClip
    val hasFront = remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FRONT) }
    // The front camera's preview is mirrored and its frames are not, so the drawing over it is flipped
    // to match. Touches on the rings are flipped back by the same layer.
    val mirror = if (front) Modifier.graphicsLayer { scaleX = -1f } else Modifier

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
        else CameraPicture(
            viewModel,
            front,
            onReady = { camera = it },
            onError = { message ->
                cameraError = message
                // So the next session opens the camera that works rather than failing the same way.
                if (front) viewModel.settings.update { it.copy(frontCamera = false) }
            },
        )

        // Keeps the controls readable over a bright sky at the top and a bright floor at the bottom.
        Box(
            Modifier.fillMaxSize().drawBehind {
                drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.38f), 0.22f to Color.Transparent, 0.72f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.42f)))
            },
        )


        if (state.stage != Stage.AIM) TrackingOverlay(viewModel, placement, state.rim, Modifier.fillMaxSize().then(mirror))
        if (state.stage == Stage.AIM && state.rim != null && size != IntSize.Zero) {
            RimAimer(state.rim!!, placement, size, { viewModel.closeUp }, viewModel::aim, viewModel::moveRim, Modifier.fillMaxSize().then(mirror))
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
                            val x = placement.x((rim.leftX + rim.rightX) / 2)
                            camera?.lockOn(if (front) size.width - x else x, placement.y((rim.leftY + rim.rightY) / 2))
                        }
                        viewModel.start()
                    },
                    front = front,
                    onFlipCamera = if (!state.isClip && hasFront) viewModel::flipCamera else null,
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
private fun CameraPicture(viewModel: LiveViewModel, front: Boolean, onReady: (CameraSource) -> Unit, onError: (String) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = LocalView.current
    val preview = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    val source = remember { CameraSource(context.applicationContext, viewModel::onCameraFrame) }
    DisposableEffect(source) { onDispose { source.close() } }
    LaunchedEffect(source, front) {
        try {
            source.start(owner, preview, front)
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
internal fun BoxScope.AimPanel(
    state: LiveState,
    onClose: () -> Unit,
    onStart: () -> Unit,
    front: Boolean = false,
    onFlipCamera: (() -> Unit)? = null,
) {
    CircleButton(Icons.Close, "Close", onClose, Modifier.align(Alignment.TopStart), overlay = true)
    if (onFlipCamera != null) {
        CircleButton(
            Icons.SwitchCamera,
            if (front) "Use the back camera" else "Use the front camera",
            onFlipCamera,
            Modifier.align(Alignment.TopEnd),
            overlay = true,
        )
    }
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
            Row(
                Modifier.weight(1f).cameraGlass(CircleShape).padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(Icons.Target, EmberLight)
                Text(help, style = MaterialTheme.typography.bodyLarge, color = Chalk)
            }
            NbnButton(label, onStart, Modifier.widthIn(min = 170.dp), enabled = state.rim != null, icon = Icons.Play)
        }
    } else {
        Column(
            Modifier.align(Alignment.BottomCenter).widthIn(max = 520.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Panel {
                HeaderPill(if (state.isClip) "Clip" else "Set up", dot = true, pulse = state.rim == null)
                Text("Line up the rim", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.headlineMedium, color = Chalk)
                Text(help, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = Chalk.copy(alpha = 0.82f))
            }
            NbnButton(label, onStart, Modifier.fillMaxWidth(), enabled = state.rim != null, icon = Icons.Play)
        }
    }
}

@Composable
internal fun BoxScope.Hud(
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
    Score(state, Modifier.align(Alignment.TopStart))

    Row(Modifier.align(Alignment.TopEnd), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (!state.isClip) {
            CircleButton(if (voice) Icons.VoiceOn else Icons.VoiceOff, if (voice) "Turn voice off" else "Turn voice on", onVoice, overlay = true, active = voice)
            CircleButton(Icons.Target, "Adjust the rim", onAdjust, overlay = true)
        }
        NbnButton(if (state.isClip && state.stage == Stage.RUNNING) "Stop" else "Finish", onFinish, compact = true, style = if (state.isClip && state.stage == Stage.RUNNING) ButtonStyle.OVERLAY else ButtonStyle.PRIMARY)
    }

    if (stats != null) {
        Text(
            "${stats.fps.roundToInt()} fps · ${stats.micros.roundToInt()} µs a frame",
            Modifier.align(Alignment.CenterEnd).cameraGlass(CircleShape).padding(horizontal = 12.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = Chalk,
        )
    }

    Column(
        Modifier.align(Alignment.BottomStart).widthIn(max = 460.dp).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Banner(state.cameraMoved) {
            Notice(Icons.Alert, Gold, "The camera moved. Check that the rim still lines up.")
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NbnButton("Adjust rim", onAdjust, Modifier.weight(1f), compact = true, icon = Icons.Target)
                NbnButton("It is fine", onDismissMoved, Modifier.weight(1f), style = ButtonStyle.SECONDARY, compact = true)
            }
        }
        Banner(state.tooSlow && !state.cameraMoved) {
            Notice(Icons.Sun, Gold, "The camera is running too slowly to trust the calls. More light usually fixes it.")
        }
        if (state.isClip && state.stage == Stage.RUNNING) Progress(state.progress)
        Banner(state.isClip && state.stage == Stage.DONE && state.shots.isEmpty()) {
            Notice(Icons.Alert, Down, "No shots found in this clip. Check that the rings were on the rim, then try again.")
        }
        state.shots.lastOrNull()?.let { last ->
            Panel {
                ShotStrip(state.shots, mark = 11.dp, latest = true)
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Canvas(Modifier.size(16.dp)) { shotMark(center, size.minDimension / 2.4f, last.made) }
                    Text(
                        buildString {
                            append(if (last.made) "Make" else "Miss")
                            if (last.unsure) append(", not sure")
                            else if (last.releaseDeg > 0) append(" · ${last.releaseDeg.roundToInt()}° release")
                        },
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                        color = Chalk,
                    )
                    NbnButton(if (last.made) "It missed" else "It went in", onFlip, style = ButtonStyle.SECONDARY, compact = true)
                    CircleButton(Icons.Trash, "That was not a shot", onDrop, size = 44.dp)
                }
            }
        }
    }
}

/** The scoreboard: makes over attempts, rolling like a real one, with the percentage under it. */
@Composable
private fun Score(state: LiveState, modifier: Modifier) {
    Column(modifier.cameraGlass().padding(start = 18.dp, end = 20.dp, top = 12.dp, bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val running = state.stage == Stage.RUNNING
            PulseDot(if (running) Ember else Silver, pulse = running)
            Eyebrow(
                when {
                    state.isClip && running -> "Analysing"
                    state.isClip -> "Clip"
                    running -> "Live"
                    else -> "Paused"
                },
                color = Chalk,
            )
        }
        Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.Bottom) {
            RollingNumber(state.makes, scoreboard(76), Chalk)
            Text("/", Modifier.padding(start = 2.dp, bottom = 8.dp), style = scoreboard(36), color = Silver.copy(alpha = 0.6f))
            RollingNumber(state.shots.size, scoreboard(36), Silver, Modifier.padding(bottom = 8.dp))
        }
        Text(
            if (state.shots.isEmpty()) "Waiting for a shot" else "${(100.0 * state.makes / state.shots.size).roundToInt()}% made",
            style = MaterialTheme.typography.labelMedium,
            color = if (state.shots.isEmpty()) Silver else EmberLight,
        )
    }
}

@Composable
private fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().cameraGlass().padding(16.dp), content = content)
}

/** A notice that slides up from the bottom and back down when it is no longer true. */
@Composable
private fun ColumnScope.Banner(visible: Boolean, content: @Composable ColumnScope.() -> Unit) {
    AnimatedVisibility(
        visible,
        enter = fadeIn(tween(180)) + slideInVertically(tween(260, easing = EaseOut)) { it / 3 },
        exit = fadeOut(tween(140)) + slideOutVertically(tween(200, easing = EaseOut)) { it / 3 },
    ) { Panel(content = content) }
}

@Composable
private fun Notice(icon: ImageVector, tint: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        IconWell(icon, size = 36.dp, tint = tint)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Chalk)
    }
}

@Composable
private fun Progress(progress: Float) {
    val shown by animateFloatAsState(progress, tween(200), label = "progress")
    Box(
        Modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(CircleShape)
            .background(CameraGlass)
            .drawBehind {
                if (shown <= 0f) return@drawBehind
                val w = size.width * shown.coerceIn(0f, 1f)
                drawRoundRect(Ember.copy(alpha = 0.35f), size = size.copy(width = w), cornerRadius = CornerRadius(size.height / 2))
                drawRoundRect(
                    Brush.horizontalGradient(listOf(EmberDeep, EmberLight), endX = w.coerceAtLeast(1f)),
                    size = size.copy(width = w, height = size.height),
                    cornerRadius = CornerRadius(size.height / 2),
                )
            },
    )
}

@Composable
private fun Icon(icon: ImageVector, tint: Color) = androidx.compose.material3.Icon(icon, null, Modifier.size(20.dp), tint = tint)

/**
 * Readable from the free-throw line: the edge of the screen lights up, and the call appears as the
 * shot mark itself, huge. A make is the glowing ember ball, a miss the open ring.
 */
@Composable
internal fun BoxScope.VerdictFlash(shot: Shot?) {
    var shown by remember { mutableStateOf<Shot?>(null) }
    LaunchedEffect(shot) { if (shot != null) shown = shot }
    AnimatedVisibility(
        visible = shot != null,
        modifier = Modifier.fillMaxSize(),
        enter = fadeIn(tween(90, easing = EaseOut)) + scaleIn(spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.7f),
        exit = fadeOut(tween(200, easing = EaseOut)) + scaleOut(tween(200, easing = EaseOut), targetScale = 1.08f),
    ) {
        val made = shown?.made == true
        val color = if (made) Blaze else Color.White
        Box(
            Modifier.fillMaxSize().drawBehind {
                val edge = Brush.radialGradient(
                    0.55f to Color.Transparent,
                    0.86f to color.copy(alpha = if (made) 0.38f else 0.14f),
                    1f to color.copy(alpha = if (made) 0.85f else 0.35f),
                    radius = size.maxDimension * 0.62f,
                )
                drawRect(edge)
            },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Assertive },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Canvas(Modifier.size(168.dp)) {
                    val r = size.minDimension * 0.36f
                    val line = r * 0.16f
                    if (made) {
                        drawCircle(Brush.radialGradient(0.5f to Blaze.copy(alpha = 0.55f), 1f to Color.Transparent, center = center, radius = r * 1.9f), r * 1.9f)
                        drawCircle(
                            Brush.radialGradient(listOf(Color(0xFFFF8A4C), Ember, EmberDeep), center = center + Offset(-r * 0.35f, -r * 0.4f), radius = r * 1.7f),
                            r,
                        )
                        val tick = androidx.compose.ui.graphics.Path().apply {
                            moveTo(center.x - r * 0.42f, center.y + r * 0.02f)
                            lineTo(center.x - r * 0.12f, center.y + r * 0.32f)
                            lineTo(center.x + r * 0.46f, center.y - r * 0.30f)
                        }
                        drawPath(tick, Color.White, style = Stroke(line, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    } else {
                        drawCircle(Color.Black.copy(alpha = 0.35f), r)
                        drawCircle(Color.Black.copy(alpha = 0.35f), r, style = Stroke(line * 1.9f))
                        drawCircle(Color.White, r, style = Stroke(line))
                    }
                }
                Text(
                    if (made) "MAKE" else "MISS",
                    style = scoreboard(48).copy(
                        letterSpacing = 8.sp,
                        shadow = Shadow(if (made) Ember else Color.Black.copy(alpha = 0.7f), blurRadius = if (made) 40f else 24f),
                    ),
                    color = Chalk,
                )
            }
        }
    }
}

@Composable
private fun BoxScope.ErrorPanel(message: String, onClose: () -> Unit) {
    Column(
        Modifier.align(Alignment.Center).widthIn(max = 420.dp).fillMaxWidth().cameraGlass().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        IconWell(Icons.Alert, size = 52.dp, tint = Down)
        Text(message, style = MaterialTheme.typography.bodyLarge, color = Chalk, textAlign = TextAlign.Center)
        NbnButton("Close", onClose, Modifier.fillMaxWidth(), style = ButtonStyle.SECONDARY)
    }
}

@Composable
private fun CameraPermission(onGranted: () -> Unit, onClose: () -> Unit) {
    var refused by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) onGranted() else refused = true
    }
    LaunchedEffect(Unit) { ask.launch(Manifest.permission.CAMERA) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 520.dp).fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        ) {
            IconWell(Icons.Camera, size = 64.dp)
            HeaderPill("Stays on this phone", dot = true, modifier = Modifier.padding(top = 8.dp))
            Text("Nothing But Net watches the rim through your camera", style = MaterialTheme.typography.headlineLarge, color = Chalk)
            Text(
                if (refused) "Camera access is off. Turn it on in Android settings, under Apps, Nothing But Net Live, Permissions."
                else "Video is analysed on this phone and is never saved or uploaded.",
                style = MaterialTheme.typography.bodyLarge,
                color = Silver,
            )
            if (!refused) NbnButton("Allow camera", { ask.launch(Manifest.permission.CAMERA) }, Modifier.fillMaxWidth().padding(top = 8.dp), icon = Icons.Camera)
            NbnButton("Back", onClose, Modifier.fillMaxWidth(), style = ButtonStyle.SECONDARY)
        }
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
