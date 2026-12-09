package com.nothingbutnet.live.ui.session

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import com.nothingbutnet.live.ui.components.Figures
import com.nothingbutnet.live.ui.components.pressable
import com.nothingbutnet.live.ui.home.clockTime
import com.nothingbutnet.live.ui.home.dayName
import com.nothingbutnet.live.ui.theme.Down
import com.nothingbutnet.live.ui.theme.Smoke
import com.nothingbutnet.live.ui.theme.Up
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.nothingbutnet.live.data.SessionRepository
import com.nothingbutnet.live.data.local.Settings
import com.nothingbutnet.live.domain.Session
import com.nothingbutnet.live.domain.Shot
import com.nothingbutnet.live.domain.degrees
import com.nothingbutnet.live.ui.components.AngleChart
import com.nothingbutnet.live.ui.components.ButtonStyle
import com.nothingbutnet.live.ui.components.Eyebrow
import com.nothingbutnet.live.ui.components.TickDial
import com.nothingbutnet.live.ui.components.GlassCard
import com.nothingbutnet.live.ui.components.HeaderPill
import com.nothingbutnet.live.ui.components.Icons
import com.nothingbutnet.live.ui.components.NbnButton
import com.nothingbutnet.live.ui.components.PercentText
import com.nothingbutnet.live.ui.components.Rule
import com.nothingbutnet.live.ui.components.ShotGrid
import com.nothingbutnet.live.ui.components.TopBar
import com.nothingbutnet.live.ui.components.SystemBarScrims
import com.nothingbutnet.live.ui.components.rememberSweep
import com.nothingbutnet.live.ui.components.riseIn
import com.nothingbutnet.live.ui.components.shotMark
import com.nothingbutnet.live.ui.theme.Chalk
import com.nothingbutnet.live.ui.theme.EmberLight
import com.nothingbutnet.live.ui.theme.Gold
import com.nothingbutnet.live.ui.theme.Silver
import com.nothingbutnet.live.ui.theme.scoreboard
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

@HiltViewModel
class SessionViewModel @Inject constructor(
    saved: SavedStateHandle,
    private val repository: SessionRepository,
    val settings: Settings,
) : ViewModel() {
    private val id = checkNotNull(saved.get<Long>("id"))
    val session = repository.session(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun flip(index: Int) = edit { shots ->
        shots.mapIndexed { i, s -> if (i == index) s.copy(made = !s.made, corrected = true) else s }
    }

    fun remove(index: Int) = edit { shots -> shots.filterIndexed { i, _ -> i != index } }

    /** For a shot the engine did not see. It has no angle. */
    fun add(made: Boolean) = edit { shots -> shots + Shot(made, shots.lastOrNull()?.atMs ?: 0, corrected = true) }

    private fun edit(change: (List<Shot>) -> List<Shot>) {
        val current = session.value ?: return
        viewModelScope.launch { repository.saveShots(id, change(current.shots)) }
    }

    fun delete(then: () -> Unit) {
        viewModelScope.launch {
            repository.delete(id)
            then()
        }
    }
}

@Composable
fun SessionScreen(onBack: () -> Unit) {
    val viewModel: SessionViewModel = hiltViewModel()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val settings by viewModel.settings.state.collectAsStateWithLifecycle()
    session?.let {
        SessionContent(it, settings.targetRelease, onBack, viewModel::flip, viewModel::remove, viewModel::add) { viewModel.delete(onBack) }
    } ?: Box(Modifier.fillMaxSize())
}

@Composable
fun SessionContent(
    session: Session,
    target: Int,
    onBack: () -> Unit,
    onFlip: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onAdd: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var intro by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(1400)
        intro = false
    }
    val shot = selected?.let { session.shots.getOrNull(it) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            TopBar(null, onBack) {
                if (session.synced) HeaderPill("Synced", dot = true, color = Up)
            }
            Column(Modifier.padding(start = 4.dp, top = 14.dp).riseIn(0, intro)) {
                Text(dayName(session.startedAt), Modifier.semantics { heading() }, style = MaterialTheme.typography.displayMedium, color = Chalk)
                Text(
                    listOfNotNull(clockTime(session.startedAt), if (session.attempts == 1) "1 shot" else "${session.attempts} shots").joinToString("  ·  "),
                    Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Smoke,
                )
            }

            Hero(session, intro, Modifier.padding(top = 18.dp).riseIn(1, intro))
            Figures(
                listOf("${session.makes}" to "Makes", "${session.misses}" to "Misses", "${session.longestStreak}" to "Best run"),
                Modifier.padding(top = 4.dp, bottom = 28.dp).riseIn(2, intro),
            )

            GlassCard(Modifier.fillMaxWidth().animateContentSize(tween(240)).riseIn(3, intro), padding = PaddingValues(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Shots", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge, color = Chalk)
                    Legend(session.shots.any { it.unsure })
                }
                if (session.shots.isNotEmpty()) {
                    Text("Tap one to check or correct it.", Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium, color = Smoke)
                    ShotGrid(session.shots, selected, { selected = if (selected == it) null else it }, Modifier.padding(top = 12.dp))
                    AnimatedContent(
                        targetState = selected?.takeIf { shot != null },
                        transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) },
                        label = "shot",
                    ) { index ->
                        if (index == null) {
                            val unsure = session.shots.count { it.unsure }
                            if (unsure > 0) {
                                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Canvas(Modifier.size(8.dp)) { drawCircle(Gold) }
                                    Text(
                                        if (unsure == 1) "One call was too close to be certain." else "$unsure calls were too close to be certain.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Silver,
                                    )
                                }
                            }
                        } else {
                            val picked = session.shots[index]
                            Column(
                                Modifier
                                    .padding(top = 12.dp)
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(Color.White.copy(alpha = 0.04f))
                                    .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(18.dp))
                                    .padding(14.dp),
                            ) {
                                Text(describe(index, picked), style = MaterialTheme.typography.bodyLarge, color = Chalk)
                                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    NbnButton(if (picked.made) "Make it a miss" else "Make it a make", { onFlip(index) }, Modifier.weight(1f), style = ButtonStyle.SECONDARY, compact = true)
                                    NbnButton("Not a shot", {
                                        selected = null
                                        onRemove(index)
                                    }, style = ButtonStyle.SECONDARY, compact = true, icon = Icons.Trash)
                                }
                            }
                        }
                    }
                } else {
                    Text("This session came from the website without its shot list.", Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium, color = Smoke)
                }
                Rule(Modifier.padding(top = 16.dp))
                Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Missed one?", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Chalk)
                    NbnButton("Make", { onAdd(true) }, style = ButtonStyle.SECONDARY, compact = true, icon = Icons.Plus, description = "Add a make")
                    NbnButton("Miss", { onAdd(false) }, style = ButtonStyle.SECONDARY, compact = true, icon = Icons.Plus, description = "Add a miss")
                }
            }

            if (session.averageRelease > 0) {
                GlassCard(Modifier.fillMaxWidth().padding(top = 12.dp).riseIn(4, intro), padding = PaddingValues(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 20.dp)) {
                    Text("Release angle", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, color = Chalk)
                    Text("Estimated from the ball's flight. Makes above the line, misses below.", Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium, color = Smoke)
                    AngleChart(session.shots, target, Modifier.padding(top = 14.dp))
                    Rule(Modifier.padding(top = 16.dp))
                    Row(Modifier.fillMaxWidth().padding(top = 16.dp)) {
                        Mini("Average", session.averageRelease.degrees(), Modifier.weight(1f))
                        Mini("Makes", session.averageMakeRelease.degrees(), Modifier.weight(1f))
                        Mini("Misses", session.averageMissRelease.degrees(), Modifier.weight(1f))
                    }
                }
            }

            AnimatedContent(
                targetState = confirmDelete,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                modifier = Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 20.dp),
                contentAlignment = Alignment.Center,
                label = "delete",
            ) { confirming ->
                if (confirming) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            if (session.synced) "This removes it from this phone. The copy on the website is not touched." else "This removes it from this phone for good.",
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Silver,
                            textAlign = TextAlign.Center,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            NbnButton("Keep it", { confirmDelete = false }, Modifier.weight(1f), style = ButtonStyle.SECONDARY)
                            NbnButton("Delete", onDelete, Modifier.weight(1f), style = ButtonStyle.DANGER_SOLID, icon = Icons.Trash)
                        }
                    }
                } else {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Row(
                            Modifier
                                .pressable(label = "Delete session") { confirmDelete = true }
                                .padding(horizontal = 20.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Trash, null, Modifier.size(18.dp), tint = Down)
                            Text("Delete session", style = MaterialTheme.typography.labelLarge.copy(fontSize = 16.sp), color = Down)
                        }
                    }
                }
            }
        }
        SystemBarScrims()
    }
}

