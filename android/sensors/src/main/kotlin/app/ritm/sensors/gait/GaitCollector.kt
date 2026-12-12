package app.ritm.sensors.gait

import app.ritm.core.contract.Metric
import app.ritm.core.contract.MetricName
import app.ritm.sensors.MetricCollector
import app.ritm.sensors.MetricFactory
import java.time.LocalDate

/** Daily `cadence_spm`, `step_interval_cv` and `walking_minutes` from stored gait windows. */
class GaitCollector(
    private val store: GaitStore,
    private val factory: MetricFactory,
) : MetricCollector {
    override suspend fun collect(date: LocalDate): List<Metric> {
        val day = store.day(date.toString())
        return listOfNotNull(
            day.cadenceSpm?.let { factory.phone(MetricName.CADENCE_SPM, it, date) },
            day.stepIntervalCv?.let { factory.phone(MetricName.STEP_INTERVAL_CV, it, date) },
            day.walkingMinutes?.let { factory.phone(MetricName.WALKING_MINUTES, it, date) },
        )
    }
}
