package app.ritm.sensors.gait

import kotlin.math.sqrt

/** One walking bout: consecutive steps with no long pause. */
data class WalkingBout(
    val startMs: Long,
    val endMs: Long,
    val steps: Int,
    /** Step intervals (ms) inside the bout, after removing implausible ones. */
    val intervalsMs: List<Long>,
) {
    val durationMs: Long get() = endMs - startMs
    val medianIntervalMs: Double get() = median(intervalsMs.map { it.toDouble() })
    val cadenceSpm: Double get() = 60_000.0 / medianIntervalMs
    val intervalCv: Double get() = cv(intervalsMs.map { it.toDouble() })
}

/**
 * Turns step timestamps into walking bouts and gait figures.
 *
 * A bout ends when two steps are more than [maxGapMs] apart; bouts with fewer than [minBoutSteps]
 * steps (shuffling around a room) are not walking. Intervals outside
 * [[minIntervalMs], [maxIntervalMs]] are dropped as missed or double-counted steps.
 */
class GaitAnalyzer(
    private val maxGapMs: Long = 2000,
    private val minBoutSteps: Int = 8,
    private val minIntervalMs: Long = 250,
    private val maxIntervalMs: Long = 2000,
) {
    fun bouts(stepTimesMs: List<Long>): List<WalkingBout> {
        if (stepTimesMs.isEmpty()) return emptyList()
        val sorted = stepTimesMs.sorted()
        val groups = mutableListOf(mutableListOf(sorted.first()))
        for (t in sorted.drop(1)) {
            if (t - groups.last().last() > maxGapMs) groups += mutableListOf(t) else groups.last() += t
        }
        return groups.filter { it.size >= minBoutSteps }.mapNotNull { steps ->
            val intervals = steps.zipWithNext { a, b -> b - a }.filter { it in minIntervalMs..maxIntervalMs }
            if (intervals.size < minBoutSteps - 1) null
            else WalkingBout(steps.first(), steps.last(), steps.size, intervals)
        }
    }

    /** Live figures over the most recent [window] intervals of the current bout. */
    fun live(stepTimesMs: List<Long>, nowMs: Long, window: Int = 20): LiveGait {
        val recent = stepTimesMs.takeLast(window + 1)
        val walking = recent.size >= 4 && nowMs - recent.last() <= maxGapMs
        if (!walking) return LiveGait(stepTimesMs.size, null, null, false)
        // Keep only the tail of the current bout.
        var start = recent.size - 1
        while (start > 0 && recent[start] - recent[start - 1] <= maxGapMs) start--
        val intervals = recent.subList(start, recent.size).zipWithNext { a, b -> (b - a).toDouble() }
            .filter { it in minIntervalMs.toDouble()..maxIntervalMs.toDouble() }
        if (intervals.size < 3) return LiveGait(stepTimesMs.size, null, null, true)
        return LiveGait(
            totalSteps = stepTimesMs.size,
            cadenceSpm = 60_000.0 / median(intervals),
            stepIntervalCv = cv(intervals),
            walking = true,
        )
    }
}

/** What the "Gait live" screen shows. Null figures mean "not walking long enough yet". */
data class LiveGait(
    val totalSteps: Int,
    val cadenceSpm: Double?,
    val stepIntervalCv: Double?,
    val walking: Boolean,
)

internal fun median(values: List<Double>): Double {
    require(values.isNotEmpty())
    val s = values.sorted()
    val mid = s.size / 2
    return if (s.size % 2 == 1) s[mid] else (s[mid - 1] + s[mid]) / 2
}

/** Coefficient of variation (sample std / mean). */
internal fun cv(values: List<Double>): Double {
    if (values.size < 2) return 0.0
    val mean = values.average()
    if (mean <= 0) return 0.0
    val variance = values.sumOf { (it - mean) * (it - mean) } / (values.size - 1)
    return sqrt(variance) / mean
}
