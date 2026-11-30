package com.nothingbutnet.live.ui.home

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.nothingbutnet.live.data.SessionRepository
import com.nothingbutnet.live.data.auth.AuthRepository
import com.nothingbutnet.live.data.auth.AuthState
import com.nothingbutnet.live.domain.Session
import com.nothingbutnet.live.domain.percent
import com.nothingbutnet.live.ui.components.ButtonStyle
import com.nothingbutnet.live.ui.components.IconButton
import com.nothingbutnet.live.ui.components.Icons
import com.nothingbutnet.live.ui.components.NbnButton
import com.nothingbutnet.live.ui.components.ShotStrip
import com.nothingbutnet.live.ui.components.TrendChart
import com.nothingbutnet.live.ui.components.pressable
import com.nothingbutnet.live.ui.theme.Ash
import com.nothingbutnet.live.ui.theme.Bone
import com.nothingbutnet.live.ui.theme.Canvas
import com.nothingbutnet.live.ui.theme.Ember
import com.nothingbutnet.live.ui.theme.EmberBright
import com.nothingbutnet.live.ui.theme.Line
import com.nothingbutnet.live.ui.theme.scoreboard
import dagger.hilt.android.lifecycle.HiltViewModel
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

data class HomeState(val loading: Boolean = true, val sessions: List<Session> = emptyList()) {
    val makes = sessions.sumOf { it.makes }
    val attempts = sessions.sumOf { it.attempts }
    val fg = if (attempts == 0) 0.0 else 100.0 * makes / attempts
    val trend = sessions.take(12).reversed().map { it.fg }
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
    Box(Modifier.fillMaxSize().background(Canvas), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            Modifier.fillMaxSize().widthIn(max = 640.dp),
            contentPadding = PaddingValues(
                start = 20.dp, end = 20.dp,
                top = insets.calculateTopPadding() + 8.dp,
                bottom = insets.calculateBottomPadding() + 180.dp,
            ),
        ) {
            item("top") { TopBar(onSettings) }
            when {
                state.loading -> Unit
                state.sessions.isEmpty() -> item("empty") { Empty() }
                else -> {
                    item("hero") { Hero(state) }
                    if (state.sessions.size > 1) item("trend") { TrendChart(state.trend, Modifier.padding(top = 20.dp, bottom = 12.dp)) }
                    item("heading") {
                        Text("Sessions", Modifier.padding(top = 20.dp, bottom = 4.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge, color = Bone)
                    }
                    items(state.sessions, key = { it.id }) { SessionRow(it) { onSession(it.id) } }
                }
            }
        }
        // Keeps the clock and battery readable over whatever scrolls behind them.
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(insets.calculateTopPadding() + 12.dp)
                .background(Brush.verticalGradient(0.7f to Canvas, 1f to Color.Transparent)),
        )
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(0f to Color.Transparent, 0.3f to Canvas))
                .padding(start = 20.dp, end = 20.dp, top = 40.dp, bottom = insets.calculateBottomPadding() + 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            NbnButton("Start shooting", onStart, Modifier.fillMaxWidth().widthIn(max = 600.dp))
            NbnButton(
                "Analyse a clip",
                { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                Modifier.fillMaxWidth().widthIn(max = 600.dp),
                style = ButtonStyle.QUIET,
                icon = Icons.Clip,
            )
        }
    }
}

@Composable
private fun TopBar(onSettings: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).semantics(mergeDescendants = true) { contentDescription = "Nothing But Net" }) {
            Text("nothing", style = MaterialTheme.typography.titleLarge, color = Bone)
            Text("but", style = MaterialTheme.typography.titleLarge, color = EmberBright)
            Text("net", style = MaterialTheme.typography.titleLarge, color = Bone)
        }
        IconButton(Icons.Settings, "Settings", onSettings, Modifier.offset(x = 12.dp))
    }
}

@Composable
private fun Hero(state: HomeState) {
    Column(Modifier.padding(top = 20.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(state.fg.percent().dropLast(1), Modifier.offset(x = (-8).dp), style = scoreboard(176), color = Bone)
            Text("%", Modifier.padding(bottom = 14.dp, start = 4.dp), style = scoreboard(64), color = EmberBright)
        }
        Text(
            "${state.makes} of ${state.attempts} shots made",
            Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.bodyLarge,
            color = Ash,
        )
    }
}

