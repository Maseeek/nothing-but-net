package com.nothingbutnet.live.ui.home

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import com.nothingbutnet.live.ui.components.Figures
import com.nothingbutnet.live.ui.components.TickDial
import com.nothingbutnet.live.ui.components.groupedGlass
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.nothingbutnet.live.data.SessionRepository
import com.nothingbutnet.live.data.auth.AuthRepository
import com.nothingbutnet.live.data.auth.AuthState
import com.nothingbutnet.live.domain.Session
import com.nothingbutnet.live.ui.components.ButtonStyle
import com.nothingbutnet.live.ui.components.CircleButton
import com.nothingbutnet.live.ui.components.Eyebrow
import com.nothingbutnet.live.ui.components.GlassCard
import com.nothingbutnet.live.ui.components.HeaderPill
import com.nothingbutnet.live.ui.components.Icons
import com.nothingbutnet.live.ui.components.NbnButton
import com.nothingbutnet.live.ui.components.PercentText
import com.nothingbutnet.live.ui.components.ShotStrip
import com.nothingbutnet.live.ui.components.TrendChart
import com.nothingbutnet.live.ui.components.Wordmark
import com.nothingbutnet.live.ui.components.glass
import com.nothingbutnet.live.ui.components.pressable
import com.nothingbutnet.live.ui.components.rememberSweep
import com.nothingbutnet.live.ui.components.riseIn
import com.nothingbutnet.live.ui.theme.Canvas
import com.nothingbutnet.live.ui.theme.Chalk
import com.nothingbutnet.live.ui.theme.Down
import com.nothingbutnet.live.ui.theme.Ember
import com.nothingbutnet.live.ui.theme.EmberLight
import com.nothingbutnet.live.ui.theme.GlassTint
import com.nothingbutnet.live.ui.theme.Silver
import com.nothingbutnet.live.ui.theme.Smoke
import com.nothingbutnet.live.ui.theme.Up
import com.nothingbutnet.live.ui.theme.scoreboard
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.roundToInt

data class HomeState(val loading: Boolean = true, val sessions: List<Session> = emptyList()) {
    val makes = sessions.sumOf { it.makes }
    val attempts = sessions.sumOf { it.attempts }
    val fg = if (attempts == 0) 0.0 else 100.0 * makes / attempts
    val trend = sessions.take(12).reversed().map { it.fg }
    val bestRun = sessions.maxOfOrNull { it.longestStreak } ?: 0

    /** FG% over the last five sessions against the whole history, once there is more history than that. */
    val recentChange: Double? = if (sessions.size <= RECENT) null else {
        val recent = sessions.take(RECENT)
        val a = recent.sumOf { it.attempts }
        if (a == 0) null else 100.0 * recent.sumOf { it.makes } / a - fg
    }

    companion object {
        const val RECENT = 5
    }
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repository: SessionRepository,
    private val auth: AuthRepository,
) : ViewModel() {
    val state: StateFlow<HomeState> = repository.sessions
        .map { HomeState(loading = false, sessions = it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState())

    /** Nothing on screen waits for this. */
    fun syncInBackground() {
        viewModelScope.launch {
            if (auth.state.first { it != AuthState.Unknown } is AuthState.SignedIn) repository.syncNow()
        }
    }
}

@Composable
fun HomeScreen(onStart: () -> Unit, onClip: (String) -> Unit, onSession: (Long) -> Unit, onSettings: () -> Unit) {
    val viewModel: HomeViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.syncInBackground() }
    HomeContent(state, onStart, onClip, onSession, onSettings)
}

