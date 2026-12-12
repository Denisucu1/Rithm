package app.ritm.sensors.screen

import java.time.LocalDate
import java.time.ZoneId

/** A screen event: on/off transition or an unlock. No app or content information. */
data class ScreenEvent(val tMs: Long, val type: Type) {
    enum class Type { SCREEN_ON, SCREEN_OFF, UNLOCK }
}

data class ScreenDay(val nightScreenMinutes: Double, val dailySessions: Int)

object ScreenMath {
    /**
     * Screen-on intervals (end exclusive, as `first..last`) between [fromMs] and [toMs]. If the
     * first transition is SCREEN_OFF, the screen was on from [fromMs].
     */
    fun onIntervals(events: List<ScreenEvent>, fromMs: Long, toMs: Long): List<LongRange> {
        val transitions = events.filter { it.type != ScreenEvent.Type.UNLOCK }.sortedBy { it.tMs }
        if (transitions.isEmpty()) return emptyList()
        val out = mutableListOf<LongRange>()
        var onSince: Long? = if (transitions.first().type == ScreenEvent.Type.SCREEN_OFF) fromMs else null
        for (e in transitions) {
            when (e.type) {
                ScreenEvent.Type.SCREEN_ON -> if (onSince == null) onSince = e.tMs
                ScreenEvent.Type.SCREEN_OFF -> onSince?.let {
                    if (e.tMs > it) out += it until e.tMs
                    onSince = null
                }
                ScreenEvent.Type.UNLOCK -> Unit
            }
        }
        onSince?.let { if (toMs > it) out += it until toMs }
        return out
    }

    /**
     * `night_screen_minutes`: screen-on minutes between 00:00 and 05:00 of [date].
     * `daily_sessions`: unlocks on [date]; on a phone without a lock screen, screen-on events.
     */
    fun day(events: List<ScreenEvent>, intervals: List<LongRange>, date: LocalDate, zone: ZoneId): ScreenDay {
        val midnight = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val fiveAm = date.atTime(5, 0).atZone(zone).toInstant().toEpochMilli()
        val nextMidnight = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val nightMs = intervals.sumOf { r ->
            (minOf(r.last + 1, fiveAm) - maxOf(r.first, midnight)).coerceAtLeast(0)
        }
        val today = events.filter { it.tMs in midnight until nextMidnight }
        val unlocks = today.count { it.type == ScreenEvent.Type.UNLOCK }
        val sessions = if (unlocks > 0) unlocks else today.count { it.type == ScreenEvent.Type.SCREEN_ON }
        return ScreenDay((nightMs / 60_000.0).coerceIn(0.0, 300.0), sessions)
    }
}
