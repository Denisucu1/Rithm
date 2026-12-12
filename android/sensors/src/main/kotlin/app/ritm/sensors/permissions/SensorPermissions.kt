package app.ritm.sensors.permissions

import android.Manifest
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.content.ContextCompat
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord

/** What the passive sensors may currently use. Missing access only means fewer metrics. */
data class SensorPermissionStatus(
    val activityRecognition: Boolean,
    val foregroundLocation: Boolean,
    val backgroundLocation: Boolean,
    val usageAccess: Boolean,
    val healthConnectAvailable: Boolean,
    val healthConnect: Boolean,
    /** Optional: lets the watch history older than 30 days before the first grant be read. */
    val healthHistory: Boolean = false,
) {
    val allGranted: Boolean
        get() = activityRecognition && foregroundLocation && backgroundLocation && usageAccess &&
            (!healthConnectAvailable || healthConnect)
}

/**
 * Permission helper for activity recognition, location (including background), usage access
 * (screen events) and Health Connect.
 *
 * Request order matters on Android 11+: foreground location must be granted before background
 * location can be requested, and background location must be its own request. Use
 * [runtimeRequestSteps] in that order, then [healthConnectRequestContract].
 */
object SensorPermissions {

    val activityRecognition: List<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) listOf(Manifest.permission.ACTIVITY_RECOGNITION) else emptyList()

    val foregroundLocation: List<String> =
        listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

    val backgroundLocation: List<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) listOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION) else emptyList()

    /**
     * Health Connect read permissions used by the daily job. Without the history permission an
     * app reads only data from up to 30 days before its first grant; with it, the whole history
     * (needed to build a personal baseline from a watch worn for months).
     */
    val healthConnect: Set<String> = setOf(
        HealthPermission.getReadPermission(SleepSessionRecord::class),
        HealthPermission.getReadPermission(StepsRecord::class),
        HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND,
        HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY,
    )

    /** Health Connect permissions without which no watch metric can be read. */
    val healthConnectRequired: Set<String> = setOf(
        HealthPermission.getReadPermission(SleepSessionRecord::class),
        HealthPermission.getReadPermission(StepsRecord::class),
    )

    /** Runtime permission requests, in the order they must be launched. Empty steps are skipped. */
    val runtimeRequestSteps: List<List<String>> =
        listOf(activityRecognition + foregroundLocation, backgroundLocation).filter { it.isNotEmpty() }

    fun isGranted(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun hasActivityRecognition(context: Context): Boolean = activityRecognition.all { isGranted(context, it) }

    fun hasForegroundLocation(context: Context): Boolean = foregroundLocation.any { isGranted(context, it) }

    fun hasBackgroundLocation(context: Context): Boolean =
        hasForegroundLocation(context) && backgroundLocation.all { isGranted(context, it) }

    /** Usage access (special app access) is needed to read screen on/off events. */
    fun hasUsageAccess(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Opens the system screen where the user grants usage access. */
    fun usageAccessSettingsIntent(): Intent =
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun isHealthConnectAvailable(context: Context): Boolean =
        HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE

    /** Opens the Play Store page of Health Connect when it is missing or needs an update. */
    fun healthConnectInstallIntent(context: Context): Intent =
        Intent(Intent.ACTION_VIEW).apply {
            setPackage("com.android.vending")
            data = android.net.Uri.parse(
                "market://details?id=com.google.android.apps.healthdata&url=healthconnect%3A%2F%2Fonboarding",
            )
            putExtra("overlay", true)
            putExtra("callerId", context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    suspend fun grantedHealthConnect(context: Context): Set<String> {
        if (!isHealthConnectAvailable(context)) return emptySet()
        return HealthConnectClient.getOrCreate(context).permissionController.getGrantedPermissions()
    }

    suspend fun hasHealthConnect(context: Context): Boolean =
        grantedHealthConnect(context).containsAll(healthConnectRequired)

    /** Activity-result contract that shows the Health Connect permission screen. */
    fun healthConnectRequestContract(): ActivityResultContract<Set<String>, Set<String>> =
        PermissionController.createRequestPermissionResultContract()

    suspend fun status(context: Context): SensorPermissionStatus {
        val hcAvailable = isHealthConnectAvailable(context)
        val granted = if (hcAvailable) grantedHealthConnect(context) else emptySet()
        return SensorPermissionStatus(
            activityRecognition = hasActivityRecognition(context),
            foregroundLocation = hasForegroundLocation(context),
            backgroundLocation = hasBackgroundLocation(context),
            usageAccess = hasUsageAccess(context),
            healthConnectAvailable = hcAvailable,
            healthConnect = granted.containsAll(healthConnectRequired),
            healthHistory = HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY in granted,
        )
    }
}
