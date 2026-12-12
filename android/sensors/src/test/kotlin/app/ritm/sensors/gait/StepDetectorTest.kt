package app.ritm.sensors.gait

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class StepDetectorTest {
    private val analyzer = GaitAnalyzer()

    @Test
    fun `counts steps of a steady walk`() {
        val steps = SyntheticGait.steadySteps(startMs = 1_000, count = 120, cadenceSpm = 110.0)
        val samples = SyntheticGait.magnitudes(steps, 0, steps.last() + 1_000)
        val detected = SyntheticGait.detect(samples)
        assertTrue("detected ${detected.size} of 120", abs(detected.size - 120) <= 3)
    }

    @Test
    fun `cadence and variability of a steady walk`() {
        val steps = SyntheticGait.steadySteps(startMs = 1_000, count = 200, cadenceSpm = 108.0, jitterMs = 10.0)
        val detected = SyntheticGait.detect(SyntheticGait.magnitudes(steps, 0, steps.last() + 1_000))
        val bout = analyzer.bouts(detected).single()
        assertEquals(108.0, bout.cadenceSpm, 3.0)
        assertTrue("cv ${bout.intervalCv}", bout.intervalCv < 0.06)
    }

    @Test
    fun `irregular steps give higher variability`() {
        val regular = SyntheticGait.steadySteps(1_000, 150, 100.0, jitterMs = 8.0, seed = 3)
        val irregular = SyntheticGait.steadySteps(1_000, 150, 100.0, jitterMs = 70.0, seed = 3)
        val cvRegular = analyzer.bouts(SyntheticGait.detect(SyntheticGait.magnitudes(regular, 0, regular.last() + 1_000)))
            .single().intervalCv
        val cvIrregular = analyzer.bouts(SyntheticGait.detect(SyntheticGait.magnitudes(irregular, 0, irregular.last() + 1_000)))
            .single().intervalCv
        assertTrue("regular $cvRegular vs irregular $cvIrregular", cvIrregular > cvRegular * 2)
    }

    @Test
    fun `slow walk is still detected`() {
        val steps = SyntheticGait.steadySteps(1_000, 80, 78.0)
        val detected = SyntheticGait.detect(SyntheticGait.magnitudes(steps, 0, steps.last() + 1_000))
        assertEquals(78.0, analyzer.bouts(detected).single().cadenceSpm, 3.0)
    }

    @Test
    fun `phone lying still produces no steps`() {
        val samples = SyntheticGait.magnitudes(emptyList(), 0, 60_000)
        assertEquals(emptyList<Long>(), SyntheticGait.detect(samples))
    }

    @Test
    fun `axes are combined independent of orientation`() {
        val d1 = StepDetector()
        val d2 = StepDetector()
        val steps = SyntheticGait.steadySteps(1_000, 40, 110.0)
        val samples = SyntheticGait.magnitudes(steps, 0, steps.last() + 500)
        val a = samples.mapNotNull { (t, m) -> d1.add(t, m.toFloat(), 0f, 0f) }
        val b = samples.mapNotNull { (t, m) ->
            val c = (m / Math.sqrt(3.0)).toFloat()
            d2.add(t, c, c, c)
        }
        assertEquals(a.size.toDouble(), b.size.toDouble(), 1.0)
    }
}
