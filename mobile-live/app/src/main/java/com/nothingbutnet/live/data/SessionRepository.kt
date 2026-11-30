package com.nothingbutnet.live.data

import com.nothingbutnet.live.data.auth.Account
import com.nothingbutnet.live.data.auth.AuthRepository
import com.nothingbutnet.live.data.auth.AuthState
import com.nothingbutnet.live.data.local.SessionDao
import com.nothingbutnet.live.data.local.SessionEntity
import com.nothingbutnet.live.data.local.StoredShot
import com.nothingbutnet.live.data.local.toDomain
import com.nothingbutnet.live.data.local.toStored
import com.nothingbutnet.live.data.remote.Api
import com.nothingbutnet.live.data.remote.RemoteSession
import com.nothingbutnet.live.data.remote.SessionRequest
import com.nothingbutnet.live.domain.Session
import com.nothingbutnet.live.domain.Shot
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Instant
import kotlin.math.abs

sealed interface SyncState {
    data object Idle : SyncState
    data object Syncing : SyncState
    data class Failed(val message: String) : SyncState
}

/**
 * Sessions live on the phone. The server gets copies when somebody is signed in and online, and
 * nothing the server says ever removes a local session.
 */
class SessionRepository(
    private val dao: SessionDao,
    private val api: Api,
    private val auth: AuthRepository,
    private val io: CoroutineDispatcher,
) {
    private val syncLock = Mutex()
    private val _sync = MutableStateFlow<SyncState>(SyncState.Idle)
    val sync: StateFlow<SyncState> = _sync

    @OptIn(ExperimentalCoroutinesApi::class)
    val sessions: Flow<List<Session>> = auth.state
        .map { (it as? AuthState.SignedIn)?.account?.userId }
        .distinctUntilChanged()
        .flatMapLatest { dao.observeAll(it) }
        .map { list -> list.filter { it.makes + it.misses > 0 }.map(SessionEntity::toDomain) }
        .flowOn(io)

    fun session(id: Long): Flow<Session?> = dao.observe(id).map { it?.toDomain() }.flowOn(io)

    suspend fun start(startedAt: Long): Long = withContext(io) {
        dao.insert(SessionEntity(startedAt = startedAt, makes = 0, misses = 0, shots = emptyList(), ownerId = auth.account?.userId))
    }

    /** Written after every shot, so a crash or a flat battery loses nothing. */
    suspend fun saveShots(id: Long, shots: List<Shot>) = withContext(io) {
        val current = dao.get(id) ?: return@withContext
        dao.update(
            current.copy(
                makes = shots.count { it.made },
                misses = shots.count { !it.made },
                shots = shots.map(Shot::toStored),
            ),
        )
    }

    suspend fun delete(id: Long) = withContext(io) { dao.delete(id) }

    /** Sends what the server has not seen and fetches what the phone has not. */
    suspend fun syncNow(): Boolean = withContext(io) {
        val account = auth.account ?: return@withContext false
        syncLock.withLock {
            _sync.value = SyncState.Syncing
            try {
                exchange(account)
                _sync.value = SyncState.Idle
                true
            } catch (e: IOException) {
                _sync.value = SyncState.Failed("Offline. Your sessions are safe on this phone.")
                false
            } catch (e: SyncException) {
                _sync.value = SyncState.Failed(e.message!!)
                false
            }
        }
    }

    private suspend fun exchange(account: Account) {
        val bearer = "Bearer ${account.token}"
        val response = api.sessions(bearer, account.userId)
        if (response.code() == 401 || response.code() == 403) throw SyncException("Sign in again to sync.")
        if (!response.isSuccessful) throw SyncException("The server answered ${response.code()}.")
        val remote = response.body().orEmpty().filter { it.id != null }
        val known = dao.remoteIds().toMutableSet()

        for (local in dao.unsynced(account.userId)) {
            // A push whose reply got lost is already up there. Link to it rather than send it twice.
            val twin = remote.firstOrNull { it.id!!.value !in known && it.matches(local) }
            val id = twin?.id?.value ?: push(bearer, account, local)
            dao.markSynced(local.id, id, account.userId)
            known += id
        }
        for (r in remote) {
            val id = r.id!!.value
            if (id !in known) dao.insert(r.toEntity(account.userId))
        }
    }

    private suspend fun push(bearer: String, account: Account, local: SessionEntity): String {
        val s = local.toDomain()
        val response = api.saveSession(
            bearer,
            SessionRequest(
                userId = account.userId,
                makes = s.makes,
                misses = s.misses,
                longestStreak = s.longestStreak,
                averageAngle = s.averageRelease,
                averageMakeAngle = s.averageMakeRelease,
                averageMissAngle = s.averageMissRelease,
                fgPercentage = s.fg,
                shotAngles = s.shots.map { it.releaseDeg },
                shotsResults = s.shots.map { if (it.made) 1 else 0 },
                totalShots = s.attempts,
            ),
        )
        if (response.code() == 401 || response.code() == 403) throw SyncException("Sign in again to sync.")
        return response.body()?.session?.id?.value ?: throw SyncException("The server did not accept a session (${response.code()}).")
    }

    class SyncException(message: String) : Exception(message)
}

internal fun RemoteSession.matches(local: SessionEntity): Boolean {
    val results = shotsResults.orEmpty()
    val angles = shotAngles.orEmpty()
    return results.isNotEmpty() && results == local.shots.map { it.m } &&
        angles.size == local.shots.size && angles.indices.all { abs(angles[it] - local.shots[it].r) < 1e-3 }
}

internal fun RemoteSession.toEntity(owner: String): SessionEntity {
    val results = shotsResults.orEmpty()
    val angles = shotAngles.orEmpty()
    return SessionEntity(
        startedAt = parseDate(date?.value),
        makes = if (results.isEmpty()) makes ?: 0 else results.count { it == 1 },
        misses = if (results.isEmpty()) misses ?: 0 else results.count { it != 1 },
        shots = results.mapIndexed { i, r -> StoredShot(m = if (r == 1) 1 else 0, r = angles.getOrElse(i) { 0.0 }) },
        remoteId = id?.value,
        ownerId = owner,
    )
}

internal fun parseDate(text: String?): Long {
    if (text.isNullOrBlank()) return 0
    text.toLongOrNull()?.let { return if (it < 1_000_000_000_000L) it * 1000 else it }
    return runCatching { Instant.parse(text).toEpochMilli() }.getOrDefault(0)
}
