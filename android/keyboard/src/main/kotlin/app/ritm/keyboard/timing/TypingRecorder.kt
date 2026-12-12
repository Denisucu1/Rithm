package app.ritm.keyboard.timing

import app.ritm.core.contract.Metric
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * In-memory buffer of timing events grouped by device-local hour, plus a rolling window for the
 * live demo. Platform-free so it can be unit-tested; the IME feeds it through [RitmKeyboard].
 *
 * Hour attribution uses the wall-clock time of the key-down, derived from the uptime timestamps
 * with [wallNowMs] and [uptimeNowMs].
 */
class TypingRecorder(
    private val wallNowMs: () -> Long,
    private val uptimeNowMs: () -> Long,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val aggregator: KeystrokeAggregator = KeystrokeAggregator(),
    private val liveWindowMs: Long = LIVE_WINDOW_MS,
) {
    private val lock = Any()
    private val bySlot = linkedMapOf<HourSlot, MutableList<KeystrokeEvent>>()
    private val live = ArrayDeque<KeystrokeEvent>()

    /** Adds one key press. Returns true if an earlier hour is now complete and can be flushed. */
    fun record(event: KeystrokeEvent): Boolean = synchronized(lock) {
        val slot = slotOf(event.downTs)
        bySlot.getOrPut(slot) { mutableListOf() }.add(event)
        live.addLast(event)
        trimLive(event.upTs)
        bySlot.keys.any { it != slot }
    }

    /** Events of the last [liveWindowMs] milliseconds (uptime), for the live demo screen. */
    fun liveEvents(): List<KeystrokeEvent> = synchronized(lock) {
        trimLive(uptimeNowMs())
        live.toList()
    }

    /** Rolling aggregate of [liveEvents]; null when nothing was typed recently. */
    fun liveAggregate(): TypingAggregate? = aggregator.aggregate(liveEvents())

    /**
     * Builds hourly metrics. Hours before the current one are removed from the buffer once built.
     * With [includeCurrent], the current hour is also built from everything typed in it so far
     * (kept in memory; a later flush re-sends it with more data, which the backend upserts).
     */
    fun flush(identity: KeyboardIdentity, includeCurrent: Boolean): List<Metric> = synchronized(lock) {
        val current = slotOf(uptimeNowMs())
        val now = Instant.ofEpochMilli(wallNowMs())
        val out = mutableListOf<Metric>()
        val iterator = bySlot.entries.iterator()
        while (iterator.hasNext()) {
            val (slot, events) = iterator.next()
            val isCurrent = slot == current
            if (isCurrent && !includeCurrent) continue
            aggregator.aggregate(events)?.let { out += KeyboardMetrics.hourly(it, identity, slot, now) }
            if (!isCurrent) iterator.remove()
        }
        out
    }

    /** Drops everything, e.g. when consent is withdrawn. */
    fun clear() = synchronized(lock) {
        bySlot.clear()
        live.clear()
    }

    private fun slotOf(uptimeMs: Long): HourSlot {
        val wallMs = wallNowMs() - (uptimeNowMs() - uptimeMs)
        val t = ZonedDateTime.ofInstant(Instant.ofEpochMilli(wallMs), zone())
        return HourSlot(t.toLocalDate(), t.hour)
    }

    private fun trimLive(nowUptimeMs: Long) {
        while (live.isNotEmpty() && live.first().upTs < nowUptimeMs - liveWindowMs) live.removeFirst()
    }

    companion object {
        const val LIVE_WINDOW_MS = 60_000L
    }
}
