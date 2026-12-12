package app.ritm.app.sensors

import app.ritm.core.contract.DeviceType
import app.ritm.core.contract.Metric
import app.ritm.core.contract.SensorRepository
import app.ritm.core.contract.Source
import app.ritm.core.contract.Window
import app.ritm.core.json.MetricJson
import java.time.Clock
import java.time.LocalDate

/**
 * Stand-in for android/sensors until feat/sensors merges (docs/contract.md section 6).
 * Demo mode data: replays the daily, non-keyboard rows of docs/examples/metrics_sample.json for any date, under
 * the configured user and device ids. Follows the SensorRepository rules: DAY window only, no
 * KEYBOARD source, idempotent per date.
 */
class FakeSensorRepository(
    private val fixtureJson: () -> String,
    private val userId: () -> String,
    private val deviceId: () -> String,
    private val clock: Clock = Clock.systemDefaultZone(),
) : SensorRepository {

    override suspend fun getDailyMetrics(date: LocalDate): List<Metric> {
        val now = clock.instant()
        // Demo rows get their own device ids, so they never mix with real measurements (on the
        // phone or in the backend's per-device baselines).
        val phoneId = "${deviceId()}-demo"
        return MetricJson.decodeList(fixtureJson())
            .filter { it.window == Window.DAY && it.source != Source.KEYBOARD }
            .filter { it.deviceType == DeviceType.PHONE || it.deviceType == DeviceType.WATCH || it.deviceType == DeviceType.WATCH_VIRTUAL }
            .map { m ->
                // A real phone reports watch data as device_type=watch (section 7).
                val type = if (m.deviceType == DeviceType.PHONE) DeviceType.PHONE else DeviceType.WATCH
                m.copy(
                    userId = userId(),
                    deviceId = if (type == DeviceType.PHONE) phoneId else "$phoneId-watch",
                    deviceType = type,
                    date = date,
                    createdAt = now,
                )
            }
            .let(::applySourcePriority)
    }

    /** Watch rows win over phone rows for the same metric (docs/contract.md section 7). */
    private fun applySourcePriority(metrics: List<Metric>): List<Metric> {
        val watchMetrics = metrics.filter { it.deviceType == DeviceType.WATCH }.map { it.metric }.toSet()
        return metrics
            .filterNot { it.deviceType == DeviceType.PHONE && it.metric in watchMetrics }
            .distinctBy { Triple(it.deviceId, it.metric, it.date) }
    }

    companion object {
        const val FIXTURE_ASSET = "metrics_sample.json"
    }
}
