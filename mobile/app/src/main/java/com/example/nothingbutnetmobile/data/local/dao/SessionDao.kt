package com.example.nothingbutnetmobile.data.local.dao

import android.database.Cursor
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Transaction
import com.example.nothingbutnetmobile.data.local.entity.SessionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SessionDao {
    // another account's unsent sessions stay on the phone, but out of sight
    @Query("SELECT * FROM sessions WHERE ownerId IS NULL OR ownerId = :owner ORDER BY timestamp DESC LIMIT 1")
    fun getLatestSession(owner: String?): Flow<SessionEntity?>

    @Query("SELECT * FROM sessions WHERE ownerId IS NULL OR ownerId = :owner ORDER BY timestamp DESC")
    fun getAllSessions(owner: String?): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions WHERE pendingSync = 1 AND ownerId = :owner ORDER BY timestamp")
    suspend fun getPending(owner: String): List<SessionEntity>

    @Query("UPDATE sessions SET pendingSync = 0 WHERE timestamp = :timestamp AND ownerId = :owner")
    suspend fun markSynced(timestamp: Long, owner: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: SessionEntity)

    @Query("SELECT * FROM sessions WHERE id = :id")
    suspend fun getSessionById(id: Long): SessionEntity?

    @Query("DELETE FROM sessions")
    suspend fun deleteAll()

    @Query("DELETE FROM sessions WHERE pendingSync = 0")
    suspend fun deleteSynced()

    // what has not reached the server yet stays
    @Transaction
    suspend fun replaceSyncedSessions(sessions: List<SessionEntity>) {
        deleteSynced()
        sessions.forEach { insertSession(it) }
    }

    // content provider queries
    @Query("SELECT * FROM sessions ORDER BY timestamp DESC")
    fun selectAllCursor(): Cursor

    @Query("SELECT * FROM sessions WHERE id = :id")
    fun selectByIdCursor(id: Long): Cursor

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertSynchronous(session: SessionEntity): Long

    @Query("DELETE FROM sessions WHERE id = :id")
    fun deleteByIdSynchronous(id: Long): Int

    @Update
    fun updateSynchronous(session: SessionEntity): Int
}
