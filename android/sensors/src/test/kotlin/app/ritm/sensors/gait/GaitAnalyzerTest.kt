package app.ritm.sensors.gait

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GaitAnalyzerTest {
    private val analyzer = GaitAnalyzer()

    @Test
    fun `pauses split walking into bouts and short shuffles are ignored`() {
        val walk1 = SyntheticGait.steadySteps(0, 30, 120.0)
        val shuffle = SyntheticGait.steadySteps(walk1.last() + 10_000, 4, 90.0)
        val walk2 = SyntheticGait.steadySteps(shuffle.last() + 10_000, 20, 100.0)
        val bouts = analyzer.bouts(walk1 + shuffle + walk2)
        assertEquals(2, bouts.size)
        assertEquals(120.0, bouts[0].cadenceSpm, 1.0)
        assertEquals(100.0, bouts[1].cadenceSpm, 1.0)
    }

    @Test
    fun `missed steps do not distort cadence`() {
        val steady = SyntheticGait.steadySteps(0, 60, 110.0, jitterMs = 12.0, seed = 5)
        val missed = steady.filterIndexed { i, _ -> i % 9 != 4 }
        val doubled = (steady + steady.zipWithNext { a, b -> a + (b - a) / 5 }.filterIndexed { i, _ -> i % 11 == 3 }).sorted()
        val reference = analyzer.bouts(steady).single()
        for (steps in listOf(missed, doubled)) {
            val bout = analyzer.bouts(steps).single()
            assertEquals(110.0, bout.cadenceSpm, 1.5)
            assertEquals(reference.intervalCv, bout.intervalCv, 0.01)
        }
    }

    @Test
    fun `live figures follow the current bout`() {
        val steps = SyntheticGait.steadySteps(0, 30, 120.0)
        val live = analyzer.live(steps, nowMs = steps.last() + 300)
        assertTrue(live.walking)
        assertEquals(120.0, live.cadenceSpm!!, 1.0)
        val stopped = analyzer.live(steps, nowMs = steps.last() + 5_000)
        assertFalse(stopped.walking)
        assertNull(stopped.cadenceSpm)
    }

    @Test
    fun `step counter fallback spreads steps between readings`() {
        val c = StepCounterSteps()
        assertEquals(emptyList<Long>(), c.add(0, 1000f))
        val steps = c.add(5_000, 1010f)
        assertEquals(10, steps.size)
        assertEquals(500L, steps.zipWithNext { a, b -> b - a }.distinct().single())
        // Reboot: the counter restarts from zero.
        assertEquals(emptyList<Long>(), c.add(6_000, 3f))
        // Many steps after a long silence cannot be timed.
        assertEquals(emptyList<Long>(), c.add(600_000, 50f))
    }
}
