package com.nothingbutnet.live

import com.nothingbutnet.live.data.SessionRepository
import com.nothingbutnet.live.data.SyncState
import com.nothingbutnet.live.data.auth.AuthRepository
import com.nothingbutnet.live.data.auth.AuthState
import com.nothingbutnet.live.data.auth.TokenStore
import com.nothingbutnet.live.data.local.SessionDao
import com.nothingbutnet.live.data.local.SessionEntity
import com.nothingbutnet.live.data.local.StoredShot
import com.nothingbutnet.live.data.remote.Api
import com.nothingbutnet.live.data.remote.apiGson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.Base64
import java.util.concurrent.TimeUnit

private const val USER = "65f0c0ffee0ddba11ca70001"

private class FakeTokens(var token: String?) : TokenStore {
    override fun read() = token
    override fun write(token: String?) {
        this.token = token
    }
}

private class FakeDao : SessionDao {
    val rows = linkedMapOf<Long, SessionEntity>()
    override fun observeAll(owner: String?): Flow<List<SessionEntity>> = flowOf(rows.values.toList())
    override fun observe(id: Long): Flow<SessionEntity?> = flowOf(rows[id])
    override suspend fun get(id: Long) = rows[id]
    override suspend fun unsynced(owner: String) =
        rows.values.filter { it.remoteId == null && (it.ownerId == null || it.ownerId == owner) && it.makes + it.misses > 0 }
    override suspend fun remoteIds() = rows.values.mapNotNull { it.remoteId }
    override suspend fun insert(session: SessionEntity): Long {
        val id = (rows.keys.maxOrNull() ?: 0) + 1
        rows[id] = session.copy(id = id)
        return id
    }
    override suspend fun update(session: SessionEntity) {
        rows[session.id] = session
    }
    override suspend fun markSynced(id: Long, remoteId: String, owner: String) {
        rows[id] = rows.getValue(id).copy(remoteId = remoteId, ownerId = owner)
    }
    override suspend fun delete(id: Long) {
        rows.remove(id)
    }
}

class SyncTest {
    private val server = MockWebServer()
    private val dao = FakeDao()
    private lateinit var auth: AuthRepository
    private lateinit var repository: SessionRepository

    @Before
    fun setUp() {
        server.start()
        build(token())
    }

    @After
    fun tearDown() = server.shutdown()

    private fun build(token: String?) {
        val api = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .client(OkHttpClient.Builder().readTimeout(2, TimeUnit.SECONDS).build())
            .addConverterFactory(GsonConverterFactory.create(apiGson))
            .build()
            .create(Api::class.java)
        auth = AuthRepository(api, FakeTokens(token), Dispatchers.IO, CoroutineScope(Dispatchers.IO))
        runBlocking { auth.state.first { it != AuthState.Unknown } }
        repository = SessionRepository(dao, api, auth, Dispatchers.IO)
    }

    private fun token(): String {
        val payload = """{"userId":"$USER","username":"tester"}"""
        return "h." + Base64.getUrlEncoder().withoutPadding().encodeToString(payload.toByteArray()) + ".s"
    }

    private fun local(vararg made: Int) = SessionEntity(
        startedAt = 1_000, makes = made.count { it == 1 }, misses = made.count { it == 0 },
        shots = made.mapIndexed { i, m -> StoredShot(m = m, r = 50.0 + i) },
    )

