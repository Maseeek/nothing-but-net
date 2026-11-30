package com.example.nothingbutnetmobile.data.repository

import com.example.nothingbutnetmobile.data.local.dao.SessionDao
import com.example.nothingbutnetmobile.data.local.entity.SessionEntity
import com.example.nothingbutnetmobile.data.local.entity.toDomain
import com.example.nothingbutnetmobile.data.remote.AuthApi
import com.example.nothingbutnetmobile.data.remote.models.SessionData
import com.example.nothingbutnetmobile.data.remote.models.SessionRequest
import com.example.nothingbutnetmobile.domain.model.Session
import com.example.nothingbutnetmobile.domain.model.toEntity
import com.example.nothingbutnetmobile.domain.model.calculateLongestStreak
import com.example.nothingbutnetmobile.domain.repository.AuthRepository
import com.example.nothingbutnetmobile.domain.repository.StatsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import java.text.SimpleDateFormat
import java.util.*
import javax.inject.Inject
import javax.inject.Singleton
import android.util.Log

@Singleton
class StatsRepositoryImpl @Inject constructor(
    private val sessionDao: SessionDao,
    private val authApi: AuthApi,
    private val authRepository: AuthRepository
) : StatsRepository {

    override fun getLatestSession(): Flow<Session?> {
        return flow { emitAll(sessionDao.getLatestSession(authRepository.getUserId())) }.map { it?.toDomain() }
    }

    override fun getAllSessions(): Flow<List<Session>> {
        return flow { emitAll(sessionDao.getAllSessions(authRepository.getUserId())) }.map { entities ->
            entities.map { it.toDomain() }
        }
    }

    override suspend fun getSessionById(id: Long): Session? {
        return sessionDao.getSessionById(id)?.toDomain()
    }

    override suspend fun saveSession(session: Session) {
        sessionDao.insertSession(session.toEntity().copy(ownerId = authRepository.getUserId(), pendingSync = true))
    }

    override suspend fun seedDatabase() {
        // no longer seeding dummy data
    }

    override suspend fun clearAll() {
        sessionDao.deleteAll()
    }

    override suspend fun syncWithServer(): Result<Unit> {
        return try {
            val userId = authRepository.getUserId() ?: return Result.failure(Exception("User not logged in"))
            var response = authApi.getSessions(userId)
            if (!response.isSuccessful) return Result.failure(Exception("Sync failed: ${response.message()}"))

            val pending = sessionDao.getPending(userId)
            if (pending.isNotEmpty()) {
                // an upload whose answer got lost is already there
                val unclaimed = response.body().orEmpty().toMutableList()
                for (local in pending) {
                    val copy = unclaimed.firstOrNull { it.isCopyOf(local) }
                    if (copy != null) {
                        unclaimed.remove(copy)
                        sessionDao.markSynced(local.timestamp, userId)
                    } else {
                        pushSessionToServer(local.toDomain())
                    }
                }
                // ask again, so that what was just sent is in the list that replaces the local one
                response = authApi.getSessions(userId)
                if (!response.isSuccessful) return Result.failure(Exception("Sync failed: ${response.message()}"))
            }

            sessionDao.replaceSyncedSessions(response.body().orEmpty().map { it.toEntity(userId) })
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e("StatsRepository", "Sync error", e)
            Result.failure(e)
        }
    }

    private fun SessionData.isCopyOf(local: SessionEntity): Boolean {
        val results = shotsResults.orEmpty()
        return results.isNotEmpty() && results == local.shotsResults && shotAngles.orEmpty() == local.shotAngles
    }

    private fun SessionData.toEntity(userId: String): SessionEntity {
        val results = shotsResults ?: emptyList()
        val rawTotal = totalShots ?: 0
        val rawStreak = longestStreak ?: 0
        return SessionEntity(
            totalShots = if (rawTotal > 0) rawTotal else (makes + misses),
            makes = makes,
            misses = misses,
            fgPercentage = fgPercentage ?: 0.0,
            longestStreak = if (rawStreak > 0) rawStreak else calculateLongestStreak(results),
            averageAngle = averageAngle ?: 0.0,
            averageMakeAngle = averageMakeAngle ?: 0.0,
            averageMissAngle = averageMissAngle ?: 0.0,
            shotAngles = shotAngles ?: emptyList(),
            shotsResults = results,
            timestamp = parseServerDate(sessionDate),
            ownerId = userId
        )
    }

    private fun parseServerDate(dateStr: String?): Long {
        if (dateStr.isNullOrBlank()) return System.currentTimeMillis()
        
        // check if already a numeric timestamp
        val asLong = dateStr.toLongOrNull()
        if (asLong != null) {
            // check if seconds instead of ms
            return if (asLong < 1000000000000L) asLong * 1000L else asLong
        }

        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                return java.time.Instant.parse(dateStr).toEpochMilli()
            }
        } catch (e: Exception) {
            // fallback to simpledateformat
        }

        val formats = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "EEE, dd MMM yyyy HH:mm:ss zzz"
        )
        for (format in formats) {
            try {
                val sdf = SimpleDateFormat(format, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val parsed = sdf.parse(dateStr)
                if (parsed != null) return parsed.time
            } catch (e: Exception) { continue }
        }
        return System.currentTimeMillis()
    }

    override suspend fun pushSessionToServer(session: Session): Result<Unit> {
        return try {
            val userId = authRepository.getUserId()
            val request = SessionRequest(
                userId = userId,
                makes = session.makes,
                misses = session.misses,
                longestStreak = session.longestStreak,
                averageAngle = session.averageAngle,
                averageMakeAngle = session.averageMakeAngle,
                averageMissAngle = session.averageMissAngle,
                fgPercentage = session.fgPercentage,
                shotAngles = session.shotAngles,
                shotsResults = session.shotsResults,
                totalShots = session.totalShots
            )
            
            val response = authApi.saveSession(request)
            if (response.isSuccessful) {
                userId?.let { sessionDao.markSynced(session.timestamp, it) }
                Result.success(Unit)
            } else {
                Result.failure(Exception("Push failed: ${response.message()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
