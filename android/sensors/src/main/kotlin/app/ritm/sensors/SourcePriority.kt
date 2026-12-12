package app.ritm.sensors

import app.ritm.core.contract.DeviceType
import app.ritm.core.contract.Metric
import app.ritm.core.contract.Source

/**
 * Source priority (docs/contract.md section 7): for SLEEP and ACTIVITY metrics, watch data wins
 * over the phone's own estimate. Priority is WATCH > WATCH_VIRTUAL > PHONE, applied per
 * (metric, date). Exactly one row per (metric, date) is kept for those sources.
 */
object SourcePriority {
    private val PRIORITISED = setOf(Source.SLEEP, Source.ACTIVITY)

    fun apply(rows: List<Metric>): List<Metric> {
        val (prioritised, others) = rows.partition { it.source in PRIORITISED }
        val winners = prioritised
            .groupBy { it.metric to it.date }
            .values
            .map { candidates -> candidates.minBy { rank(it.deviceType) } }
        return others + winners
    }

    fun rank(type: DeviceType): Int = when (type) {
        DeviceType.WATCH -> 0
        DeviceType.WATCH_VIRTUAL -> 1
        DeviceType.PHONE -> 2
        DeviceType.DESKTOP -> 3
    }
}
