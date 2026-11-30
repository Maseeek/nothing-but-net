package com.nothingbutnet.live

import com.nothingbutnet.live.data.auth.AuthRepository
import com.nothingbutnet.live.data.local.Converters
import com.nothingbutnet.live.data.local.SettingsState
import com.nothingbutnet.live.data.local.toStored
import com.nothingbutnet.live.data.parseDate
import com.nothingbutnet.live.domain.Session
import com.nothingbutnet.live.domain.Shot
import com.nothingbutnet.live.domain.degrees
import com.nothingbutnet.live.ui.home.dayLabel
import com.nothingbutnet.live.ui.live.Placement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class DomainTest {
    private fun shots(vararg made: Int) = made.map { Shot(it == 1) }

    @Test
    fun `totals come from the shots`() {
        val s = Session(startedAt = 0, shots = shots(1, 1, 0, 1, 1, 1, 0), storedMakes = 99)
        assertEquals(5, s.makes)
        assertEquals(2, s.misses)
        assertEquals(3, s.longestStreak)
        assertEquals(71.43, s.fg, 0.01)
    }

    @Test
    fun `an old session without a shot list still has totals`() {
        val s = Session(startedAt = 0, shots = emptyList(), storedMakes = 3, storedMisses = 1)
        assertEquals(4, s.attempts)
        assertEquals(75.0, s.fg, 0.0)
    }

    @Test
    fun `an empty session does not divide by zero`() {
        val s = Session(startedAt = 0, shots = emptyList())
        assertEquals(0.0, s.fg, 0.0)
        assertEquals("n/a", s.averageRelease.degrees())
    }

    @Test
    fun `unmeasured angles are left out of averages`() {
        val s = Session(startedAt = 0, shots = listOf(Shot(true, releaseDeg = 50.0), Shot(false), Shot(false, releaseDeg = 40.0)))
        assertEquals(45.0, s.averageRelease, 0.0)
        assertEquals(50.0, s.averageMakeRelease, 0.0)
        assertEquals(40.0, s.averageMissRelease, 0.0)
    }

    @Test
    fun `shots survive storage`() {
        val c = Converters()
        val stored = listOf(Shot(true, 1200, 51.5, 42.0, 0.9, true), Shot(false)).map { it.toStored() }
        assertEquals(stored, c.fromJson(c.toJson(stored)))
    }

    @Test
    fun `camera picture fills the view and maps both ways`() {
        val p = Placement.of(720, 1280, 1080, 2400, fill = true)
        assertEquals(1.875f, p.scale, 1e-4f)
        assertTrue(p.offsetX < 0)
        assertEquals(333f, p.imageX(p.x(333f)), 1e-3f)
        assertEquals(777f, p.imageY(p.y(777f)), 1e-3f)
    }

    @Test
    fun `a clip fits inside the view`() {
        val p = Placement.of(1920, 1080, 1080, 2400, fill = false)
        assertEquals(0f, p.x(0f), 1e-3f)
        assertEquals(1080f, p.x(1920f), 1e-2f)
        assertTrue(p.y(0f) > 0 && p.y(1080f) < 2400)
    }

    @Test
    fun `nothing is placed before the sizes are known`() = assertEquals(Placement(1f, 0f, 0f), Placement.of(0, 0, 1080, 2400, true))

    @Test
    fun `a broken token is not an account`() {
        assertNull(AuthRepository.parseToken("nonsense"))
        assertNull(AuthRepository.parseToken("a.b.c"))
        assertNull(AuthRepository.parseToken(""))
    }

    @Test
    fun `dates from the server`() {
        assertEquals(1_700_000_000_000, parseDate("1700000000"))
        assertEquals(1_700_000_000_000, parseDate("1700000000000"))
        assertEquals(0, parseDate("2026-11-30T10:00:00.000Z") % 1000)
        assertEquals(0, parseDate("yesterday-ish"))
        assertEquals(0, parseDate(null))
    }

    @Test
    fun `day labels`() {
        val today = LocalDate.of(2026, 11, 30)
        val noon = today.atTime(12, 5).toInstant(ZoneOffset.UTC).toEpochMilli()
        assertEquals("Today, 12:05", dayLabel(noon, today, ZoneOffset.UTC))
        assertEquals("Yesterday, 12:05", dayLabel(noon - 86_400_000, today, ZoneOffset.UTC))
        assertEquals("Undated session", dayLabel(0, today, ZoneOffset.UTC))
    }

    @Test
    fun `height changes the release height and mini hoop changes the ball`() {
        assertTrue(SettingsState(heightCm = 200).engineConfig().releaseDropM < SettingsState(heightCm = 160).engineConfig().releaseDropM)
        assertEquals(0.2f, SettingsState(miniHoop = true).engineConfig().ballToRim)
    }
}
