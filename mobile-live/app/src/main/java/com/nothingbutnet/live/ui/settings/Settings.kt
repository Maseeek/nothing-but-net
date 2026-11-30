package com.nothingbutnet.live.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.nothingbutnet.live.data.SessionRepository
import com.nothingbutnet.live.data.SyncState
import com.nothingbutnet.live.data.auth.AuthRepository
import com.nothingbutnet.live.data.auth.AuthState
import com.nothingbutnet.live.data.local.Settings
import com.nothingbutnet.live.data.local.SettingsState
import com.nothingbutnet.live.ui.components.ButtonStyle
import com.nothingbutnet.live.ui.components.IconButton
import com.nothingbutnet.live.ui.components.Icons
import com.nothingbutnet.live.ui.components.NbnButton
import com.nothingbutnet.live.ui.components.NbnSwitch
import com.nothingbutnet.live.ui.components.SettingRow
import com.nothingbutnet.live.ui.components.Stepper
import com.nothingbutnet.live.ui.theme.Ash
import com.nothingbutnet.live.ui.theme.Bone
import com.nothingbutnet.live.ui.theme.Canvas
import com.nothingbutnet.live.ui.theme.Line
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
                Text("Settings", Modifier.offset(x = (-8).dp), style = MaterialTheme.typography.headlineMedium, color = Bone)
            }

            Heading("Account")
            when (account) {
                is AuthState.SignedIn -> {
                    Text("Signed in as ${account.account.username}", style = MaterialTheme.typography.titleMedium, color = Bone)
                    Text(
                        when (sync) {
                            SyncState.Idle -> "Sessions sync when you are online."
                            SyncState.Syncing -> "Syncing. The server can take a minute to wake up."
                            is SyncState.Failed -> sync.message
                        },
                        Modifier.padding(top = 2.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Ash,
                    )
                    Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NbnButton("Sync now", onSync, style = ButtonStyle.QUIET, enabled = sync != SyncState.Syncing)
                        NbnButton("Sign out", onSignOut, style = ButtonStyle.QUIET)
                    }
                }
                else -> {
                    Text(
                        "Everything works without an account. Sign in to copy your sessions to the Nothing But Net website.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = Ash,
                    )
                    NbnButton("Sign in", onSignIn, Modifier.padding(top = 14.dp), style = ButtonStyle.QUIET)
                }
            }

            Heading("Your hoop")
            SettingRow("Mini hoop", "For toy and door hoops, where the ball is smaller next to the rim.") {
                NbnSwitch(settings.miniHoop, { v -> onChange { it.copy(miniHoop = v) } }, "Mini hoop")
            }
            Divider()
            SettingRow("Hoop has a net", "The net moving is how shots in front of or behind the rim get told apart.") {
                NbnSwitch(settings.hasNet, { v -> onChange { it.copy(hasNet = v) } }, "Hoop has a net")
            }

            Heading("You")
            SettingRow("Height", "Used to estimate your release angle.") {
                Stepper(
                    "${settings.heightCm} cm",
                    { onChange { it.copy(heightCm = (it.heightCm - 5).coerceAtLeast(110)) } },
                    { onChange { it.copy(heightCm = (it.heightCm + 5).coerceAtMost(230)) } },
                    "height",
                )
            }
            Divider()
            SettingRow("Target release") {
                Stepper(
                    "${settings.targetRelease}°",
                    { onChange { it.copy(targetRelease = (it.targetRelease - 1).coerceAtLeast(40)) } },
                    { onChange { it.copy(targetRelease = (it.targetRelease + 1).coerceAtMost(65)) } },
                    "target release",
                )
            }

            Heading("While you shoot")
            SettingRow("Call out results", "Says make or miss and the score.") {
                NbnSwitch(settings.voice, { v -> onChange { it.copy(voice = v) } }, "Call out results")
            }
            Divider()
            SettingRow("Vibrate on each shot") {
                NbnSwitch(settings.haptics, { v -> onChange { it.copy(haptics = v) } }, "Vibrate on each shot")
            }
            Divider()
            SettingRow("Show engine speed", "Frames a second and time spent on each frame.") {
                NbnSwitch(settings.showEngineStats, { v -> onChange { it.copy(showEngineStats = v) } }, "Show engine speed")
            }
            Box(Modifier.padding(bottom = 24.dp))
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, Modifier.padding(top = 32.dp, bottom = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge, color = Bone)
}

@Composable
private fun Divider() = HorizontalDivider(color = Line)
