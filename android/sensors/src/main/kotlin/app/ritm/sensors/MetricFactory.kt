package app.ritm.sensors

import app.ritm.core.contract.DeviceType
import app.ritm.core.contract.Metric
import app.ritm.core.contract.MetricName
import app.ritm.core.contract.Window
import java.time.Clock
import java.time.Instant
import java.time.LocalDate

/** Builds daily [Metric] rows with the catalogue's source and unit filled in. */
class MetricFactory(
    private val config: SensorConfig,
    private val clock: Clock = Clock.systemUTC(),
) {
    fun phone(name: MetricName, value: Double, date: LocalDate): Metric =
        day(name, value, date, DeviceType.PHONE, config.phoneDeviceId)

    fun device(name: MetricName, value: Double, date: LocalDate, deviceType: DeviceType): Metric =
        day(name, value, date, deviceType, deviceIdFor(deviceType))

    fun deviceIdFor(deviceType: DeviceType): String = when (deviceType) {
        DeviceType.WATCH -> config.watchDeviceId
        DeviceType.WATCH_VIRTUAL -> config.virtualWatchDeviceId
        else -> config.phoneDeviceId
    }

    private fun day(
        name: MetricName,
        value: Double,
        date: LocalDate,
        deviceType: DeviceType,
        deviceId: String,
    ): Metric = Metric(
        userId = config.userId,
        deviceId = deviceId,
        deviceType = deviceType,
        source = name.source,
        metric = name,
        value = if (name.unit == "count") Math.round(value).toDouble() else value,
        unit = name.unit,
        window = Window.DAY,
        date = date,
        hour = null,
        createdAt = Instant.now(clock),
    )
}