@Composable
fun HomeContent(state: HomeState, onStart: () -> Unit, onClip: (String) -> Unit, onSession: (Long) -> Unit, onSettings: () -> Unit) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { onClip(it.toString()) } }
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    // The entrance plays once, for what is on screen when the page opens.
    var intro by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(1500)
        intro = false
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            Modifier.fillMaxSize().widthIn(max = 640.dp),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = insets.calculateTopPadding() + 8.dp,
                bottom = insets.calculateBottomPadding() + 132.dp,
            ),
        ) {
            item("nav") { NavPill(onSettings, Modifier.riseIn(0, intro)) }
            when {
                state.loading -> Unit
                state.sessions.isEmpty() -> {
                    item("welcome") { Welcome(Modifier.padding(top = 44.dp).riseIn(1, intro)) }
                    item("setup") { SetupCard(Modifier.padding(top = 36.dp).riseIn(2, intro)) }
                    item("steps") { Steps(Modifier.padding(top = 12.dp).riseIn(3, intro)) }
                }
                else -> {
                    item("hero") { Hero(state, intro, Modifier.padding(top = 20.dp).riseIn(1, intro)) }
                    item("figures") {
                        Figures(
                            listOf("${state.attempts}" to "Shots", "${state.bestRun}" to "Best run", "${state.sessions.size}" to "Sessions"),
                            Modifier.padding(top = 8.dp, bottom = 28.dp).riseIn(2, intro),
                        )
                    }
                    if (state.sessions.size > 1) item("trend") { FormCard(state.trend, Modifier.padding(bottom = 32.dp).riseIn(3, intro)) }
                    item("heading") { SectionTitle("Sessions", "${state.sessions.size}", Modifier.padding(start = 4.dp, end = 4.dp, bottom = 12.dp).riseIn(4, intro)) }
                    itemsIndexed(state.sessions, key = { _, s -> s.id }) { i, s ->
                        SessionRow(
                            s, i == 0, i == state.sessions.lastIndex, { onSession(s.id) },
                            Modifier.animateItem().riseIn(5 + minOf(i, 5), intro),
                        )
                    }
                }
            }
        }

        // Fades whatever scrolls up under the clock.
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(insets.calculateTopPadding() + 20.dp)
                .background(Brush.verticalGradient(0f to Canvas.copy(alpha = 0.85f), 1f to Color.Transparent)),
        )

        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(0f to Color.Transparent, 0.38f to Canvas.copy(alpha = 0.88f), 1f to Canvas.copy(alpha = 0.97f)))
                .padding(start = 16.dp, end = 16.dp, top = 36.dp, bottom = insets.calculateBottomPadding() + 14.dp)
                .widthIn(max = 600.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NbnButton("Start shooting", onStart, Modifier.weight(1f), icon = Icons.Play)
            NbnButton(
                "Clip",
                { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                style = ButtonStyle.SECONDARY,
                icon = Icons.Clip,
                description = "Analyse a clip",
            )
        }
    }
}

/** The website's floating glass nav: logo and name on the left, settings on the right. */
@Composable
private fun NavPill(onSettings: () -> Unit, modifier: Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .glass(CircleShape, GlassTint.copy(alpha = 0.55f))
            .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Wordmark(Modifier.weight(1f), size = 28.dp)
        CircleButton(Icons.Settings, "Settings", onSettings, size = 44.dp)
    }
}

@Composable
private fun Hero(state: HomeState, animate: Boolean, modifier: Modifier) {
    val sweep = rememberSweep(state.fg, animate)
    // The dial is open at the bottom; the change over recent sessions sits just under that gap.
    Box(modifier.fillMaxWidth().height(if (state.recentChange != null) 300.dp else 266.dp), contentAlignment = Alignment.TopCenter) {
        TickDial(sweep, Modifier.size(300.dp))
        Column(Modifier.padding(top = 86.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Eyebrow("All-time FG")
            PercentText((sweep.value * 100).roundToInt(), 84, Modifier.padding(top = 6.dp), hang = true)
            Text(
                "${state.makes} of ${state.attempts} made",
                Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = Silver,
            )
        }
        state.recentChange?.let { Delta(it, "last ${HomeState.RECENT}", Modifier.align(Alignment.BottomCenter)) }
    }
}

/** The website's .item-delta: green up, red down. */
@Composable
private fun Delta(change: Double, over: String, modifier: Modifier = Modifier) {
    val points = change.roundToInt()
    val color = when {
        points > 0 -> Up
        points < 0 -> Down
        else -> Silver
    }
    Row(
        modifier
            .semantics(mergeDescendants = true) {
                contentDescription = "${if (points >= 0) "Up" else "Down"} ${abs(points)} points over the $over sessions"
            }
            .clip(CircleShape)
            .background(color.copy(alpha = 0.10f))
            .border(1.dp, color.copy(alpha = 0.22f), CircleShape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            // Drawn, because Cal Sans has no triangles and a fallback font's would not match.
            if (points != 0) {
                Canvas(Modifier.size(width = 8.dp, height = 7.dp)) {
                    val tip = if (points > 0) 0f else size.height
                    val base = size.height - tip
                    drawPath(
                        androidx.compose.ui.graphics.Path().apply {
                            moveTo(size.width / 2, tip)
                            lineTo(size.width, base)
                            lineTo(0f, base)
                            close()
                        },
                        color,
                    )
                }
            }
            Text(
                if (points == 0) "• 0" else "${abs(points)}",
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = color,
            )
        }
        Text(over, style = MaterialTheme.typography.labelMedium, color = Silver)
    }
}

@Composable
private fun FormCard(trend: List<Double>, modifier: Modifier) {
    GlassCard(modifier.fillMaxWidth(), padding = PaddingValues(start = 20.dp, end = 18.dp, top = 18.dp, bottom = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Form", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge, color = Chalk)
            Text("Last ${trend.size} sessions", style = MaterialTheme.typography.labelMedium, color = Smoke)
        }
        TrendChart(trend, Modifier.padding(top = 10.dp))
    }
}

@Composable
private fun SectionTitle(title: String, count: String, modifier: Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineMedium, color = Chalk)
        Text(count, Modifier.padding(bottom = 3.dp), style = scoreboard(20), color = Smoke)
    }
}

