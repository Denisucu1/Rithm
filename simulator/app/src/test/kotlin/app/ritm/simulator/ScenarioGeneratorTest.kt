package app.ritm.simulator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId

class ScenarioGeneratorTest {
    private val zone = ZoneId.of("Europe/Bucharest")
    private val end = LocalDate.parse("2026-12-11")

    private fun meanSteps(days: List<SimDay>, range: IntRange) = range.map { days[it - 1].totalSteps }.average()
    private fun meanSleep(days: List<SimDay>, range: IntRange) = range.map { days[it - 1].sleepHours }.average()

    @Test
    fun `every scenario has 90 consistent days`() {
        for (s in Scenario.entries) {
            val days = ScenarioGenerator.generate(s, end, zone)
            assertEquals(90, days.size)
            assertEquals(end, days.last().date)
            days.forEach { d ->
                // The night ends on the day's date, steps never overlap and never happen asleep.
                assertEquals(d.date, d.sleep.end.atZone(zone).toLocalDate())
                assertTrue(d.sleep.end > d.sleep.start)
                d.steps.zipWithNext().forEach { (a, b) -> assertTrue(b.start >= a.end) }
                // Steps happen awake: after waking up, or during a night-time awakening.
                assertTrue(d.steps.all { it.count > 0 })
                assertTrue(
                    d.steps.all { st ->
                        st.start >= d.sleep.end || d.sleep.awake.any { (a, b) -> st.start >= a && st.end <= b }
                    },
                )
                d.sleep.awake.forEach { (a, b) -> assertTrue(a >= d.sleep.start && b <= d.sleep.end && b > a) }
            }
            days.zipWithNext().forEach { (a, b) -> assertTrue(a.steps.all { it.end <= b.sleep.start }) }
        }
    }

    @Test
    fun `healthy days look ordinary and stay stable`() {
        val days = ScenarioGenerator.generate(Scenario.HEALTHY_90, end, zone)
        val first = meanSteps(days, 1..30)
        val last = meanSteps(days, 61..90)
        assertTrue("steps $first", first in 4_000.0..12_000.0)
        assertTrue("first $first last $last", last / first in 0.85..1.15)
        assertTrue(meanSleep(days, 1..90) in 6.5..9.0)
        // Walks give active minutes (5-minute records at >= 100 steps/min).
        val activeMinutes = days.map { d -> d.steps.count { it.count >= 500 } * 5 }.average()
        assertTrue("active $activeMinutes", activeMinutes >= 15)
    }

    @Test
    fun `slow decline starts on day 45`() {
        val days = ScenarioGenerator.generate(Scenario.SLOW_DECLINE_45, end, zone)
        val baseline = meanSteps(days, 1..44)
        val info = "base $baseline 30-44 ${meanSteps(days, 30..44)} 76-90 ${meanSteps(days, 76..90)} " +
            "sleep ${meanSleep(days, 1..44)} -> ${meanSleep(days, 76..90)}"
        assertTrue(info, meanSteps(days, 30..44) / baseline in 0.85..1.15)
        assertTrue(info, meanSteps(days, 76..90) / baseline < 0.7)
        assertTrue(info, meanSleep(days, 76..90) > meanSleep(days, 1..44) + 0.5)
    }

    @Test
    fun `bad week then recovery`() {
        val days = ScenarioGenerator.generate(Scenario.BAD_WEEK_THEN_RECOVERY, end, zone)
        val baseline = meanSteps(days, 1..49)
        val info = "base $baseline bad ${meanSteps(days, 50..56)} after ${meanSteps(days, 61..90)} " +
            "sleep ${meanSleep(days, 1..49)} -> ${meanSleep(days, 50..56)}"
        assertTrue(info, meanSteps(days, 50..56) / baseline < 0.6)
        assertTrue(info, meanSteps(days, 61..90) / baseline in 0.85..1.15)
        assertTrue(info, meanSleep(days, 50..56) > meanSleep(days, 1..49) + 0.5)
    }

    @Test
    fun `generation is deterministic`() {
        val a = ScenarioGenerator.generate(Scenario.SLOW_DECLINE_45, end, zone)
        val b = ScenarioGenerator.generate(Scenario.SLOW_DECLINE_45, end, zone)
        assertEquals(a, b)
    }

    @Test
    fun `sleep sessions have plausible length`() {
        for (s in Scenario.entries) {
            ScenarioGenerator.generate(s, end, zone).forEach {
                val h = Duration.between(it.sleep.start, it.sleep.end).toMinutes() / 60.0
                assertTrue("$s ${it.date} $h", h in 4.0..12.0)
            }
        }
    }
}
