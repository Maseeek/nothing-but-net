package com.nothingbutnet.live.data.auth

import com.google.gson.JsonParser
import com.nothingbutnet.live.data.remote.Api
import com.nothingbutnet.live.data.remote.AuthResponse
import com.nothingbutnet.live.data.remote.LoginRequest
import com.nothingbutnet.live.data.remote.RegisterRequest
import com.nothingbutnet.live.data.remote.apiGson
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import retrofit2.Response
import java.io.IOException
import java.util.Base64

data class Account(val userId: String, val username: String, val token: String)

sealed interface AuthState {
    /** The token has not been read from the keystore yet. Nothing in the app waits for this. */
    data object Unknown : AuthState
    data object SignedOut : AuthState
    data class SignedIn(val account: Account) : AuthState
}

/** Signing in is optional. It only decides whether sessions are copied to the server. */
class AuthRepository(
    private val api: Api,
    private val store: TokenStore,
    private val io: CoroutineDispatcher,
    scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<AuthState>(AuthState.Unknown)
    val state: StateFlow<AuthState> = _state

    val account: Account? get() = (state.value as? AuthState.SignedIn)?.account

    init {
        scope.launch(io) {
            val account = store.read()?.let(::parseToken)
            _state.compareAndSet(AuthState.Unknown, account?.let { AuthState.SignedIn(it) } ?: AuthState.SignedOut)
        }
    }

    suspend fun signIn(username: String, password: String): Result<Account> = call {
        val response = api.login(LoginRequest(username.trim(), password))
        val token = response.body()?.token ?: throw AuthException(response.explain("Could not sign in."))
        val account = parseToken(token) ?: throw AuthException("The server sent a token this app cannot read.")
        store.write(token)
        _state.value = AuthState.SignedIn(account)
        account
    }

    suspend fun register(username: String, email: String, password: String): Result<String> = call {
        val response = api.register(RegisterRequest(username.trim(), email.trim(), password))
        if (!response.isSuccessful) throw AuthException(response.explain("Could not create the account."))
        response.body()?.message ?: "Account created. Check your email to verify it."
    }

    fun signOut() {
        store.write(null)
        _state.value = AuthState.SignedOut
    }

    private suspend fun <T> call(block: suspend () -> T): Result<T> = withContext(io) {
        try {
            Result.success(block())
        } catch (e: AuthException) {
            Result.failure(e)
        } catch (e: IOException) {
            Result.failure(AuthException("No connection to the server. It can take up to a minute to wake up."))
        }
    }

    private fun Response<AuthResponse>.explain(fallback: String): String {
        val body = errorBody()?.string() ?: return fallback
        val parsed = runCatching { apiGson.fromJson(body, AuthResponse::class.java) }.getOrNull()
        return parsed?.error ?: parsed?.message ?: fallback
    }

    class AuthException(message: String) : Exception(message)

    companion object {
        /** The token already carries the user's id and name, so no profile request is needed. */
        fun parseToken(token: String): Account? = runCatching {
            val payload = String(Base64.getUrlDecoder().decode(token.split('.')[1]), Charsets.UTF_8)
            val json = JsonParser.parseString(payload).asJsonObject
            Account(json["userId"].asString, json["username"].asString, token)
        }.getOrNull()
    }
}
