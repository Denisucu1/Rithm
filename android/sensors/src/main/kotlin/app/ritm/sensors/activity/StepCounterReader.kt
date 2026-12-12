package app.ritm.sensors.activity

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import app.ritm.sensors.data.StepCounterDao
import app.ritm.sensors.data.StepCounterEntity
import app.ritm.sensors.permissions.SensorPermissions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.ZoneId
import kotlin.coroutines.resume

/** Reads the cumulative step counter once and stores the reading on the device. */
class StepCounterReader(private val context: Context, private val dao: StepCounterDao) {

    suspend fun readAndStore(timeoutMs: Long = 5_000): Boolean {
        if (!SensorPermissions.hasActivityRecognition(context)) return false
        val sm = context.getSystemService(SensorManager::class.java)
        val sensor = sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) ?: return false
        val value = withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine<Double> { cont ->
                val listener = object : SensorEventListener {
                    override fun onSensorChanged(event: SensorEvent) {
                        sm.unregisterListener(this)
                        if (cont.isActive) cont.resume(event.values[0].toDouble())
                    }

                    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
                }
                sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
                cont.invokeOnCancellation { sm.unregisterListener(listener) }
            }
        } ?: return false
        dao.insert(StepCounterEntity(System.currentTimeMillis(), value))
        return true
    }
}

/** Phone hourly steps for a date from stored step-counter readings. */
class StepCounterStore(private val dao: StepCounterDao, private val zone: ZoneId) {
    suspend fun hourly(date: LocalDate): DoubleArray? {
        val from = date.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val to = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val readings = dao.between(from, to).map { StepCounterReading(it.tMs, it.cumulative) }
        return PhoneSteps.hourly(readings, date, zone)
    }

    suspend fun pruneBefore(beforeMs: Long) = dao.deleteBefore(beforeMs)
}
