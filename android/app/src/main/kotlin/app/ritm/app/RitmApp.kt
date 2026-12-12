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

    /** Swapped for the real android/sensors implementation once feat/sensors merges. */
    val sensors: SensorRepository = FakeSensorRepository(
        fixtureJson = { app.assets.open(FakeSensorRepository.FIXTURE_ASSET).bufferedReader().use { it.readText() } },
        userId = { settings.current.userId },
        deviceId = { settings.current.deviceId },
    )

    fun onStart() {
        // The IME runs in this process; it records only while the host returns an identity.
        RitmKeyboard.host = object : KeyboardHost {
            override fun identity(): KeyboardIdentity? =
                settings.current.takeIf { it.readyToCollect }?.let { KeyboardIdentity(it.userId, it.deviceId) }

            override suspend fun deliver(metrics: List<Metric>) = queue.enqueue(metrics)
        }
        GentleNotifier.ensureChannel(app)
        if (settings.current.consentGiven) SyncScheduler.scheduleDaily(app)
    }
}

val android.content.Context.appGraph: AppGraph get() = (applicationContext as RitmApp).graph