@Composable
private fun Hero(session: Session, animate: Boolean, modifier: Modifier) {
    val sweep = rememberSweep(session.fg, animate)
    Box(modifier.fillMaxWidth().height(268.dp), contentAlignment = Alignment.TopCenter) {
        TickDial(sweep, Modifier.size(260.dp), ticks = 50, length = 14.dp)
        Column(Modifier.padding(top = 78.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Eyebrow("Field goal")
            PercentText((sweep.value * 100).roundToInt(), 72, Modifier.padding(top = 4.dp), hang = true)
        }
    }
}

/** What the marks mean, drawn with the marks themselves. */
@Composable
private fun Legend(unsure: Boolean, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        LegendItem("Make") { shotMark(center, size.minDimension / 2.6f, true) }
        LegendItem("Miss") { shotMark(center, size.minDimension / 2.6f, false) }
        if (unsure) LegendItem("Check") { drawCircle(Gold, size.minDimension / 3.2f, center) }
    }
}

@Composable
private fun LegendItem(label: String, mark: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.size(14.dp), onDraw = mark)
        Text(label, style = MaterialTheme.typography.labelMedium, color = Silver)
    }
}

@Composable
private fun Mini(label: String, value: String, modifier: Modifier) {
    Column(modifier.semantics(mergeDescendants = true) { }) {
        Eyebrow(label)
        Text(value, Modifier.padding(top = 6.dp), style = scoreboard(26), color = if (label == "Average") EmberLight else Chalk)
    }
}

private fun describe(index: Int, shot: Shot) = buildString {
    append("Shot ${index + 1}. ")
    append(if (shot.made) "Made" else "Missed")
    if (shot.releaseDeg > 0) append(", ${shot.releaseDeg.roundToInt()}° release")
    if (shot.entryDeg > 0) append(", ${shot.entryDeg.roundToInt()}° into the rim")
    append(". ")
    if (shot.corrected) append("You corrected this one.")
    else if (shot.unsure) append("Too close to call for certain, so check this one.")
}
