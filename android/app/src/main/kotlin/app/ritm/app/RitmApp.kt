package app.ritm.app

import android.app.Application
import androidx.room.Room
import app.ritm.app.data.MetricQueue
import app.ritm.app.data.RitmDatabase
import app.ritm.app.data.RoomMetricQueueStore
import app.ritm.app.sensors.FakeSensorRepository
import app.ritm.app.messages.GentleNotifier
import app.ritm.app.messages.MessageStore
import app.ritm.app.settings.SettingsStore
import app.ritm.app.sync.SyncScheduler
import app.ritm.core.contract.Metric
import app.ritm.core.contract.SensorRepository
import app.ritm.sensors.RitmSensors
import app.ritm.sensors.SensorConfig
import app.ritm.sensors.SensorScheduler
import java.time.LocalDate
import app.ritm.keyboard.KeyboardHost
import app.ritm.keyboard.RitmKeyboard
import app.ritm.keyboard.timing.KeyboardIdentity

class RitmApp : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
        graph.onStart()
    }
}

/** Hand-written dependency graph; small enough not to need a DI framework. */
class AppGraph(private val app: Application) {
    val settings = SettingsStore(app)
    val messages = MessageStore(app)

    val database: RitmDatabase = Room.databaseBuilder(app, RitmDatabase::class.java, "ritm.db").build()
    val queueStore = RoomMetricQueueStore(database.queuedMetricDao())
    val queue = MetricQueue(queueStore)

    private val demoSensors = FakeSensorRepository(
        fixtureJson = { app.assets.open(FakeSensorRepository.FIXTURE_ASSET).bufferedReader().use { it.readText() } },
        userId = { settings.current.userId },
        deviceId = { settings.current.deviceId },
    )

    /**
     * Daily signals: the real android/sensors module, or the contract's example data while demo
     * mode is on (for presentations before any day has been measured).
     */
    val sensors: SensorRepository = object : SensorRepository {
        override suspend fun getDailyMetrics(date: LocalDate): List<Metric> {
            val s = settings.current
            if (!s.readyToCollect) return emptyList()
            if (s.demoMode) return demoSensors.getDailyMetrics(date)
            return RitmSensors.repository(app, SensorConfig(s.userId, s.deviceId)).getDailyMetrics(date)
        }
    }

    fun onStart() {
        // The IME runs in this process; it records only while the host returns an identity.
        RitmKeyboard.host = object : KeyboardHost {
            override fun identity(): KeyboardIdentity? =
                settings.current.takeIf { it.readyToCollect }?.let { KeyboardIdentity(it.userId, it.deviceId) }

            override suspend fun deliver(metrics: List<Metric>) = queue.enqueue(metrics)
        }
        GentleNotifier.ensureChannel(app)
        if (settings.current.consentGiven) {
            SyncScheduler.scheduleDaily(app)
            if (settings.current.sensorsSetupDone) SensorScheduler.schedule(app)
        }
    }
}

val android.content.Context.appGraph: AppGraph get() = (applicationContext as RitmApp).graph
