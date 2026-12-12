package app.ritm.sensors

import app.ritm.core.contract.Metric
import app.ritm.core.contract.SensorRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * Produces the metrics of one family of signals (gait, gps, sleep and activity, screen) for a
 * device-local date. A collector omits what it cannot compute and never returns keyboard metrics.
 */
fun interface MetricCollector {
    suspend fun collect(date: LocalDate): List<Metric>
}

/**
 * Real [SensorRepository]: merges every collector's daily metrics and applies the source
 * priority (docs/contract.md section 7). A failing collector is skipped, so one missing
 * permission or sensor never hides the other signals.
 */
class SensorRepositoryImpl(
    private val collectors: List<MetricCollector>,
) : SensorRepository {

    override suspend fun getDailyMetrics(date: LocalDate): List<Metric> = withContext(Dispatchers.Default) {
        val rows = collectors.flatMap { collector ->
            try {
                collector.collect(date)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }
        SourcePriority.apply(
            rows.filter { it.date == date && it.source in FakeSensorRepository.SENSOR_SOURCES },
        )
    }
}
