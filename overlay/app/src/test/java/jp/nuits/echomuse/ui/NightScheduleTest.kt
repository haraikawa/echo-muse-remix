package jp.nuits.echomuse.ui

import java.time.LocalDateTime
import org.junit.Assert.*
import org.junit.Test

class NightScheduleTest {
    @Test fun overnightBoundaries() {
        val s = NightSchedule()
        assertFalse(s.isNight(1379))
        assertTrue(s.isNight(1380))
        assertTrue(s.isNight(0))
        assertTrue(s.isNight(419))
        assertFalse(s.isNight(420))
    }
    @Test fun sameDayAndDisabled() {
        val s=NightSchedule(75, 135)
        assertFalse(s.isNight(74))
        assertTrue(s.isNight(75))
        assertFalse(s.isNight(135))
        assertFalse(s.copy(enabled=false).isNight(80))
    }
    @Test fun manualOverrideCrossesMidnightUntilMorning() {
        val s=NightSchedule()
        val t=LocalDateTime.of(2026,12,20,23,0)
        assertNotEquals(s.period(t.minusMinutes(1)),s.period(t))
        assertEquals(s.period(t),s.period(t.plusHours(7)))
        assertNotEquals(s.period(t),s.period(t.plusHours(8)))
    }
    @Test(expected=IllegalArgumentException::class)
    fun zeroDurationIsInvalid() { NightSchedule(600,600) }
}
