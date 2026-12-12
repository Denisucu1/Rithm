package app.ritm.sensors.activity

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** A cumulative step-counter reading taken by the background job. */
data class StepCounterReading(val tMs: Long, val cumulative: Double)

/**
 * Phone-only fallback for daily steps: hourly steps from step-counter readings. The steps
 * between two readings are spread evenly over that interval. A lower reading means the phone
 * rebooted and the counter restarted from zero.
 *
 * The day is only used when the readings cover it well: first reading by 02:00, last after
 * 22:00, and no gap longer than [maxGapHours]. Otherwise null (omit the metrics).
 */
object PhoneSteps {
    fun hourly(readings: List<StepCounterReading>, date: LocalDate, zone: ZoneId, maxGapHours: Double = 3.0): DoubleArray? {
        val dayStart = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val sorted = readings.sortedBy { it.tMs }
        val inDay = sorted.filter { it.tMs in dayStart until dayEnd }
        if (inDay.size < 2) return null
        val firstHour = Instant.ofEpochMilli(inDay.first().tMs).atZone(zone).hour
        val lastHour = Instant.ofEpochMilli(inDay.last().tMs).atZone(zone).hour
        if (firstHour >= 2 || lastHour < 22) return null
        if (inDay.zipWithNext().any { (a, b) -> b.tMs - a.tMs > maxGapHours * 3_600_000 }) return null

        val hourly = DoubleArray(24)
        // Include the last reading before the day so the first interval of the day counts.
        val previous = sorted.lastOrNull { it.tMs < dayStart }
        val series = listOfNotNull(previous) + inDay
        for ((a, b) in series.zipWithNext()) {
            val steps = if (b.cumulative >= a.cumulative) b.cumulative - a.cumulative else b.cumulative
            if (steps <= 0) continue
            spread(hourly, steps, a.tMs, b.tMs, dayStart, dayEnd)
        }
        return hourly
    }

    private fun spread(hourly: DoubleArray, steps: Double, fromMs: Long, toMs: Long, dayStart: Long, dayEnd: Long) {
        val span = (toMs - fromMs).toDouble()
        if (span <= 0) return
        for (h in 0 until 24) {
            val hs = dayStart + h * 3_600_000L
            val he = minOf(hs + 3_600_000L, dayEnd)
            val overlap = (minOf(toMs, he) - maxOf(fromMs, hs)).coerceAtLeast(0)
            hourly[h] += steps * overlap / span
        }
    }
}
