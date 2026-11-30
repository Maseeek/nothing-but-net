package com.nothingbutnet.live.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.nothingbutnet.live.data.SessionRepository
import com.nothingbutnet.live.data.auth.AuthRepository
import com.nothingbutnet.live.ui.components.ButtonStyle
import com.nothingbutnet.live.ui.components.Field
import com.nothingbutnet.live.ui.components.IconButton
import com.nothingbutnet.live.ui.components.Icons
import com.nothingbutnet.live.ui.components.NbnButton
import com.nothingbutnet.live.ui.theme.Ash
import com.nothingbutnet.live.ui.theme.Bone
import com.nothingbutnet.live.ui.theme.Canvas
import com.nothingbutnet.live.ui.theme.EmberBright
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AuthUi(val busy: Boolean = false, val error: String? = null, val notice: String? = null)

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val sessions: SessionRepository,
    private val appScope: CoroutineScope,
) : ViewModel() {
    private val _ui = MutableStateFlow(AuthUi())
    val ui: StateFlow<AuthUi> = _ui

    fun signIn(username: String, password: String, then: () -> Unit) = run {
        auth.signIn(username, password).fold(
            onSuccess = {
                appScope.launch { sessions.syncNow() }
                then()
                AuthUi()
            },
            onFailure = { AuthUi(error = it.message) },
        )
    }

    fun register(username: String, email: String, password: String, then: () -> Unit) = run {
        auth.register(username, email, password).fold(
            onSuccess = {
                then()
                AuthUi(notice = it)
            },
            onFailure = { AuthUi(error = it.message) },
        )
    }

    fun clear() {
        _ui.value = AuthUi()
    }

    private fun run(block: suspend () -> AuthUi) {
        if (_ui.value.busy) return
        _ui.value = AuthUi(busy = true)
        viewModelScope.launch { _ui.value = block() }
    }
}

@Composable
fun AuthScreen(onBack: () -> Unit) {
    val viewModel: AuthViewModel = hiltViewModel()
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    var creating by rememberSaveable { mutableStateOf(false) }
    var username by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    // Not saveable: a password should not be written to disk.
    var password by remember { mutableStateOf("") }
    val ready = username.isNotBlank() && password.isNotEmpty() && (!creating || email.contains('@'))

    fun submit() {
        if (!ready) return
        if (creating) viewModel.register(username, email, password) {
            creating = false
            password = ""
        } else viewModel.signIn(username, password, onBack)
    }

    Box(Modifier.fillMaxSize().background(Canvas), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .fillMaxSize()
                .widthIn(max = 520.dp)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            IconButton(Icons.Back, "Back", onBack, Modifier.offset(x = (-14).dp))
            Text(if (creating) "Create an account" else "Sign in", style = MaterialTheme.typography.headlineLarge, color = Bone)
            Text("Use your Nothing But Net website account. Sessions on this phone will be copied to it.", style = MaterialTheme.typography.bodyLarge, color = Ash)
            Field(
                username, { username = it }, "Username",
                options = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Next),
            )
            if (creating) {
                Field(email, { email = it }, "Email", options = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next))
            }
            Field(
                password, { password = it }, "Password",
                options = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                actions = KeyboardActions(onDone = { submit() }),
                transformation = PasswordVisualTransformation(),
            )
            (ui.error ?: ui.notice)?.let {
                Text(
                    it,
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (ui.error != null) EmberBright else Bone,
                )
            }
            NbnButton(
                when {
                    ui.busy -> "One moment"
                    creating -> "Create account"
                    else -> "Sign in"
                },
                ::submit,
                Modifier.fillMaxWidth(),
                enabled = ready && !ui.busy,
            )
            if (ui.busy) Text("The server can take up to a minute to wake up.", style = MaterialTheme.typography.bodyMedium, color = Ash)
            NbnButton(
                if (creating) "I already have an account" else "Create an account",
                {
                    creating = !creating
                    viewModel.clear()
                },
                Modifier.fillMaxWidth(),
                style = ButtonStyle.QUIET,
            )
        }
    }
}
