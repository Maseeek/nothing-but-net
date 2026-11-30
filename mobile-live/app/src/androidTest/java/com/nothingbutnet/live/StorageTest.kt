package com.nothingbutnet.live

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nothingbutnet.live.data.auth.KeystoreTokenStore
import com.nothingbutnet.live.data.local.AppDatabase
import com.nothingbutnet.live.data.local.SessionEntity
import com.nothingbutnet.live.data.local.StoredShot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class StorageTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun sessionsAreScopedToTheAccount() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val dao = db.sessions()
        fun row(owner: String?, remote: String? = null) =
            SessionEntity(startedAt = 1, makes = 1, misses = 0, shots = listOf(StoredShot(1, 5, 51.0)), ownerId = owner, remoteId = remote)
        val mine = dao.insert(row("me"))
        val unclaimed = dao.insert(row(null))
        val theirs = dao.insert(row("them", "r1"))
        assertEquals(setOf(mine, unclaimed, theirs), dao.observeAll(null).first().map { it.id }.toSet())
        assertEquals(setOf(mine, unclaimed), dao.observeAll("me").first().map { it.id }.toSet())
        assertEquals(setOf(mine, unclaimed), dao.unsynced("me").map { it.id }.toSet())
        assertEquals(51.0, dao.get(mine)!!.shots.single().r, 0.0)
        dao.markSynced(unclaimed, "r2", "me")
        assertEquals(listOf(mine), dao.unsynced("me").map { it.id })
        db.close()
    }

    @Test
    fun theTokenIsStoredEncrypted() {
        val store = KeystoreTokenStore(context)
        val before = store.read()
        try {
            store.write("secret-token-value")
            assertEquals("secret-token-value", KeystoreTokenStore(context).read())
            Thread.sleep(300)
            val file = File(context.dataDir, "shared_prefs/auth.xml")
            assertFalse(file.readText().contains("secret-token-value"))
            store.write(null)
            assertNull(store.read())
        } finally {
            store.write(before)
        }
    }
}
