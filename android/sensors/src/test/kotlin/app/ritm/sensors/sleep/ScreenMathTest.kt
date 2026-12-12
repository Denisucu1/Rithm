package app.ritm.sensors.sleep

import app.ritm.sensors.screen.ScreenEvent
import app.ritm.sensors.screen.ScreenEvent.Type.SCREEN_OFF
import app.ritm.sensors.screen.ScreenEvent.Type.SCREEN_ON
import app.ritm.sensors.screen.ScreenEvent.Type.UNLOCK
import app.ritm.sensors.screen.ScreenMath
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class ScreenMathTest {
    private val zone = ZoneId.of("Europe/Bucharest")
    private val d = LocalDate.parse("2026-12-10")
    private fun at(date: LocalDate, h: Int, m: Int = 0) = date.atTime(h, m).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `night screen minutes count only 00 to 05`() {
        val events = listOf(
            ScreenEvent(at(d.minusDays(1), 23, 50), SCREEN_ON),
            ScreenEvent(at(d, 0, 20), SCREEN_OFF), // 20 min after midnight
            ScreenEvent(at(d, 3, 0), SCREEN_ON),
            ScreenEvent(at(d, 3, 0), UNLOCK),
            ScreenEvent(at(d, 3, 15), SCREEN_OFF), // 15 min
            ScreenEvent(at(d, 4, 50), SCREEN_ON),
            ScreenEvent(at(d, 5, 30), SCREEN_OFF), // 10 min before 05:00
        )
        val from = at(d.minusDays(1), 12)
        val on = ScreenMath.onIntervals(events, from, at(d.plusDays(1), 0))
        val day = ScreenMath.day(events, on, d, zone)
        assertEquals(45.0, day.nightScreenMinutes, 1e-9)
        // One unlock on the date, so unlocks are used.
        assertEquals(1, day.dailySessions)
    }

    @Test
    fun `sessions fall back to screen-on events without a lock screen`() {
        val events = (8..20).flatMap { h ->
            listOf(ScreenEvent(at(d, h), SCREEN_ON), ScreenEvent(at(d, h, 5), SCREEN_OFF))
        }
        val day = ScreenMath.day(events, ScreenMath.onIntervals(events, at(d, 0), at(d.plusDays(1), 0)), d, zone)
        assertEquals(13, day.dailySessions)
        assertEquals(0.0, day.nightScreenMinutes, 1e-9)
    }

    @Test
    fun `screen already on at the window start`() {
        val events = listOf(ScreenEvent(at(d, 1), SCREEN_OFF))
        val on = ScreenMath.onIntervals(events, at(d, 0), at(d, 12))
        assertEquals(listOf(at(d, 0) until at(d, 1)), on)
    }
}
