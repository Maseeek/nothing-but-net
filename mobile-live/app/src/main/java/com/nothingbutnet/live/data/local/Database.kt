package com.nothingbutnet.live.data.local

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Update
import com.google.gson.Gson
import com.nothingbutnet.live.domain.Session
import com.nothingbutnet.live.domain.Shot
import kotlinx.coroutines.flow.Flow

/** Shot as stored, with short names because every session keeps its whole list. */
data class StoredShot(
    val m: Int,
    val t: Long = 0,
    val r: Double = 0.0,
    val e: Double = 0.0,
    val c: Double = 1.0,
    val x: Int = 0,
)

@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAt: Long,
    val makes: Int,
    val misses: Int,
    val shots: List<StoredShot>,
    /** The server's id once synced. Null means it only exists on this phone. */
    val remoteId: String? = null,
    /** The account this belongs to. Null means it was recorded signed out. */
    val ownerId: String? = null,
)

fun SessionEntity.toDomain() = Session(
    id = id,
    startedAt = startedAt,
    shots = shots.map { Shot(it.m == 1, it.t, it.r, it.e, it.c, it.x == 1) },
    storedMakes = makes,
    storedMisses = misses,
    synced = remoteId != null,
)

fun Shot.toStored() = StoredShot(if (made) 1 else 0, atMs, releaseDeg, entryDeg, confidence, if (corrected) 1 else 0)

class Converters {
    @TypeConverter
    fun toJson(shots: List<StoredShot>): String = gson.toJson(shots.toTypedArray())

    @TypeConverter
    // An array, not a TypeToken<List<...>>: R8 removes the generic signature that would need.
    fun fromJson(json: String): List<StoredShot> = gson.fromJson(json, Array<StoredShot>::class.java)?.toList() ?: emptyList()

    private companion object {
        val gson = Gson()
    }
}

@Dao
interface SessionDao {
    /** Signed out, everything on the phone. Signed in, this account plus anything not yet claimed. */
    @Query("SELECT * FROM sessions WHERE :owner IS NULL OR ownerId IS NULL OR ownerId = :owner ORDER BY startedAt DESC")
    fun observeAll(owner: String?): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions WHERE id = :id")
    fun observe(id: Long): Flow<SessionEntity?>

    @Query("SELECT * FROM sessions WHERE id = :id")
    suspend fun get(id: Long): SessionEntity?

    @Query("SELECT * FROM sessions WHERE remoteId IS NULL AND (ownerId IS NULL OR ownerId = :owner) AND makes + misses > 0 ORDER BY startedAt")
    suspend fun unsynced(owner: String): List<SessionEntity>

    @Query("SELECT remoteId FROM sessions WHERE remoteId IS NOT NULL")
    suspend fun remoteIds(): List<String>

    @Insert
    suspend fun insert(session: SessionEntity): Long

    @Update
    suspend fun update(session: SessionEntity)

    @Query("UPDATE sessions SET remoteId = :remoteId, ownerId = :owner WHERE id = :id")
    suspend fun markSynced(id: Long, remoteId: String, owner: String)

    @Query("DELETE FROM sessions WHERE id = :id")
    suspend fun delete(id: Long)
}

@Database(entities = [SessionEntity::class], version = 1, exportSchema = false)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun sessions(): SessionDao
}
