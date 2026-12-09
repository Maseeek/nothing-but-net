package com.nothingbutnet.live.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.nothingbutnet.live.BuildConfig
import com.nothingbutnet.live.data.SessionRepository
import com.nothingbutnet.live.data.SyncState
import com.nothingbutnet.live.data.auth.AuthRepository
import com.nothingbutnet.live.data.auth.AuthState
import com.nothingbutnet.live.data.local.Settings
import com.nothingbutnet.live.data.local.SettingsState
import com.nothingbutnet.live.ui.components.ButtonStyle
import com.nothingbutnet.live.ui.components.Eyebrow
import com.nothingbutnet.live.ui.components.GlassCard
import com.nothingbutnet.live.ui.components.IconWell
import com.nothingbutnet.live.ui.components.Icons
import com.nothingbutnet.live.ui.components.NbnButton
import com.nothingbutnet.live.ui.components.PulseDot
import com.nothingbutnet.live.ui.components.Rule
import com.nothingbutnet.live.ui.components.StepperRow
import com.nothingbutnet.live.ui.components.SwitchRow
import com.nothingbutnet.live.ui.components.TopBar
import com.nothingbutnet.live.ui.components.SystemBarScrims
import com.nothingbutnet.live.ui.components.riseIn
import com.nothingbutnet.live.ui.theme.Blaze
import com.nothingbutnet.live.ui.theme.Chalk
import com.nothingbutnet.live.ui.theme.Down
import com.nothingbutnet.live.ui.theme.Ember
import com.nothingbutnet.live.ui.theme.EmberDeep
import com.nothingbutnet.live.ui.theme.EmberLight
import com.nothingbutnet.live.ui.theme.Silver
import com.nothingbutnet.live.ui.theme.Smoke
import com.nothingbutnet.live.ui.theme.Up
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    val settings: Settings,
    private val auth: AuthRepository,
    private val sessions: SessionRepository,
) : ViewModel() {
    val account = auth.state
    val sync = sessions.sync

    fun syncNow() {
        viewModelScope.launch { sessions.syncNow() }
    }

    fun signOut() {
        viewModelScope.launch(Dispatchers.IO) { auth.signOut() }
    }
}

@Composable
fun SettingsScreen(onBack: () -> Unit, onSignIn: () -> Unit) {
    val viewModel: SettingsViewModel = hiltViewModel()
    val settings by viewModel.settings.state.collectAsStateWithLifecycle()
    val account by viewModel.account.collectAsStateWithLifecycle()
    val sync by viewModel.sync.collectAsStateWithLifecycle()
    SettingsContent(settings, account, sync, onBack, onSignIn, viewModel::signOut, viewModel::syncNow) { viewModel.settings.update(it) }
}

@Composable
fun SettingsContent(
    settings: SettingsState,
    account: AuthState,
    sync: SyncState,
    onBack: () -> Unit,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onSync: () -> Unit,
    onChange: ((SettingsState) -> SettingsState) -> Unit,
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            TopBar(null, onBack)
            Text("Settings", Modifier.padding(start = 4.dp, top = 14.dp, bottom = 22.dp).semantics { heading() }, style = MaterialTheme.typography.displayMedium, color = Chalk)

            AccountCard(account, sync, onSignIn, onSignOut, onSync, Modifier.riseIn(0))

            Section("Your hoop", Modifier.riseIn(1)) {
                SwitchRow("Mini hoop", "For toy and door hoops, where the ball is smaller next to the rim.", settings.miniHoop, { v -> onChange { it.copy(miniHoop = v) } }, Icons.Hoop)
                Rule()
                SwitchRow("Hoop has a net", "The net moving is how shots in front of or behind the rim get told apart.", settings.hasNet, { v -> onChange { it.copy(hasNet = v) } }, Icons.Ball)
            }

            Section("You", Modifier.riseIn(2)) {
                StepperRow(
                    "Height", "Used to work out release angles.", Icons.Height,
                    "${settings.heightCm} cm",
                    { onChange { it.copy(heightCm = (it.heightCm - 5).coerceAtLeast(110)) } },
                    { onChange { it.copy(heightCm = (it.heightCm + 5).coerceAtMost(230)) } },
                    "height",
                )
                Rule()
                StepperRow(
                    "Target release", "Shown on each angle chart.", Icons.Angle,
                    "${settings.targetRelease}°",
                    { onChange { it.copy(targetRelease = (it.targetRelease - 1).coerceAtLeast(40)) } },
                    { onChange { it.copy(targetRelease = (it.targetRelease + 1).coerceAtMost(65)) } },
                    "target release",
                )
            }

            Section("While you shoot", Modifier.riseIn(3)) {
                SwitchRow("Call out results", "Says make or miss and the score.", settings.voice, { v -> onChange { it.copy(voice = v) } }, Icons.VoiceOn)
                Rule()
                SwitchRow("Vibrate on each shot", null, settings.haptics, { v -> onChange { it.copy(haptics = v) } }, Icons.Vibrate)
                Rule()
                SwitchRow("Show engine speed", "Frames a second and time spent on each frame.", settings.showEngineStats, { v -> onChange { it.copy(showEngineStats = v) } }, Icons.Gauge)
            }

            Text(
                "Nothing But Net Live ${BuildConfig.VERSION_NAME}\nTracking runs on this phone. Video is never saved or uploaded.",
                Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 28.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = Smoke,
                textAlign = TextAlign.Center,
            )
        }
        SystemBarScrims()
    }
}

