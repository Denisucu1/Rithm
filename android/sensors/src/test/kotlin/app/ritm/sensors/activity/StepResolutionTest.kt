package app.ritm.sensors.activity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StepResolutionTest {
    private val minute = 60_000L

    @Test
    fun `one record for the whole day is too coarse`() {
        assertFalse(StepResolution.isIntraday(listOf(StepSpan(24 * 60 * minute, 10_896))))
    }

    @Test
    fun `five-minute records are intraday`() {
        assertTrue(StepResolution.isIntraday(List(150) { StepSpan(5 * minute, 50) }))
    }

    @Test
    fun `mostly fine records with a small coarse remainder are intraday`() {
        val spans = List(100) { StepSpan(10 * minute, 80) } + StepSpan(6 * 60 * minute, 1_500)
        assertTrue(StepResolution.isIntraday(spans))
    }

    @Test
    fun `mostly coarse records are not intraday`() {
        val spans = List(10) { StepSpan(15 * minute, 100) } + StepSpan(12 * 60 * minute, 6_000)
        assertFalse(StepResolution.isIntraday(spans))
        assertFalse(StepResolution.isIntraday(emptyList()))
    }

    @Test
    fun `coarse days keep only the step total`() {
        val day = ActivityMath.totalOnly(10_896.0)
        assertEquals(10_896.0, day.steps!!, 0.0)
        assertNull(day.activeMinutes)
        assertNull(day.m10)
        assertNull(day.relativeAmplitude)
    }
}
