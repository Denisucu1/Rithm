package app.ritm.sensors.activity

/** Length and step count of one step record, as stored in Health Connect. */
data class StepSpan(val durationMs: Long, val count: Long)

/**
 * Whether a day's step records are fine-grained enough for hourly and per-minute metrics.
 *
 * Some apps store steps as long blocks (for example one record for the whole day). Health
 * Connect then spreads each block evenly over its time range, so every hour and minute looks
 * the same and M10, relative amplitude and active minutes would be artefacts. Those metrics are
 * omitted unless at least [MIN_INTRADAY_SHARE] of the steps come from records of at most
 * [MAX_RECORD_MS].
 */
object StepResolution {
    const val MAX_RECORD_MS = 60 * 60_000L
    const val MIN_INTRADAY_SHARE = 0.8

    fun isIntraday(spans: List<StepSpan>): Boolean {
        val total = spans.sumOf { it.count }
        if (total <= 0) return false
        val fine = spans.filter { it.durationMs <= MAX_RECORD_MS }.sumOf { it.count }
        return fine.toDouble() / total >= MIN_INTRADAY_SHARE
    }
}