@Composable
private fun SessionRow(session: Session, first: Boolean, last: Boolean, onClick: () -> Unit, modifier: Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .pressable(label = "Open session", onClick = onClick)
            .groupedGlass(first, last)
            .padding(start = 18.dp, end = 12.dp, top = 16.dp, bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(dayName(session.startedAt), style = MaterialTheme.typography.titleMedium, color = Chalk)
                if (session.synced) Icon(Icons.Cloud, "Synced", Modifier.size(14.dp), tint = Smoke)
            }
            Text(
                listOfNotNull(clockTime(session.startedAt), "${session.makes} of ${session.attempts} made").joinToString("  ·  "),
                Modifier.padding(top = 2.dp),
                style = MaterialTheme.typography.labelMedium,
                color = Smoke,
            )
            // The line above already says how many went in.
            if (session.shots.isNotEmpty()) ShotStrip(session.shots, Modifier.padding(top = 10.dp, end = 8.dp).clearAndSetSemantics { }, mark = 7.dp)
        }
        PercentText(session.fg.roundToInt(), 32, Modifier.padding(start = 12.dp))
        Icon(Icons.ChevronRight, null, Modifier.padding(start = 4.dp).size(18.dp), tint = Smoke.copy(alpha = 0.7f))
    }
}

/** First run: the website's hero, then how to set up. */
@Composable
private fun Welcome(modifier: Modifier) {
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        HeaderPill("Runs on your phone", dot = true, pulse = true)
        Text(
            buildAnnotatedString {
                append("Shoot. Track.\n")
                withStyle(SpanStyle(color = Ember, shadow = Shadow(Ember.copy(alpha = 0.6f), blurRadius = 48f))) { append("Improve.") }
            },
            Modifier.padding(top = 20.dp).semantics { heading() },
            style = MaterialTheme.typography.displayLarge.copy(fontSize = 54.sp, lineHeight = 56.sp),
            color = Chalk,
            textAlign = TextAlign.Center,
        )
        Text(
            "Prop your phone up beside the hoop and shoot. It watches the rim and calls every make and miss as it happens. No account, upload or connection needed.",
            Modifier.padding(top = 18.dp, start = 8.dp, end = 8.dp),
            style = MaterialTheme.typography.bodyLarge,
            color = Silver,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun SetupCard(modifier: Modifier) {
    GlassCard(modifier.fillMaxWidth(), radius = 28.dp) {
        Eyebrow("Where to put your phone")
        SetupDiagram(Modifier.padding(top = 14.dp))
    }
}

/** The three steps, joined by a line, in one pane. */
@Composable
private fun Steps(modifier: Modifier) {
    GlassCard(modifier.fillMaxWidth(), radius = 28.dp, padding = PaddingValues(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 6.dp)) {
        Eyebrow("How it works")
        Column(Modifier.padding(top = 18.dp)) {
            Step(1, "Side-on to the hoop", "Level with the shooter, looking across at the rim, somewhere it will not get knocked.", last = false)
            Step(2, "Line up the rim", "Drag two rings onto the ends of the rim, leaving out the bracket that holds it.", last = false)
            Step(3, "Shoot", "Every make and miss is called the moment it happens. You can fix any call afterwards, or analyse a clip you filmed before.", last = true)
        }
    }
}

@Composable
private fun Step(number: Int, title: String, body: String, last: Boolean) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).semantics(mergeDescendants = true) { }) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Ember.copy(alpha = 0.14f))
                    .border(1.dp, Ember.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text("$number", style = scoreboard(15), color = EmberLight)
            }
            if (!last) {
                Box(
                    Modifier
                        .padding(vertical = 6.dp)
                        .width(1.5.dp)
                        .weight(1f)
                        .background(Brush.verticalGradient(listOf(Ember.copy(alpha = 0.45f), Color.White.copy(alpha = 0.06f)))),
                )
            }
        }
        Column(Modifier.weight(1f).padding(start = 16.dp, top = 4.dp, bottom = 22.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Chalk)
            Text(body, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = Silver)
        }
    }
}

