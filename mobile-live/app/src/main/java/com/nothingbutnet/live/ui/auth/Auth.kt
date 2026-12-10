package com.nothingbutnet.live.ui.auth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.PaddingValues
import com.nothingbutnet.live.ui.theme.EmberLight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.nothingbutnet.live.R
import com.nothingbutnet.live.data.SessionRepository
import com.nothingbutnet.live.data.auth.AuthRepository
import com.nothingbutnet.live.ui.components.Field
import com.nothingbutnet.live.ui.components.GlassCard
import com.nothingbutnet.live.ui.components.Icons
import com.nothingbutnet.live.ui.components.NbnButton
import com.nothingbutnet.live.ui.components.TopBar
import com.nothingbutnet.live.ui.components.pressable
import com.nothingbutnet.live.ui.components.riseIn
import com.nothingbutnet.live.ui.theme.Chalk
import com.nothingbutnet.live.ui.theme.Down
import com.nothingbutnet.live.ui.theme.Silver
import com.nothingbutnet.live.ui.theme.Smoke
import com.nothingbutnet.live.ui.theme.Up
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
    AuthContent(
        ui,
        onBack,
        onSignIn = { username, password -> viewModel.signIn(username, password, onBack) },
        onRegister = viewModel::register,
        onClear = viewModel::clear,
    )
}

@Composable
fun AuthContent(
    ui: AuthUi,
    onBack: () -> Unit,
    onSignIn: (username: String, password: String) -> Unit,
    onRegister: (username: String, email: String, password: String, then: () -> Unit) -> Unit,
    onClear: () -> Unit,
    startCreating: Boolean = false,
) {
    var creating by rememberSaveable { mutableStateOf(startCreating) }
    var username by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    // Not saveable: a password should not be written to disk.
    var password by remember { mutableStateOf("") }
    var reveal by remember { mutableStateOf(false) }
    val ready = username.isNotBlank() && password.isNotEmpty() && (!creating || email.contains('@'))

    fun submit() {
        if (!ready) return
        if (creating) onRegister(username, email, password) {
            creating = false
            password = ""
        } else onSignIn(username, password)
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .fillMaxSize()
                .widthIn(max = 520.dp)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            TopBar(null, onBack)
            GlassCard(
                Modifier.fillMaxWidth().padding(top = 20.dp).animateContentSize(tween(220)).riseIn(0),
                radius = 28.dp,
                padding = PaddingValues(start = 22.dp, end = 22.dp, top = 30.dp, bottom = 24.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Image(painterResource(R.drawable.nbn_logo), null, Modifier.size(60.dp))
                        Text(
                            if (creating) "Create your account" else "Welcome back",
                            Modifier.padding(top = 16.dp).semantics { heading() },
                            style = MaterialTheme.typography.headlineLarge,
                            color = Chalk,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            if (creating) "Your sessions on this phone will be copied to your new Nothing But Net account."
                            else "Sign in with your Nothing But Net website account. Sessions on this phone are copied to it.",
                            Modifier.padding(top = 8.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Silver,
                            textAlign = TextAlign.Center,
                        )
                    }
                    Field(
                        username, { username = it }, "Username",
                        icon = Icons.User,
                        options = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Next),
                    )
                    AnimatedVisibility(
                        creating,
                        enter = fadeIn(tween(200)) + expandVertically(tween(220)),
                        exit = fadeOut(tween(120)) + shrinkVertically(tween(200)),
                    ) {
                        Field(email, { email = it }, "Email", icon = Icons.Mail, options = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next))
                    }
                    Field(
                        password, { password = it }, "Password",
                        icon = Icons.Lock,
                        options = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                        actions = KeyboardActions(onDone = { submit() }),
                        transformation = if (reveal) VisualTransformation.None else PasswordVisualTransformation(),
                        trailing = {
                            Box(
                                Modifier
                                    .semantics { contentDescription = if (reveal) "Hide password" else "Show password" }
                                    .pressable { reveal = !reveal }
                                    .size(48.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(if (reveal) Icons.EyeOff else Icons.Eye, null, Modifier.size(20.dp), tint = Smoke)
                            }
                        },
                    )
                    (ui.error ?: ui.notice)?.let {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                                .background((if (ui.error != null) Down else Up).copy(alpha = 0.10f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(if (ui.error != null) Icons.Alert else Icons.Check, null, Modifier.size(18.dp), tint = if (ui.error != null) Down else Up)
                            Text(it, style = MaterialTheme.typography.bodyMedium, color = Chalk)
                        }
                    }
                    NbnButton(
                        when {
                            ui.busy -> "One moment"
                            creating -> "Create account"
                            else -> "Sign in"
                        },
                        ::submit,
                        Modifier.fillMaxWidth().padding(top = 6.dp),
                        enabled = ready,
                        busy = ui.busy,
                    )
                    if (ui.busy) {
                        Text(
                            "The server can take up to a minute to wake up.",
                            Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Smoke,
                            textAlign = TextAlign.Center,
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(top = 2.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(if (creating) "Already have an account?" else "New to Nothing But Net?", style = MaterialTheme.typography.bodyMedium, color = Smoke)
                        Text(
                            if (creating) "Sign in" else "Create one",
                            Modifier
                                .pressable(role = Role.Button) {
                                    creating = !creating
                                    onClear()
                                }
                                .padding(horizontal = 6.dp, vertical = 12.dp),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = EmberLight,
                        )
                    }
                }
            }
        }
    }
}
