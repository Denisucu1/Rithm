package app.ritm.sensors.gait

import kotlin.math.min

/** Summary of one recorded window (a live session or a duty-cycled background sample). */
data class GaitWindow(
    val startMs: Long,
    val endMs: Long,
    /** Seconds the sensors were actually recorded. */
    val sampledSec: Double,
    /** Seconds of the day this window stands for (equal to [sampledSec] for a live session). */
    val coverageSec: Double,
    /** Seconds spent in walking bouts during the window. */
    val walkingSec: Double,
)

/** Summary of one walking bout, as stored on the device. */
data class GaitBoutSummary(
    val startMs: Long,
    val durationSec: Double,
    val steps: Int,
    val intervals: Int,
    val cadenceSpm: Double,
    val intervalCv: Double,
)

/** The three daily gait metrics; null = not enough data, omit the metric. */
data class GaitDay(val cadenceSpm: Double?, val stepIntervalCv: Double?, val walkingMinutes: Double?)

/**
 * Daily gait metrics (docs/contract.md section 3):
 * - `cadence_spm`: median cadence over the day's bouts, weighted by their step intervals;
 * - `step_interval_cv`: interval-weighted mean of the bouts' coefficients of variation;
 * - `walking_minutes`: walking time, each window scaled up by coverage / sampled time.
 */
object GaitDailyAggregator {
    const val MIN_STEPS_FOR_GAIT = 30
    const val MIN_COVERAGE_SEC_FOR_WALKING = 3600.0

    fun aggregate(windows: List<GaitWindow>, bouts: List<GaitBoutSummary>): GaitDay {
        val usable = bouts.filter { it.intervals > 0 && it.cadenceSpm > 0 }
        val enoughSteps = usable.sumOf { it.steps } >= MIN_STEPS_FOR_GAIT

        val cadence = if (enoughSteps) weightedMedian(usable.map { it.cadenceSpm to it.intervals.toDouble() }) else null
        val variability = if (enoughSteps) {
            usable.sumOf { it.intervalCv * it.intervals } / usable.sumOf { it.intervals }
        } else null

        val coverage = windows.sumOf { it.coverageSec }
        val walking = if (coverage >= MIN_COVERAGE_SEC_FOR_WALKING) {
            windows.filter { it.sampledSec > 0 }
                .sumOf { it.walkingSec * it.coverageSec / it.sampledSec } / 60.0
        } else null

        return GaitDay(
            cadenceSpm = cadence?.coerceIn(0.0, 300.0),
            stepIntervalCv = variability?.coerceIn(0.0, 1.0),
            walkingMinutes = walking?.let { min(it, 1440.0) },
        )
    }

    private fun weightedMedian(values: List<Pair<Double, Double>>): Double {
        val sorted = values.sortedBy { it.first }
        val half = sorted.sumOf { it.second } / 2
        var acc = 0.0
        for ((v, w) in sorted) {
            acc += w
            if (acc >= half) return v
        }
        return sorted.last().first
    }
}
