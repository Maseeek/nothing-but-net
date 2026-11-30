package com.example.nothingbutnetmobile

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.nothingbutnetmobile.data.local.AppDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

/** A database from before version 4 keeps its sessions. */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "migration-test"

    @Test
    fun sessionsSurviveTheUpdate() = runBlocking {
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name).apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
            // as Room created it in version 3
            old.execSQL("CREATE TABLE IF NOT EXISTS `sessions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `totalShots` INTEGER NOT NULL, `makes` INTEGER NOT NULL, `misses` INTEGER NOT NULL, `fgPercentage` REAL NOT NULL, `longestStreak` INTEGER NOT NULL, `averageAngle` REAL NOT NULL, `averageMakeAngle` REAL NOT NULL, `averageMissAngle` REAL NOT NULL, `shotAngles` TEXT NOT NULL, `shotsResults` TEXT NOT NULL, `timestamp` INTEGER NOT NULL)")
            old.execSQL("INSERT INTO sessions VALUES (7, 3, 2, 1, 66.7, 2, 50.0, 51.0, 48.0, '[51.0,51.0,48.0]', '[1,1,0]', 1764000000000)")
            old.version = 3
        }
        val db = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(AppDatabase.MIGRATION_3_4).fallbackToDestructiveMigration().build()
        val row = db.sessionDao().getAllSessions("anybody").first().single()
        assertEquals(7L, row.id)
        assertEquals(listOf(1, 1, 0), row.shotsResults)
        assertEquals(null, row.ownerId)
        assertFalse(row.pendingSync)
        db.sessionDao().insertSession(row.copy(id = 0, timestamp = 2, ownerId = "a", pendingSync = true))
        db.sessionDao().insertSession(row.copy(id = 0, timestamp = 3, ownerId = "b", pendingSync = true))
        assertEquals(listOf(2L), db.sessionDao().getPending("a").map { it.timestamp })
        db.sessionDao().replaceSyncedSessions(listOf(row.copy(id = 0, timestamp = 9, ownerId = "a")))
        assertEquals(listOf(9L, 2L), db.sessionDao().getAllSessions("a").first().map { it.timestamp })
        db.sessionDao().markSynced(2, "a")
        assertEquals(0, db.sessionDao().getPending("a").size)
        assertEquals(1, db.sessionDao().getPending("b").size)
        db.close()
        context.deleteDatabase(name)
        Unit
    }
}
