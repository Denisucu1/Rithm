package app.ritm.keyboard.timing

/** Aggregated typing rhythm for one window (an hour, or a rolling demo window). */
data class TypingAggregate(
    val keystrokes: Int,
    val holdMedianMs: Double,
    /** Null when the window has no flight (fewer than two keystrokes within a typing burst). */
    val flightMedianMs: Double?,
    val flightIqrMs: Double?,
    val backspaceRate: Double,
)

/**
 * Turns raw timing events into the catalogue's keyboard metrics (docs/contract.md section 3):
 * - hold = up - down of one press;
 * - flight = down of a press - up of the previous press, in press order. Gaps longer than
 *   [maxFlightMs] are pauses between bursts, not typing rhythm, and are skipped. Overlapping
 *   presses (next key down before the previous one is released) count as a flight of 0.
 */
class KeystrokeAggregator(
    private val maxFlightMs: Long = DEFAULT_MAX_FLIGHT_MS,
    private val maxHoldMs: Long = MAX_HOLD_MS,
) {
    fun aggregate(events: List<KeystrokeEvent>): TypingAggregate? {
        if (events.isEmpty()) return null
        val ordered = events.sortedBy { it.downTs }

        val holds = ordered.map { (it.upTs - it.downTs).coerceIn(0, maxHoldMs).toDouble() }
        val flights = ordered.zipWithNext { prev, next -> next.downTs - prev.upTs }
            .filter { it <= maxFlightMs }
            .map { it.coerceAtLeast(0).toDouble() }

        return TypingAggregate(
            keystrokes = ordered.size,
            holdMedianMs = TimingStats.median(holds),
            flightMedianMs = flights.takeIf { it.isNotEmpty() }?.let(TimingStats::median),
            flightIqrMs = flights.takeIf { it.isNotEmpty() }?.let(TimingStats::iqr),
            backspaceRate = ordered.count { it.isBackspace }.toDouble() / ordered.size,
        )
    }

    companion object {
        const val DEFAULT_MAX_FLIGHT_MS = 3_000L
        /** Upper bound of hold_time_median_ms in docs/schema/metric.json. */
        const val MAX_HOLD_MS = 5_000L
    }
}
