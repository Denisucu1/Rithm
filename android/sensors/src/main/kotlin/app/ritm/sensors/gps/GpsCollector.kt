package app.ritm.sensors.gps

import app.ritm.core.contract.Metric
import app.ritm.core.contract.MetricName
import app.ritm.sensors.MetricCollector
import app.ritm.sensors.MetricFactory
import java.time.LocalDate

/** Daily GPS mobility metrics. Only these aggregates leave the module; coordinates never do. */
class GpsCollector(
    private val store: MobilityStore,
    private val factory: MetricFactory,
) : MetricCollector {
    override suspend fun collect(date: LocalDate): List<Metric> {
        val day = store.day(date)
        return listOfNotNull(
            day.maxDistanceHomeKm?.let { factory.phone(MetricName.MAX_DISTANCE_HOME_KM, it, date) },
            day.uniquePlaces?.let { factory.phone(MetricName.UNIQUE_PLACES, it.toDouble(), date) },
            day.timeAtHomeRatio?.let { factory.phone(MetricName.TIME_AT_HOME_RATIO, it, date) },
            day.radiusOfGyrationKm?.let { factory.phone(MetricName.RADIUS_OF_GYRATION_KM, it, date) },
        )
    }
}
