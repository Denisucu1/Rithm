package app.ritm.sensors

import android.content.Context
import app.ritm.core.contract.DeviceType
import app.ritm.core.contract.SensorRepository
import app.ritm.sensors.data.SensorDatabase
import app.ritm.sensors.gait.GaitCollector
import app.ritm.sensors.gait.GaitStore
import app.ritm.sensors.gps.GpsCollector
import app.ritm.sensors.gps.MobilityStore
import app.ritm.sensors.activity.StepCounterStore
import app.ritm.sensors.health.HealthConnectSource
import app.ritm.sensors.screen.ScreenEventReader

/** Entry point for android/app: builds the real [SensorRepository]. */
object RitmSensors {
    fun repository(context: Context, config: SensorConfig): SensorRepository {
        val app = context.applicationContext
        val db = SensorDatabase.get(app)
        val factory = MetricFactory(config)
        val screen = ScreenEventReader(app)
        return SensorRepositoryImpl(
            listOf(
                GaitCollector(GaitStore(db.gaitDao(), config.zone), factory),
                SleepActivityCollector(
                    health = HealthConnectSource(
                        app,
                        config.zone,
                        if (config.virtualWatchOnly) listOf(DeviceType.WATCH_VIRTUAL) else listOf(DeviceType.WATCH, DeviceType.WATCH_VIRTUAL),
                    ),
                    screen = screen,
                    phoneSteps = StepCounterStore(db.stepCounterDao(), config.zone),
                    factory = factory,
                    zone = config.zone,
                ),
                ScreenCollector(screen, factory, config.zone),
                GpsCollector(MobilityStore(db, config.zone), factory),
            ),
        )
    }
}
