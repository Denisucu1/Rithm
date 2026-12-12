package app.ritm.sensors

import android.content.Context
import app.ritm.core.contract.SensorRepository
import app.ritm.sensors.data.SensorDatabase
import app.ritm.sensors.gait.GaitCollector
import app.ritm.sensors.gait.GaitStore

/** Entry point for android/app: builds the real [SensorRepository]. */
object RitmSensors {
    fun repository(context: Context, config: SensorConfig): SensorRepository {
        val app = context.applicationContext
        val db = SensorDatabase.get(app)
        val factory = MetricFactory(config)
        return SensorRepositoryImpl(
            listOf(
                GaitCollector(GaitStore(db.gaitDao(), config.zone), factory),
            ),
        )
    }
}
