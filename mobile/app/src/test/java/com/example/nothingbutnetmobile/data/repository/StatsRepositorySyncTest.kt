package com.example.nothingbutnetmobile.data.repository

import android.database.Cursor
import com.example.nothingbutnetmobile.data.local.dao.SessionDao
import com.example.nothingbutnetmobile.data.local.entity.SessionEntity
import com.example.nothingbutnetmobile.data.remote.AuthApi
import com.example.nothingbutnetmobile.data.remote.models.MongoDate
import com.example.nothingbutnetmobile.data.remote.models.SessionData
import com.example.nothingbutnetmobile.data.remote.models.SessionRequest
import com.example.nothingbutnetmobile.data.remote.models.SessionResponse
import com.example.nothingbutnetmobile.domain.model.Session
import com.example.nothingbutnetmobile.domain.repository.AuthRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import retrofit2.Response

private class MemoryDao : SessionDao {
    val rows = mutableListOf<SessionEntity>()
    private fun seenBy(owner: String?) = rows.filter { it.ownerId == null || it.ownerId == owner }.sortedByDescending { it.timestamp }
    override fun getLatestSession(owner: String?): Flow<SessionEntity?> = flowOf(seenBy(owner).firstOrNull())
    override fun getAllSessions(owner: String?): Flow<List<SessionEntity>> = flowOf(seenBy(owner))
    override suspend fun getPending(owner: String) = rows.filter { it.pendingSync && it.ownerId == owner }
    override suspend fun markSynced(timestamp: Long, owner: String) {
        rows.replaceAll { if (it.timestamp == timestamp && it.ownerId == owner) it.copy(pendingSync = false) else it }
    }
    override suspend fun insertSession(session: SessionEntity) { rows += session.copy(id = rows.size + 1L) }
    override suspend fun getSessionById(id: Long) = rows.firstOrNull { it.id == id }
    override suspend fun deleteAll() = rows.clear()
    override suspend fun deleteSynced() { rows.removeAll { !it.pendingSync } }
    override fun selectAllCursor(): Cursor = throw UnsupportedOperationException()
    override fun selectByIdCursor(id: Long): Cursor = throw UnsupportedOperationException()
    override fun insertSynchronous(session: SessionEntity): Long = throw UnsupportedOperationException()
    override fun deleteByIdSynchronous(id: Long): Int = throw UnsupportedOperationException()
    override fun updateSynchronous(session: SessionEntity): Int = throw UnsupportedOperationException()
}

class StatsRepositorySyncTest {
    private val dao = MemoryDao()
    private val api = mock<AuthApi>()
    private val auth = mock<AuthRepository>()
    private val repository = StatsRepositoryImpl(dao, api, auth)

    private val remote = mutableListOf<SessionData>()
    private val sent = mutableListOf<SessionRequest>()
    private var uploadsWork = true

    private fun session(at: Long, vararg results: Int) = Session(
        totalShots = results.size, makes = results.count { it == 1 }, misses = results.count { it == 0 },
        fgPercentage = 50.0, longestStreak = 1, averageAngle = 50.0, averageMakeAngle = 50.0, averageMissAngle = 0.0,
        shotAngles = results.map { 50.0 + at }, shotsResults = results.toList(), timestamp = at
    )

    private fun onServer(results: List<Int>, angles: List<Double>) = SessionData(
        mongoId = null, mongoUserId = null, mongoDate = MongoDate("2026-11-30T10:00:00.000Z"),
        makes = results.count { it == 1 }, misses = results.count { it == 0 }, shotAngles = angles, shotsResults = results
    )

    private suspend fun signedIn(user: String?) {
        whenever(auth.getUserId()).thenReturn(user)
        whenever(api.getSessions(any())).thenAnswer { Response.success(remote.toList()) }
        whenever(api.saveSession(any())).thenAnswer {
            val request = it.arguments[0] as SessionRequest
            if (!uploadsWork) return@thenAnswer Response.error<SessionResponse>(500, "".toResponseBody())
            sent += request
            val saved = onServer(request.shotsResults, request.shotAngles)
            remote += saved
            Response.success(201, SessionResponse("ok", saved))
        }
    }

    @Test
    fun `a session that could not be sent survives a sync and goes out with a later one`() = runTest {
        signedIn("a")
        uploadsWork = false
        val s = session(1, 1, 0, 1)
        repository.saveSession(s)
        assertFalse(repository.pushSessionToServer(s).isSuccess)
        assertTrue(repository.syncWithServer().isSuccess)
        assertEquals(listOf(listOf(1, 0, 1)), dao.rows.map { it.shotsResults })
        assertTrue(dao.rows.single().pendingSync)

        uploadsWork = true
        assertTrue(repository.syncWithServer().isSuccess)
        assertEquals(1, sent.size)
        assertEquals(1, dao.rows.size)
        assertFalse(dao.rows.single().pendingSync)

        assertTrue(repository.syncWithServer().isSuccess)
        assertEquals(1, sent.size)
        assertEquals(1, dao.rows.size)
    }

    @Test
    fun `a sent session is not sent again`() = runTest {
        signedIn("a")
        val s = session(1, 1, 0)
        repository.saveSession(s)
        assertTrue(repository.pushSessionToServer(s).isSuccess)
        repository.syncWithServer()
        assertEquals(1, sent.size)
        assertEquals(1, dao.rows.size)
    }

    @Test
    fun `an upload whose answer was lost is recognised`() = runTest {
        signedIn("a")
        val s = session(1, 1, 0)
        repository.saveSession(s)
        remote += onServer(s.shotsResults, s.shotAngles)
        assertTrue(repository.syncWithServer().isSuccess)
        assertEquals(0, sent.size)
        assertEquals(1, dao.rows.size)
    }

    @Test
    fun `two equal sessions do not both claim one copy`() = runTest {
        signedIn("a")
        val s = session(1, 1, 0)
        repository.saveSession(s)
        repository.saveSession(s.copy(timestamp = 2))
        remote += onServer(s.shotsResults, s.shotAngles)
        repository.syncWithServer()
        assertEquals(1, sent.size)
        assertEquals(2, dao.rows.size)
    }

    @Test
    fun `a session is never sent to, or shown to, another account`() = runTest {
        signedIn("a")
        uploadsWork = false
        repository.saveSession(session(1, 1, 1))
        repository.syncWithServer()

        uploadsWork = true
        signedIn("b")
        assertTrue(repository.syncWithServer().isSuccess)
        assertEquals(0, sent.size)
        assertEquals(0, repository.getAllSessions().first().size)
        assertEquals(null, repository.getLatestSession().first())

        signedIn("a")
        assertEquals(1, repository.getAllSessions().first().size)
        repository.syncWithServer()
        assertEquals(1, sent.size)
    }

    @Test
    fun `a list that cannot be read leaves everything`() = runTest {
        signedIn("a")
        repository.saveSession(session(1, 1))
        whenever(api.getSessions(any())).thenAnswer { Response.error<List<SessionData>>(401, "".toResponseBody()) }
        assertFalse(repository.syncWithServer().isSuccess)
        assertEquals(1, dao.rows.size)
    }
}
