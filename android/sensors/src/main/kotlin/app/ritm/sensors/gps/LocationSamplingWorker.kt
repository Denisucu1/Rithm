package app.ritm.sensors.gps

import android.annotation.SuppressLint
import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.ritm.sensors.data.SensorDatabase
import app.ritm.sensors.permissions.SensorPermissions
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Duration
import java.time.ZoneId
import kotlin.coroutines.resume

/**
 * Low-power periodic location sampling: one balanced-power fix (Wi-Fi/cell, about 100 m) every
 * [PERIOD], stored on the device only. Each run also aggregates finished days and deletes their
 * raw fixes. Nothing is logged.
 */
class LocationSamplingWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val store = MobilityStore(SensorDatabase.get(applicationContext), ZoneId.systemDefault())
        if (SensorPermissions.hasBackgroundLocation(applicationContext)) {
            currentFix()?.let { store.add(it) }
        }
        store.aggregateFinishedDays()
        return Result.success()
    }

    @SuppressLint("MissingPermission") // Checked in doWork.
    private suspend fun currentFix(): LocationSample? = withTimeoutOrNull(TIMEOUT.toMillis()) {
        val client = LocationServices.getFusedLocationProviderClient(applicationContext)
        val cancel = CancellationTokenSource()
        val location = suspendCancellableCoroutine<android.location.Location?> { cont ->
            client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cancel.token)
                .addOnSuccessListener { cont.resume(it) }
                .addOnFailureListener { cont.resume(null) }
            cont.invokeOnCancellation { cancel.cancel() }
        } ?: return@withTimeoutOrNull null
        if (!location.hasAccuracy() || location.accuracy > MAX_ACCURACY_M) return@withTimeoutOrNull null
        LocationSample(location.time, location.latitude, location.longitude, location.accuracy.toDouble())
    }

    companion object {
        val PERIOD: Duration = Duration.ofMinutes(15)
        private val TIMEOUT: Duration = Duration.ofSeconds(30)
        private const val MAX_ACCURACY_M = 500f
    }
}