/** Where to stand the phone: level with the shooter, looking across at the hoop. */
@Composable
private fun SetupDiagram(modifier: Modifier) {
    androidx.compose.foundation.Canvas(
        modifier.fillMaxWidth().height(180.dp).semantics { contentDescription = "Stand the phone to the side, so it sees the hoop and the ball's path to it" },
    ) {
        val thin = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val floor = size.height - 12.dp.toPx()
        fun x(f: Float) = size.width * f
        drawLine(Color.White.copy(alpha = 0.12f), Offset(0f, floor), Offset(size.width, floor), 1.dp.toPx())
        // hoop: pole, board, rim and net
        val rimY = 58.dp.toPx()
        drawLine(Silver, Offset(x(0.94f), floor), Offset(x(0.94f), rimY), 3.dp.toPx(), StrokeCap.Round)
        drawLine(Silver, Offset(x(0.94f), rimY), Offset(x(0.88f), rimY), 3.dp.toPx(), StrokeCap.Round)
        drawLine(Chalk, Offset(x(0.88f), rimY - 40.dp.toPx()), Offset(x(0.88f), rimY + 4.dp.toPx()), 4.dp.toPx(), StrokeCap.Round)
        val rimL = x(0.875f) - 46.dp.toPx()
        drawLine(Ember.copy(alpha = 0.35f), Offset(rimL, rimY), Offset(x(0.875f), rimY), 10.dp.toPx(), StrokeCap.Round)
        drawLine(EmberLight, Offset(rimL, rimY), Offset(x(0.875f), rimY), 4.dp.toPx(), StrokeCap.Round)
        val net = Path().apply {
            for (i in 0..3) {
                val a = rimL + 46.dp.toPx() * i / 3
                moveTo(a, rimY)
                lineTo(rimL + 12.dp.toPx() + 22.dp.toPx() * i / 3, rimY + 34.dp.toPx())
            }
        }
        drawPath(net, Silver, style = thin)
        // the shot
        val arc = Path().apply {
            moveTo(x(0.12f), floor - 78.dp.toPx())
            quadraticTo(x(0.5f), -58.dp.toPx(), rimL + 23.dp.toPx(), rimY)
        }
        drawPath(arc, Ember, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 9.dp.toPx()))))
        drawCircle(Ember.copy(alpha = 0.3f), 16.dp.toPx(), Offset(x(0.12f), floor - 78.dp.toPx()))
        drawCircle(EmberLight, 9.dp.toPx(), Offset(x(0.12f), floor - 78.dp.toPx()))
        // the phone, and what it sees
        val phone = Offset(x(0.5f), floor)
        val view = Path().apply {
            moveTo(phone.x, phone.y - 34.dp.toPx())
            lineTo(x(0.2f), 8.dp.toPx())
            lineTo(x(0.98f), 8.dp.toPx())
            close()
        }
        drawPath(view, Brush.verticalGradient(listOf(Ember.copy(alpha = 0.02f), Ember.copy(alpha = 0.14f))))
        drawRoundRect(Color(0xFF191922), Offset(phone.x - 29.dp.toPx(), phone.y - 36.dp.toPx()), Size(58.dp.toPx(), 34.dp.toPx()), CornerRadius(6.dp.toPx()))
        drawRoundRect(Chalk, Offset(phone.x - 29.dp.toPx(), phone.y - 36.dp.toPx()), Size(58.dp.toPx(), 34.dp.toPx()), CornerRadius(6.dp.toPx()), style = thin)
        drawCircle(EmberLight, 4.dp.toPx(), Offset(phone.x, phone.y - 19.dp.toPx()))
    }
}

private val dayFormat = DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())
private val timeFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())

fun dayLabel(at: Long, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): String {
    val time = clockTime(at, zone) ?: return "Undated session"
    return "${dayName(at, today, zone)}, $time"
}

/** "Today", "Yesterday" or the date, without the time. */
fun dayName(at: Long, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): String {
    if (at <= 0) return "Undated session"
    val time = Instant.ofEpochMilli(at).atZone(zone)
    return when (time.toLocalDate()) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> dayFormat.format(time)
    }
}

/** The time of day, or null for a session with no date. */
fun clockTime(at: Long, zone: ZoneId = ZoneId.systemDefault()): String? =
    if (at <= 0) null else timeFormat.format(Instant.ofEpochMilli(at).atZone(zone))
