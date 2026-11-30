package com.nothingbutnet.live.ui.session

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
import com.nothingbutnet.live.domain.percent
import com.nothingbutnet.live.ui.components.AngleChart
import com.nothingbutnet.live.ui.components.ButtonStyle
import com.nothingbutnet.live.ui.components.IconButton
import com.nothingbutnet.live.ui.components.Icons
import com.nothingbutnet.live.ui.components.NbnButton
import com.nothingbutnet.live.ui.components.ShotGrid
import com.nothingbutnet.live.ui.home.dayLabel
import com.nothingbutnet.live.ui.theme.Ash
import com.nothingbutnet.live.ui.theme.Bone
import com.nothingbutnet.live.ui.theme.Canvas
import com.nothingbutnet.live.ui.theme.Line
import com.nothingbutnet.live.ui.theme.scoreboard
import dagger.hilt.android.lifecycle.HiltViewModel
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
    } ?: Box(Modifier.fillMaxSize().background(Canvas))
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
    val shot = selected?.let { session.shots.getOrNull(it) }
    Box(Modifier.fillMaxSize().background(Canvas), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(Icons.Back, "Back", onBack, Modifier.offset(x = (-14).dp))
                Text(dayLabel(session.startedAt), Modifier.offset(x = (-8).dp), style = MaterialTheme.typography.titleMedium, color = Ash)
            }
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.Bottom) {
                Text("${session.makes}", style = scoreboard(152), color = Bone)
                Text("/${session.attempts}", Modifier.padding(start = 4.dp, bottom = 10.dp), style = scoreboard(72), color = Ash)
            }
            Text(
                "${session.fg.percent()} made, longest run ${session.longestStreak}",
                Modifier.padding(top = 2.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = Ash,
            )

            if (session.shots.isNotEmpty()) {
                Heading("Every shot")
                ShotGrid(session.shots, selected, { selected = if (selected == it) null else it }, Modifier.offset(x = (-12).dp))
                if (shot == null) {
                    val unsure = session.shots.count { it.unsure }
                    Text(
                        when (unsure) {
                            0 -> "Tap a shot to see it or correct the call."
                            1 -> "Tap a shot to see it or correct the call. The one with a line under it was too close to call for certain."
                            else -> "Tap a shot to see it or correct the call. The $unsure with a line under them were too close to call for certain."
                        },
                        Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Ash,
                    )
                } else {
                    val index = selected!!
                    Text(describe(index, shot), Modifier.padding(top = 4.dp, bottom = 12.dp), style = MaterialTheme.typography.bodyLarge, color = Bone)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NbnButton(if (shot.made) "Change to miss" else "Change to make", { onFlip(index) }, style = ButtonStyle.QUIET)
                        NbnButton("Not a shot", {
                            selected = null
                            onRemove(index)
                        }, style = ButtonStyle.QUIET)
                    }
                }
            }

            if (session.averageRelease > 0) {
                Heading("Release angle")
                AngleChart(session.shots, target)
                Text(
                    "Estimated from the ball's flight. Makes are above the line and misses below.",
                    Modifier.padding(top = 10.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Ash,
                )
                Stat("Average release", session.averageRelease.degrees(), Modifier.padding(top = 12.dp))
                Stat("Makes", session.averageMakeRelease.degrees())
                Stat("Misses", session.averageMissRelease.degrees())
            }

            Heading("Missed one?")
            Text("Add a shot the camera did not see.", style = MaterialTheme.typography.bodyMedium, color = Ash)
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NbnButton("Add a make", { onAdd(true) }, style = ButtonStyle.QUIET)
                NbnButton("Add a miss", { onAdd(false) }, style = ButtonStyle.QUIET)
            }

            Row(Modifier.padding(top = 40.dp, bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (confirmDelete) {
                    NbnButton("Delete for good", onDelete)
                    NbnButton("Keep it", { confirmDelete = false }, style = ButtonStyle.QUIET)
                } else {
                    NbnButton("Delete session", { confirmDelete = true }, style = ButtonStyle.QUIET, icon = Icons.Trash)
                }
            }
        }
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

@Composable
private fun Heading(text: String) {
    Text(text, Modifier.padding(top = 36.dp, bottom = 10.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge, color = Bone)
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = Ash)
            Text(value, style = scoreboard(30), color = Bone)
        }
        HorizontalDivider(color = Line)
    }
}