@Composable
private fun AccountCard(
    account: AuthState,
    sync: SyncState,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onSync: () -> Unit,
    modifier: Modifier,
) {
    GlassCard(modifier.fillMaxWidth(), radius = 28.dp) {
        when (account) {
            is AuthState.SignedIn -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Avatar(account.account.username)
                    Column(Modifier.weight(1f)) {
                        Text(account.account.username, style = MaterialTheme.typography.titleLarge, color = Chalk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            when (sync) {
                                SyncState.Idle -> PulseDot(Up, pulse = false, size = 6.dp)
                                SyncState.Syncing -> PulseDot(EmberLight, size = 6.dp)
                                is SyncState.Failed -> PulseDot(Down, pulse = false, size = 6.dp)
                            }
                            Text(
                                when (sync) {
                                    SyncState.Idle -> "Syncs when you are online"
                                    SyncState.Syncing -> "Syncing"
                                    is SyncState.Failed -> "Sync failed"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = Silver,
                            )
                        }
                    }
                }
                val detail = when (sync) {
                    SyncState.Syncing -> "The server can take a minute to wake up."
                    is SyncState.Failed -> sync.message
                    SyncState.Idle -> null
                }
                if (detail != null) {
                    Text(detail, Modifier.padding(top = 14.dp), style = MaterialTheme.typography.bodyMedium, color = Smoke)
                }
                Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NbnButton("Sync now", onSync, Modifier.weight(1f), style = ButtonStyle.SECONDARY, enabled = sync != SyncState.Syncing, icon = Icons.Sync, compact = true)
                    NbnButton("Sign out", onSignOut, Modifier.weight(1f), style = ButtonStyle.SECONDARY, icon = Icons.SignOut, compact = true)
                }
            }
            else -> {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    IconWell(Icons.Cloud, size = 46.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Sync with the website", style = MaterialTheme.typography.titleLarge, color = Chalk)
                        Text(
                            "Everything works without an account. Sign in to copy your sessions to the Nothing But Net website.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Silver,
                        )
                    }
                }
                NbnButton("Sign in", onSignIn, Modifier.fillMaxWidth().padding(top = 16.dp), trailing = Icons.ChevronRight, compact = true)
            }
        }
    }
}

/** The website's .user-avatar-placeholder: an ember gradient disc, here with the first letter. */
@Composable
private fun Avatar(name: String) {
    Box(
        Modifier
            .size(54.dp)
            .shadow(14.dp, CircleShape, ambientColor = Ember, spotColor = Ember)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(Blaze, Ember, EmberDeep))),
        contentAlignment = Alignment.Center,
    ) {
        Text(name.take(1).uppercase(), style = MaterialTheme.typography.headlineMedium, color = Chalk)
    }
}

@Composable
private fun Section(title: String, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.padding(top = 28.dp)) {
        Eyebrow(title, Modifier.padding(start = 6.dp, bottom = 10.dp).semantics { heading() }, color = Smoke)
        GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), content = content)
    }
}
