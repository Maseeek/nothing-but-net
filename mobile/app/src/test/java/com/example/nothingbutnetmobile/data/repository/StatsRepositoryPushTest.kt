package com.example.nothingbutnetmobile.data.repository

import com.example.nothingbutnetmobile.data.local.dao.SessionDao
import com.example.nothingbutnetmobile.data.remote.AuthApi
import com.example.nothingbutnetmobile.data.remote.models.SessionData
import com.example.nothingbutnetmobile.data.remote.models.SessionRequest
import com.example.nothingbutnetmobile.data.remote.models.SessionResponse
import com.example.nothingbutnetmobile.di.NetworkModule
import com.example.nothingbutnetmobile.domain.model.Session
import com.example.nothingbutnetmobile.domain.repository.AuthRepository
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import retrofit2.Response

class StatsRepositoryPushTest {

    private val gson = NetworkModule.provideGson()
    private val api = mock<AuthApi>()
    private val authRepository = mock<AuthRepository>()
    private val repository = StatsRepositoryImpl(mock<SessionDao>(), api, authRepository)

    private val session = Session(
        totalShots = 3,
        makes = 2,
        misses = 1,
        fgPercentage = 66.7,
        longestStreak = 2,
        averageAngle = 50.0,
        averageMakeAngle = 51.0,
        averageMissAngle = 48.0,
        shotAngles = listOf(51.0, 51.0, 48.0),
        shotsResults = listOf(1, 1, 0),
        timestamp = 1_764_000_000_000
    )

    private val accepted = SessionResponse(
        message = "Session recorded successfully!",
        session = SessionData(mongoId = null, mongoUserId = null, mongoDate = null, makes = 2, misses = 1)
    )

    private suspend fun pushedJson(userId: String?): JsonObject {
        whenever(authRepository.getUserId()).thenReturn(userId)
        whenever(api.saveSession(any())).thenReturn(Response.success(201, accepted))

        assertTrue(repository.pushSessionToServer(session).isSuccess)

        val request = argumentCaptor<SessionRequest>()
        verify(api).saveSession(request.capture())
        return JsonParser.parseString(gson.toJson(request.firstValue)).asJsonObject
    }

    @Test
    fun `an upload has the fields the server validates`() = runTest {
        val expected = """
            {
                "userId": "665f1c2ab7e4d90012ab34cd",
                "makes": 2,
                "misses": 1,
                "longest_streak": 2,
                "average_angle": 50.0,
                "average_make_angle": 51.0,
                "average_miss_angle": 48.0,
                "fg_percentage": 66.7,
                "shot_angles": [51.0, 51.0, 48.0],
                "shots_results": [1, 1, 0],
                "total_shots": 3
            }
        """.trimIndent()

        assertEquals(JsonParser.parseString(expected), pushedJson("665f1c2ab7e4d90012ab34cd"))
    }

    @Test
    fun `an upload without a user id leaves the field out`() = runTest {
        assertFalse(pushedJson(null).has("userId"))
    }

    @Test
    fun `an upload the server turns down is a failure`() = runTest {
        whenever(authRepository.getUserId()).thenReturn("665f1c2ab7e4d90012ab34cd")
        whenever(api.saveSession(any())).thenReturn(Response.error(401, "{}".toResponseBody()))

        assertTrue(repository.pushSessionToServer(session).isFailure)
    }

    @Test
    fun `responses are read with ids and dates in both formats`() {
        val bare = """{"_id": "665f", "userId": "665e", "sessionDate": "2026-11-20T15:00:00.000Z", "makes": 2, "misses": 1, "shots_results": [1, 1, 0]}"""
        val mongo = """{"_id": {"${'$'}oid": "665f"}, "userId": {"${'$'}oid": "665e"}, "sessionDate": {"${'$'}date": "2026-11-20T15:00:00.000Z"}, "makes": 2, "misses": 1, "shot_results": [1, 1, 0]}"""

        for (json in listOf(bare, mongo)) {
            val data = gson.fromJson(json, SessionData::class.java)
            assertEquals("665f", data.id)
            assertEquals("665e", data.userId)
            assertEquals("2026-11-20T15:00:00.000Z", data.sessionDate)
            assertEquals(listOf(1, 1, 0), data.shotsResults)
        }
    }
}