    private fun json(body: String, code: Int = 200) = MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)
    private fun sync() = runBlocking { repository.syncNow() }

    @Test
    fun `a local session is sent in the shape the API validates`() {
        runBlocking { dao.insert(local(1, 0, 1)) }
        server.enqueue(json("[]"))
        server.enqueue(json("""{"message":"ok","session":{"_id":"abc"}}""", 201))
        assertTrue(sync())
        assertEquals("/api/sessions/$USER", server.takeRequest().path)
        val body = apiGson.fromJson(server.takeRequest().body.readUtf8(), Map::class.java)
        // src/server/middleware/validation.js: userId must be a bare id and shots_results an array.
        assertEquals(USER, body["userId"])
        assertEquals(listOf(1.0, 0.0, 1.0), body["shots_results"])
        assertEquals(listOf(50.0, 51.0, 52.0), body["shot_angles"])
        assertEquals(2.0, body["makes"])
        assertEquals(1.0, body["misses"])
        assertEquals(3.0, body["total_shots"])
        assertEquals(1.0, body["longest_streak"])
        assertEquals("abc", dao.rows.getValue(1).remoteId)
    }

    @Test
    fun `the server's list never removes a local session`() {
        runBlocking { dao.insert(local(1)) }
        server.enqueue(json("[]"))
        server.enqueue(json("{}", 500))
        assertFalse(sync())
        assertEquals(1, dao.rows.size)
        assertNull(dao.rows.getValue(1).remoteId)
        assertTrue(repository.sync.value is SyncState.Failed)
    }

    @Test
    fun `a push whose reply was lost is not sent twice`() {
        runBlocking { dao.insert(local(1, 0)) }
        server.enqueue(json("""[{"_id":"r1","sessionDate":"2026-11-30T10:00:00.000Z","makes":1,"misses":1,"shots_results":[1,0],"shot_angles":[50,51]}]"""))
        assertTrue(sync())
        assertEquals(1, server.requestCount)
        assertEquals(1, dao.rows.size)
        assertEquals("r1", dao.rows.getValue(1).remoteId)
    }

    @Test
    fun `two identical local sessions do not both claim one remote copy`() {
        runBlocking {
            dao.insert(local(1, 0))
            dao.insert(local(1, 0))
        }
        server.enqueue(json("""[{"_id":"r1","makes":1,"misses":1,"shots_results":[1,0],"shot_angles":[50,51]}]"""))
        server.enqueue(json("""{"session":{"_id":"r2"}}""", 201))
        assertTrue(sync())
        assertEquals(setOf("r1", "r2"), dao.rows.values.map { it.remoteId }.toSet())
    }

    @Test
    fun `sessions from the website arrive once, with either id format`() {
        val remote = """[{"_id":"r1","sessionDate":"2026-11-30T10:00:00.000Z","makes":1,"misses":1,"shots_results":[1,0],"shot_angles":[50,0]},
            {"_id":{"${'$'}oid":"r2"},"sessionDate":{"${'$'}date":"2026-11-29T10:00:00Z"},"makes":3,"misses":4}]"""
        repeat(2) {
            server.enqueue(json(remote))
            assertTrue(sync())
        }
        assertEquals(2, dao.rows.size)
        val old = dao.rows.values.first { it.remoteId == "r2" }
        assertEquals(3 to 4, old.makes to old.misses)
        assertEquals(java.time.Instant.parse("2026-11-29T10:00:00Z").toEpochMilli(), old.startedAt)
    }

    @Test
    fun `offline leaves everything as it was`() {
        runBlocking { dao.insert(local(1)) }
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        assertFalse(sync())
        assertEquals(local(1).copy(id = 1), dao.rows.getValue(1))
        assertTrue((repository.sync.value as SyncState.Failed).message.startsWith("Offline"))
    }

    @Test
    fun `signed out, nothing is sent`() {
        build(null)
        runBlocking { dao.insert(local(1)) }
        assertFalse(sync())
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `another account's session is not uploaded`() {
        runBlocking { dao.insert(local(1).copy(ownerId = "somebody-else")) }
        server.enqueue(json("[]"))
        assertTrue(sync())
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `an expired login says so and keeps the session`() {
        runBlocking { dao.insert(local(1)) }
        server.enqueue(json("""{"error":"Unauthorized"}""", 401))
        assertFalse(sync())
        assertEquals("Sign in again to sync.", (repository.sync.value as SyncState.Failed).message)
        assertNull(dao.rows.getValue(1).remoteId)
    }

    @Test
    fun `signing in with the wrong password shows the server's message`() {
        build(null)
        server.enqueue(json("""{"error":"Invalid credentials"}""", 401))
        val result = runBlocking { auth.signIn("a", "b") }
        assertEquals("Invalid credentials", result.exceptionOrNull()?.message)
        assertEquals(AuthState.SignedOut, auth.state.value)
    }

    @Test
    fun `signing in reads the account out of the token`() {
        build(null)
        server.enqueue(json("""{"token":"${token()}"}"""))
        assertTrue(runBlocking { auth.signIn(" tester ", "pw") }.isSuccess)
        assertEquals(USER, auth.account?.userId)
        val body = apiGson.fromJson(server.takeRequest().body.readUtf8(), Map::class.java)
        // The server gives phones a longer token when they say what they are.
        assertEquals(mapOf("username" to "tester", "password" to "pw", "client" to "mobile"), body)
    }
}
