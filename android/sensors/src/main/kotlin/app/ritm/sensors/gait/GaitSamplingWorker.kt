package app.ritm.sensors.gait

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.ritm.sensors.activity.StepCounterReader
import app.ritm.sensors.data.SensorDatabase
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Duration

/**
 * Duty-cycled sampling: reads the step counter, then records [SAMPLE] of steps every [PERIOD] and stores it as a window
 * that stands for the whole period. Android may not deliver sensor events to a background app;
 * then the window simply holds no steps and the day's gait metrics come from live sessions.
 */
class GaitSamplingWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val db = SensorDatabase.get(applicationContext)
        // Phone fallback for daily steps: one step-counter reading per run.
        val counter = StepCounterReader(applicationContext, db.stepCounterDao())
        counter.readAndStore()
        db.stepCounterDao().deleteBefore(System.currentTimeMillis() - RETENTION.toMillis())

        val recorder = GaitRecorder(applicationContext)
        if (!recorder.start()) return Result.success()
        try {
            delay(SAMPLE.toMillis())
        } finally {
            val recording = recorder.stop()
            withContext(NonCancellable) {
                val store = GaitStore(db.gaitDao())
                store.save(recording, coverageSec = PERIOD.seconds.toDouble())
                store.pruneBefore(System.currentTimeMillis() - RETENTION.toMillis())
            }
        }
        return Result.success()
    }

    companion object {
        val PERIOD: Duration = Duration.ofMinutes(15)
        val SAMPLE: Duration = Duration.ofSeconds(60)
        val RETENTION: Duration = Duration.ofDays(35)
    }
}