@Composable
private fun SessionRow(session: Session, onClick: () -> Unit) {
    Column(Modifier.pressable(label = "Open session", onClick = onClick)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(dayLabel(session.startedAt), style = MaterialTheme.typography.titleMedium, color = Bone)
                    if (session.synced) Icon(Icons.Cloud, "Synced", Modifier.padding(top = 1.dp).widthIn(max = 16.dp), tint = Ash)
                }
                if (session.shots.isNotEmpty()) ShotStrip(session.shots, Modifier.padding(end = 20.dp))
                else Text("${session.makes} of ${session.attempts} made", style = MaterialTheme.typography.labelMedium, color = Ash)
            }
            Text(session.fg.percent(), style = scoreboard(40), color = Bone)
        }
        HorizontalDivider(color = Line)
    }
}

@Composable
private fun Empty() {
    Column(Modifier.padding(top = 48.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Prop your phone up beside the hoop and shoot.", style = scoreboard(52).copy(letterSpacing = MaterialTheme.typography.headlineLarge.letterSpacing), color = Bone)
        Text(
            "It watches the rim and calls every make and miss as it happens. No account, upload or connection needed.",
            style = MaterialTheme.typography.bodyLarge,
            color = Ash,
        )
        SetupDiagram(Modifier.padding(top = 28.dp))
    }
}

/** Where to stand the phone: level with the shooter, looking across at the hoop. */
@Composable
private fun SetupDiagram(modifier: Modifier) {
    androidx.compose.foundation.Canvas(
        modifier.fillMaxWidth().height(190.dp).semantics { contentDescription = "Stand the phone to the side, so it sees the hoop and the ball's path to it" },
    ) {
        val thin = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val floor = size.height - 14.dp.toPx()
        fun x(f: Float) = size.width * f
        drawLine(Line, Offset(0f, floor), Offset(size.width, floor), 1.dp.toPx())
        // hoop: pole, board, rim and net
        val rimY = 62.dp.toPx()
        drawLine(Ash, Offset(x(0.94f), floor), Offset(x(0.94f), rimY), 3.dp.toPx(), StrokeCap.Round)
        drawLine(Ash, Offset(x(0.94f), rimY), Offset(x(0.88f), rimY), 3.dp.toPx(), StrokeCap.Round)
        drawLine(Bone, Offset(x(0.88f), rimY - 40.dp.toPx()), Offset(x(0.88f), rimY + 4.dp.toPx()), 4.dp.toPx(), StrokeCap.Round)
        val rimL = x(0.875f) - 46.dp.toPx()
        drawLine(EmberBright, Offset(rimL, rimY), Offset(x(0.875f), rimY), 4.dp.toPx(), StrokeCap.Round)
        val net = Path().apply {
            for (i in 0..3) {
                val a = rimL + 46.dp.toPx() * i / 3
                moveTo(a, rimY)
                lineTo(rimL + 12.dp.toPx() + 22.dp.toPx() * i / 3, rimY + 34.dp.toPx())
            }
        }
        drawPath(net, Ash, style = thin)
        // the shot
        val arc = Path().apply {
            moveTo(x(0.12f), floor - 78.dp.toPx())
            quadraticTo(x(0.5f), -58.dp.toPx(), rimL + 23.dp.toPx(), rimY)
        }
        drawPath(arc, Ember, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 9.dp.toPx()))))
        drawCircle(EmberBright, 9.dp.toPx(), Offset(x(0.12f), floor - 78.dp.toPx()))
        // the phone, and what it sees
        val phone = Offset(x(0.5f), floor)
        val view = Path().apply {
            moveTo(phone.x, phone.y - 34.dp.toPx())
            lineTo(x(0.2f), 8.dp.toPx())
            lineTo(x(0.98f), 8.dp.toPx())
            close()
        }
        drawPath(view, Brush.verticalGradient(listOf(Bone.copy(alpha = 0.02f), Bone.copy(alpha = 0.10f))))
        drawRoundRect(Canvas, Offset(phone.x - 29.dp.toPx(), phone.y - 36.dp.toPx()), Size(58.dp.toPx(), 34.dp.toPx()), CornerRadius(5.dp.toPx()))
        drawRoundRect(Bone, Offset(phone.x - 29.dp.toPx(), phone.y - 36.dp.toPx()), Size(58.dp.toPx(), 34.dp.toPx()), CornerRadius(5.dp.toPx()), style = thin)
        drawCircle(EmberBright, 4.dp.toPx(), Offset(phone.x, phone.y - 19.dp.toPx()))
    }
}

private val dayFormat = DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())
private val timeFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())

fun dayLabel(at: Long, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): String {
    if (at <= 0) return "Undated session"
    val time = Instant.ofEpochMilli(at).atZone(zone)
    val day = when (time.toLocalDate()) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> dayFormat.format(time)
    }
    return "$day, ${timeFormat.format(time)}"
}
