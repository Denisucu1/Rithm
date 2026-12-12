package app.ritm.keyboard.timing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeystrokeAggregatorTest {
    private val aggregator = KeystrokeAggregator()

    /** Synthetic stream: presses starting at [start], each held [hold] ms, [flight] ms apart. */
    private fun stream(start: Long, holds: List<Long>, flights: List<Long>, backspaceAt: Set<Int> = emptySet()): List<KeystrokeEvent> {
        require(flights.size == holds.size - 1)
        var t = start
        return holds.mapIndexed { i, hold ->
            val e = KeystrokeEvent(t, t + hold, i in backspaceAt)
            if (i < flights.size) t = e.upTs + flights[i]
            e
        }
    }

    @Test
    fun `median and quantiles interpolate like numpy`() {
        assertEquals(2.5, TimingStats.median(listOf(4.0, 1.0, 3.0, 2.0)), 1e-9)
        assertEquals(3.0, TimingStats.median(listOf(5.0, 1.0, 3.0)), 1e-9)
        // numpy.percentile([1..8], [25, 75]) = 2.75, 6.25
        assertEquals(3.5, TimingStats.iqr((1..8).map(Int::toDouble)), 1e-9)
        assertEquals(0.0, TimingStats.iqr(listOf(7.0)), 1e-9)
    }

    @Test
    fun `hold flight backspace and count from a known stream`() {
        val events = stream(
            start = 1_000,
            holds = listOf(80, 100, 120, 90, 110),
            flights = listOf(150, 200, 250, 300),
            backspaceAt = setOf(3),
        )
        val a = aggregator.aggregate(events)!!
        assertEquals(5, a.keystrokes)
        assertEquals(100.0, a.holdMedianMs, 1e-9)
        assertEquals(225.0, a.flightMedianMs!!, 1e-9)
        // flights 150,200,250,300 -> Q1 187.5, Q3 262.5
        assertEquals(75.0, a.flightIqrMs!!, 1e-9)
        assertEquals(0.2, a.backspaceRate, 1e-9)
    }

    @Test
    fun `input order does not matter`() {
        val events = stream(0, listOf(90, 95, 100), listOf(120, 180))
        assertEquals(aggregator.aggregate(events), aggregator.aggregate(events.reversed()))
    }

    @Test
    fun `pauses longer than the flight limit are not flights`() {
        val events = stream(0, listOf(100, 100, 100), listOf(200, 60_000))
        val a = aggregator.aggregate(events)!!
        assertEquals(200.0, a.flightMedianMs!!, 1e-9)
        assertEquals(0.0, a.flightIqrMs!!, 1e-9)
    }

    @Test
    fun `overlapping presses count as zero flight`() {
        val events = listOf(KeystrokeEvent(0, 150, false), KeystrokeEvent(100, 200, false))
        assertEquals(0.0, aggregator.aggregate(events)!!.flightMedianMs!!, 1e-9)
    }

    @Test
    fun `single keystroke has no flight and empty input has no aggregate`() {
        val a = aggregator.aggregate(listOf(KeystrokeEvent(0, 90, true)))!!
        assertNull(a.flightMedianMs)
        assertNull(a.flightIqrMs)
        assertEquals(1.0, a.backspaceRate, 1e-9)
        assertNull(aggregator.aggregate(emptyList()))
    }

    @Test
    fun `very long holds are capped at the schema maximum`() {
        val a = aggregator.aggregate(listOf(KeystrokeEvent(0, 20_000, true)))!!
        assertEquals(KeystrokeAggregator.MAX_HOLD_MS.toDouble(), a.holdMedianMs, 1e-9)
    }
}
