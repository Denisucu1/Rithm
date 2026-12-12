package app.ritm.app.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.ritm.app.api.RitmApiFactory
import app.ritm.app.appGraph
import app.ritm.app.messages.AlertChecker
import app.ritm.app.messages.GentleNotifier
import app.ritm.keyboard.RitmKeyboard
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * Daily job: queue yesterday's sensor metrics and the keyboard's hourly metrics, then upload
 * everything pending.
 * Runs only with consent and a configured identity; otherwise it does nothing.
 */
class DailySyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val graph = applicationContext.appGraph
        val settings = graph.settings.current
        if (!settings.readyToCollect) return Result.success()

        val yesterday = LocalDate.now().minusDays(1)
        graph.queue.enqueue(graph.sensors.getDailyMetrics(yesterday))
        RitmKeyboard.flushNow()

        if (!settings.readyToUpload) {
            graph.settings.recordSync("Not uploaded: backend URL or API key missing")
            return Result.success()
        }
        val uploader = Uploader(graph.queueStore, RitmApiFactory.create(settings.apiUrl), settings.apiKey)
        return when (val outcome = uploader.uploadAll()) {
            is UploadOutcome.Done -> {
                val rejected = if (outcome.rejected > 0) ", ${outcome.rejected} rejected" else ""
                graph.settings.recordSync("Uploaded ${outcome.sent} metrics$rejected")
                checkForMessage(settings.apiUrl, settings.apiKey, settings.userId)
                Result.success()
            }
            is UploadOutcome.RetryLater -> {
                graph.settings.recordSync("Will retry: ${outcome.reason}")
                Result.retry()
            }
        }
    }
}

/** Turns a new backend alert into a calm message on this phone (if the person wants them). */
private suspend fun CoroutineWorker.checkForMessage(apiUrl: String, apiKey: String, userId: String) {
    val messages = applicationContext.appGraph.messages
    if (!messages.enabled.value) return
    val message = AlertChecker(RitmApiFactory.create(apiUrl), apiKey, userId).newMessage(messages.lastAlertId) ?: return
    messages.receive(message)
    GentleNotifier.post(applicationContext, message)
}

object SyncScheduler {
    private const val DAILY = "ritm-daily-sync"
    private const val NOW = "ritm-sync-now"

    private val networkConstraint = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    fun scheduleDaily(context: Context) {
        val request = PeriodicWorkRequestBuilder<DailySyncWorker>(24, TimeUnit.HOURS)
            .setConstraints(networkConstraint)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(DAILY, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun syncNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<DailySyncWorker>()
            .setConstraints(networkConstraint)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, request)
    }

    fun cancelAll(context: Context) {
        WorkManager.getInstance(context).apply {
            cancelUniqueWork(DAILY)
            cancelUniqueWork(NOW)
        }
    }
}
