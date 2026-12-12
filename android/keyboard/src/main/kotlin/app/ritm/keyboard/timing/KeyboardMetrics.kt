package app.ritm.keyboard.timing

import app.ritm.core.contract.DeviceType
import app.ritm.core.contract.Metric
import app.ritm.core.contract.MetricName
import app.ritm.core.contract.Window
import java.time.Instant
import java.time.LocalDate

/** Pseudonymous ids the metrics are filed under; provided by the app after consent. */
data class KeyboardIdentity(val userId: String, val deviceId: String)

/** A device-local calendar hour, the window of every keyboard metric the phone sends. */
data class HourSlot(val date: LocalDate, val hour: Int)

object KeyboardMetrics {
    /** Builds the hourly keyboard metrics of one slot. Flight metrics are omitted when unknown. */
    fun hourly(
        aggregate: TypingAggregate,
        identity: KeyboardIdentity,
        slot: HourSlot,
        createdAt: Instant,
        deviceType: DeviceType = DeviceType.PHONE,
    ): List<Metric> {
        fun metric(name: MetricName, value: Double) = Metric(
            userId = identity.userId,
            deviceId = identity.deviceId,
            deviceType = deviceType,
            source = name.source,
            metric = name,
            value = value,
            unit = name.unit,
            window = Window.HOUR,
            date = slot.date,
            hour = slot.hour,
            createdAt = createdAt,
        )
        return buildList {
            add(metric(MetricName.HOLD_TIME_MEDIAN_MS, aggregate.holdMedianMs))
            aggregate.flightMedianMs?.let { add(metric(MetricName.FLIGHT_TIME_MEDIAN_MS, it)) }
            aggregate.flightIqrMs?.let { add(metric(MetricName.FLIGHT_TIME_IQR_MS, it)) }
            add(metric(MetricName.BACKSPACE_RATE, aggregate.backspaceRate))
            add(metric(MetricName.KEYSTROKES_COUNT, aggregate.keystrokes.toDouble()))
        }
    }
}
