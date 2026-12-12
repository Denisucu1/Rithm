package app.ritm.sensors.sleep

import app.ritm.sensors.screen.ScreenEvent
import app.ritm.sensors.screen.ScreenMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class SleepMathTest {
    private val zone = ZoneId.of("Europe/Bucharest")
    private val d = LocalDate.parse("2026-12-10")

    private fun at(date: LocalDate, h: Int, m: Int = 0) = date.atTime(h, m).atZone(zone).toInstant().toEpochMilli()

    private fun night(date: LocalDate, onsetH: Int, onsetM: Int, wakeH: Int, wakeM: Int): SleepEpisode {
        val start = at(date.minusDays(1), onsetH, onsetM)
        val end = at(date, wakeH, wakeM)
        return SleepEpisode(start, end, (end - start) / 60_000.0)
    }

    @Test
    fun `contract conventions for onset and wake`() {
        val e = night(d, 23, 30, 6, 45)
        val day = SleepMath.day(SleepMath.mainEpisode(listOf(e), d, zone)!!, d, zone)
        assertEquals(-30.0, day.onsetMinutesFromMidnight, 1e-9)
        assertEquals(405.0, day.wakeMinutesFromMidnight, 1e-9)
        assertEquals(435.0, day.durationMin, 1e-9)
    }

    @Test
    fun `main episode is the longest one ending on the date`() {
        val nap = SleepEpisode(at(d, 14), at(d, 15), 60.0)
        val main = night(d, 22, 0, 6, 0)
        val previous = night(d.minusDays(1), 22, 0, 6, 0)
        assertEquals(main, SleepMath.mainEpisode(listOf(nap, main, previous), d, zone))
        assertNull(SleepMath.mainEpisode(listOf(previous), d, zone))
    }

    @Test
    fun `perfectly regular week has SRI 100`() {
        val week = (0..7).map { night(d.minusDays(it.toLong()), 23, 0, 7, 0) }
        assertEquals(100.0, SleepMath.sleepRegularity(week, d, zone)!!, 1e-9)
    }

    @Test
    fun `shifting schedule lowers SRI`() {
        // Alternating 21:00-05:00 and 00:00-08:00: same state 18 of 24 hours, SRI = 200 * 0.75 - 100.
        val week = (0..7).map { i ->
            val date = d.minusDays(i.toLong())
            if (i % 2 == 0) night(date, 21, 0, 5, 0)
            else SleepEpisode(at(date, 0), at(date, 8), 480.0)
        }
        assertEquals(50.0, SleepMath.sleepRegularity(week, d, zone)!!, 0.5)
    }

    @Test
    fun `SRI needs enough nights`() {
        val two = (0..1).map { night(d.minusDays(it.toLong()), 23, 0, 7, 0) }
        assertNull(SleepMath.sleepRegularity(two, d, zone))
    }

    @Test
    fun `phone estimate is the longest night screen-off gap`() {
        val events = listOf(
            ScreenEvent(at(d.minusDays(1), 20), ScreenEvent.Type.SCREEN_ON),
            ScreenEvent(at(d.minusDays(1), 23, 10), ScreenEvent.Type.SCREEN_OFF),
            ScreenEvent(at(d, 2, 0), ScreenEvent.Type.SCREEN_ON),
            ScreenEvent(at(d, 2, 5), ScreenEvent.Type.SCREEN_OFF),
            ScreenEvent(at(d, 7, 20), ScreenEvent.Type.SCREEN_ON),
            ScreenEvent(at(d, 8, 0), ScreenEvent.Type.SCREEN_OFF),
        )
        val on = ScreenMath.onIntervals(events, at(d.minusDays(1), 12), at(d, 12))
        val e = SleepMath.estimateFromScreen(on, d, zone)
        assertNotNull(e)
        assertEquals(at(d, 2, 5), e!!.startMs)
        assertEquals(at(d, 7, 20), e.endMs)
        assertEquals(315.0, e.asleepMinutes, 1e-9)
    }

    @Test
    fun `no estimate without short enough gaps`() {
        val busy = (0 until 18 * 4).map { i ->
            val t = at(d.minusDays(1), 18) + i * 15 * 60_000L
            listOf(ScreenEvent(t, ScreenEvent.Type.SCREEN_ON), ScreenEvent(t + 60_000, ScreenEvent.Type.SCREEN_OFF))
        }.flatten()
        val on = ScreenMath.onIntervals(busy, at(d.minusDays(1), 12), at(d, 12))
        assertNull(SleepMath.estimateFromScreen(on, d, zone))
        assertNull(SleepMath.estimateFromScreen(emptyList(), d, zone))
    }
}
