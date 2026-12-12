package app.ritm.keyboard.system

import app.ritm.keyboard.timing.TimingStats

/** One measured change: when it happened (uptime ms), whether it was a deletion, and the gap
 *  since the previous key in the same typing burst (null at the start of a burst). */
data class SystemKeystroke(val atMs: Long, val isDeletion: Boolean, val gapMs: Long?)

/**
 * Typing rhythm measured with the phone's own keyboard (e.g. Gboard) through text-change events.
 * Unlike the Ritm keyboard there are no key-down/key-up times, so:
 * - there is no hold time;
 * - the interval is press-to-press (time between two one-character changes), not release-to-press.
 */
data class SystemTypingAggregate(
    val keystrokes: Int,
    val intervalMedianMs: Double?,
    val intervalIqrMs: Double?,
    val deletionRate: Double,
)

class SystemTypingRecorder(
    private val uptimeNowMs: () -> Long,
    private val maxGapMs: Long = MAX_GAP_MS,
    private val liveWindowMs: Long = LIVE_WINDOW_MS,
) {
    private val lock = Any()
    private val live = ArrayDeque<SystemKeystroke>()
    private var lastAtMs: Long? = null

    fun onChange(atMs: Long, change: TextChange) = synchronized(lock) {
        when (change) {
            TextChange.TYPED, TextChange.DELETED -> {
                val gap = lastAtMs?.let { atMs - it }?.takeIf { it in 0..maxGapMs }
                live.addLast(SystemKeystroke(atMs, change == TextChange.DELETED, gap))
                lastAtMs = atMs
                trim(atMs)
            }
            // A multi-character change or a password field ends the burst.
            TextChange.OTHER, TextChange.IGNORED -> lastAtMs = null
        }
    }

    /** Ends the current burst, e.g. when focus moves to another field or app. */
    fun breakChain() = synchronized(lock) { lastAtMs = null }

    fun liveEvents(): List<SystemKeystroke> = synchronized(lock) {
        trim(uptimeNowMs())
        live.toList()
    }

    fun liveAggregate(): SystemTypingAggregate? {
        val events = liveEvents()
        if (events.isEmpty()) return null
        val gaps = events.mapNotNull { it.gapMs?.toDouble() }
        return SystemTypingAggregate(
            keystrokes = events.size,
            intervalMedianMs = gaps.takeIf { it.isNotEmpty() }?.let(TimingStats::median),
            intervalIqrMs = gaps.takeIf { it.isNotEmpty() }?.let(TimingStats::iqr),
            deletionRate = events.count { it.isDeletion }.toDouble() / events.size,
        )
    }

    fun clear() = synchronized(lock) {
        live.clear()
        lastAtMs = null
    }

    private fun trim(nowMs: Long) {
        while (live.isNotEmpty() && live.first().atMs < nowMs - liveWindowMs) live.removeFirst()
    }

    companion object {
        const val MAX_GAP_MS = 3_000L
        const val LIVE_WINDOW_MS = 60_000L
    }
}
