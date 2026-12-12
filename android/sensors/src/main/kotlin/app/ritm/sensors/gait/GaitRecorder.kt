package app.ritm.sensors.gait

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import app.ritm.sensors.permissions.SensorPermissions

/** Which sensor feeds the step times. */
enum class GaitSensorMode { ACCELEROMETER, STEP_DETECTOR, STEP_COUNTER, NONE }

/** Step times recorded between [GaitRecorder.start] and [GaitRecorder.stop]. */
data class GaitRecording(val startMs: Long, val endMs: Long, val stepTimesMs: List<Long>, val mode: GaitSensorMode)

/**
 * Records step times from the accelerometer (preferred), falling back to the hardware step
 * detector and then the step counter. Only step timestamps are kept, in memory.
 */
class GaitRecorder(
    private val context: Context,
    private val analyzer: GaitAnalyzer = GaitAnalyzer(),
) {
    private val sensorManager = context.getSystemService(SensorManager::class.java)
    private val lock = Any()
    private val steps = ArrayList<Long>()
    private var detector = StepDetector()
    private var counter = StepCounterSteps()
    private var thread: HandlerThread? = null
    private var startMs = 0L
    private var wallOffsetMs = 0L

    @Volatile
    var mode: GaitSensorMode = GaitSensorMode.NONE
        private set

    val isRecording: Boolean get() = thread != null

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val t = wallOffsetMs + event.timestamp / 1_000_000
            synchronized(lock) {
                when (event.sensor.type) {
                    Sensor.TYPE_ACCELEROMETER ->
                        detector.add(t, event.values[0], event.values[1], event.values[2])?.let { steps += it }
                    Sensor.TYPE_STEP_DETECTOR -> steps += t
                    Sensor.TYPE_STEP_COUNTER -> steps += counter.add(t, event.values[0])
                }
            }
        }

        override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
    }

    /** Starts recording; returns false when no usable sensor exists. */
    fun start(): Boolean {
        if (isRecording) return true
        val sensor = pickSensor() ?: return false
        synchronized(lock) {
            steps.clear()
            detector = StepDetector()
            counter = StepCounterSteps()
        }
        startMs = System.currentTimeMillis()
        wallOffsetMs = startMs - SystemClock.elapsedRealtime()
        val handlerThread = HandlerThread("ritm-gait").apply { start() }
        thread = handlerThread
        val delay = if (sensor.type == Sensor.TYPE_ACCELEROMETER) SAMPLING_PERIOD_US else SensorManager.SENSOR_DELAY_NORMAL
        sensorManager.registerListener(listener, sensor, delay, Handler(handlerThread.looper))
        return true
    }

    fun stop(): GaitRecording {
        sensorManager.unregisterListener(listener)
        thread?.quitSafely()
        thread = null
        val copy = synchronized(lock) { steps.toList() }
        return GaitRecording(startMs, System.currentTimeMillis(), copy, mode)
    }

    /** Current figures for the live screen. */
    fun live(): LiveGait {
        val copy = synchronized(lock) { steps.toList() }
        return analyzer.live(copy, System.currentTimeMillis())
    }

    private fun pickSensor(): Sensor? {
        sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
            mode = GaitSensorMode.ACCELEROMETER
            return it
        }
        if (SensorPermissions.hasActivityRecognition(context)) {
            sensorManager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)?.let {
                mode = GaitSensorMode.STEP_DETECTOR
                return it
            }
            sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)?.let {
                mode = GaitSensorMode.STEP_COUNTER
                return it
            }
        }
        mode = GaitSensorMode.NONE
        return null
    }

    private companion object {
        /** 50 Hz. */
        const val SAMPLING_PERIOD_US = 20_000
    }
}
