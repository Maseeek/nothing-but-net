package com.nothingbutnet.live

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nothingbutnet.live.capture.ClipSource
import com.nothingbutnet.live.engine.EngineConfig
import com.nothingbutnet.live.engine.EngineFrame
import com.nothingbutnet.live.engine.LumaFrame
import com.nothingbutnet.live.engine.Rim
import com.nothingbutnet.live.engine.ShotEngine
import com.nothingbutnet.live.engine.ShotEvent
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

/** The labelled clips, through the device's own decoder, the JNI bridge and the engine. */
@RunWith(AndroidJUnit4::class)
class ClipEngineTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val assets = InstrumentationRegistry.getInstrumentation().context.assets

    private fun clip(name: String): ClipSource {
        val file = File(context.cacheDir, "test-" + name.replace(' ', '_'))
        assets.open(name).use { input -> file.outputStream().use(input::copyTo) }
        return ClipSource(context, Uri.fromFile(file))
    }

    private fun check(name: String, rim: Rim, expected: List<ShotEvent>) = runBlocking {
        val source = clip(name)
        val poster = source.poster()
        assertEquals(1920 to 1080, poster.width to poster.height)
        val events = mutableListOf<ShotEvent>()
        val micros = mutableListOf<Float>()
        var pictures = 0
        val started = System.nanoTime()
        ShotEngine(rim).use { engine ->
            source.play(
                realTime = false,
                onFrame = { luma: LumaFrame, _ ->
                    val r: EngineFrame = engine.step(luma)!!
                    micros += r.stepMicros
                    if (r.event != ShotEvent.NONE) events += r.event
                },
                onPicture = { pictures++ },
            )
        }
        val ms = (System.nanoTime() - started) / 1_000_000
        val sorted = micros.sorted()
        Log.i("NBN_BENCH", "$name frames=${micros.size} wall=${ms}ms step p50=${sorted[sorted.size / 2]}us mean=${micros.average()}us p99=${sorted[sorted.size * 99 / 100]}us events=$events")
        assertTrue("no frames decoded", micros.size > 40)
        assertTrue("no pictures shown", pictures > 0)
        assertEquals(expected, events)
    }

    @Test fun neaVid1Mp4() = check("NEA VID 1.mp4", Rim(1457f, 98f, 1567f, 81f), listOf(ShotEvent.MAKE))
    @Test fun neaVid2Mp4() = check("NEAVid2.mp4", Rim(1541f, 375f, 1646f, 348f), listOf(ShotEvent.MAKE))
    @Test fun neaVid3Mp4() = check("NEAVid3.mp4", Rim(1457f, 97f, 1565f, 78f), listOf(ShotEvent.MAKE))
    @Test fun videoMp4() = check("video.mp4", Rim(118f, 541f, 295f, 583f), listOf(ShotEvent.MAKE))
    @Test fun neaVid1Mov() = check("NEAVid1.mov", Rim(1540f, 375f, 1645f, 350f), listOf(ShotEvent.MISS))
    @Test fun neaVid2Mov() = check("NEAVid2.mov", Rim(1540f, 375f, 1643f, 346f), listOf(ShotEvent.MAKE))

    @Test
    fun aFileThatIsNotAVideoFailsCleanly() = runBlocking {
        val file = File(context.cacheDir, "not-a-video.mp4").apply { writeText("hello") }
        val source = ClipSource(context, Uri.fromFile(file))
        for (attempt in listOf<suspend () -> Unit>({ source.poster() }, { source.play(false, { _, _ -> }, {}) })) {
            try {
                attempt()
                fail("should not have opened")
            } catch (e: IOException) {
                assertTrue(e.message!!.isNotBlank())
            }
        }
    }

    @Test
    fun aClosedEngineAndATooSmallBufferAreRefused() {
        val engine = ShotEngine(Rim(10f, 10f, 60f, 10f), EngineConfig())
        val small = LumaFrame(ByteBuffer.allocateDirect(100), 0, 640, 480, 640, 1, 0, 1)
        assertNull(engine.step(small))
        val ok = LumaFrame(ByteBuffer.allocateDirect(640 * 480), 0, 640, 480, 640, 1, 0, 2)
        assertTrue(engine.step(ok) != null)
        engine.close()
        assertNull(engine.step(ok))
        engine.setRim(Rim(0f, 0f, 50f, 0f))
        engine.close()
    }
}
