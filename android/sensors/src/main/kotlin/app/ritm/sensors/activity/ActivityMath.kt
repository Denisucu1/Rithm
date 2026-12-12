package app.ritm.sensors.activity

/** The daily activity metrics; null = omit. */
data class ActivityDay(
    val steps: Double?,
    val activeMinutes: Double?,
    val m10: Double?,
    val relativeAmplitude: Double?,
)

object ActivityMath {
    /** Cadence at or above this counts as at least moderate activity (steps per minute). */
    const val MODERATE_CADENCE = 100.0

    /** Mean hourly steps over the most active 10 consecutive hours of the day. */
    fun m10(hourly: DoubleArray): Double = windowMean(hourly, 10, max = true)

    /** Mean hourly steps over the least active 5 consecutive hours of the day. */
    fun l5(hourly: DoubleArray): Double = windowMean(hourly, 5, max = false)

    /** (M10 - L5) / (M10 + L5); null when the day has no steps at all. */
    fun relativeAmplitude(hourly: DoubleArray): Double? {
        val m = m10(hourly)
        val l = l5(hourly)
        if (m + l <= 0.0) return null
        return ((m - l) / (m + l)).coerceIn(0.0, 1.0)
    }

    /** Minutes with at least [MODERATE_CADENCE] steps. */
    fun activeMinutes(perMinute: DoubleArray): Double = perMinute.count { it >= MODERATE_CADENCE }.toDouble()

    fun fromHourly(hourly: DoubleArray, perMinute: DoubleArray?): ActivityDay {
        require(hourly.size == 24)
        return ActivityDay(
            steps = hourly.sum(),
            activeMinutes = perMinute?.let { activeMinutes(it) },
            m10 = m10(hourly),
            relativeAmplitude = relativeAmplitude(hourly),
        )
    }

    /** Only the daily total is known (coarse records): the intraday metrics are omitted. */
    fun totalOnly(steps: Double): ActivityDay = ActivityDay(steps, null, null, null)

    private fun windowMean(hourly: DoubleArray, width: Int, max: Boolean): Double {
        require(hourly.size >= width)
        val sums = (0..hourly.size - width).map { start -> (start until start + width).sumOf { hourly[it] } }
        return (if (max) sums.max() else sums.min()) / width
    }
}
