package app.ritm.sensors

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import app.ritm.sensors.gait.GaitSamplingWorker
import java.util.concurrent.TimeUnit

/** Schedules the background sampling of android/sensors. Call once after onboarding. */
object SensorScheduler {
    private const val GAIT_WORK = "ritm-sensors-gait"

    fun schedule(context: Context) {
        val wm = WorkManager.getInstance(context)
        wm.enqueueUniquePeriodicWork(
            GAIT_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<GaitSamplingWorker>(
                GaitSamplingWorker.PERIOD.toMinutes(), TimeUnit.MINUTES,
            ).build(),
        )
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(GAIT_WORK)
    }
}
