package app.ritm.sensors.gait

/**
 * Step-counter fallback: turns cumulative step-counter readings into step timestamps, spreading
 * the steps of each increase evenly between two readings. Used when the phone has no
 * accelerometer stream we can use. Decreasing readings mean a reboot and restart the count.
 */
class StepCounterSteps {
    private var lastValue: Float? = null
    private var lastT: Long = 0

    /** Adds one cumulative reading; returns the timestamps of the steps it adds. */
    fun add(tMs: Long, cumulative: Float): List<Long> {
        val previous = lastValue
        val previousT = lastT
        lastValue = cumulative
        lastT = tMs
        if (previous == null || cumulative < previous || tMs <= previousT) return emptyList()
        val n = (cumulative - previous).toInt()
        if (n <= 0) return emptyList()
        val span = tMs - previousT
        // A big jump after a long silence cannot be timed; treat it as untimed steps.
        if (span > n * MAX_INTERVAL_MS) return emptyList()
        return (1..n).map { previousT + span * it / n }
    }

    private companion object {
        const val MAX_INTERVAL_MS = 2000L
    }
}
