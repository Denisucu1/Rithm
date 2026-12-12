package app.ritm.sensors.permissions

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Requests every sensor permission in the order Android requires: activity recognition and
 * foreground location, then background location, then Health Connect. Usage access is a special
 * access the user grants in Settings; open [SensorPermissions.usageAccessSettingsIntent] for it.
 */
class SensorPermissionRequester internal constructor(
    private val context: Context,
    private val scope: CoroutineScope,
    private val launchRuntime: (Array<String>) -> Unit,
    private val launchHealthConnect: (Set<String>) -> Unit,
    private val onFinished: (SensorPermissionStatus) -> Unit,
) {
    private var step = 0

    /** Starts (or restarts) the request sequence. */
    fun requestAll() {
        step = 0
        next()
    }

    internal fun next() {
        val steps = SensorPermissions.runtimeRequestSteps
        while (step < steps.size) {
            val missing = steps[step].filterNot { SensorPermissions.isGranted(context, it) }
            step++
            if (missing.isNotEmpty()) {
                // Background location can only be asked once foreground location is granted.
                if (missing.any { it in SensorPermissions.backgroundLocation } &&
                    !SensorPermissions.hasForegroundLocation(context)
                ) continue
                launchRuntime(missing.toTypedArray())
                return
            }
        }
        scope.launch {
            if (step == steps.size && SensorPermissions.isHealthConnectAvailable(context)) {
                step++
                val missing = SensorPermissions.healthConnect - SensorPermissions.grantedHealthConnect(context)
                if (missing.isNotEmpty()) {
                    launchHealthConnect(missing)
                    return@launch
                }
            }
            onFinished(SensorPermissions.status(context))
        }
    }
}

@Composable
fun rememberSensorPermissionRequester(
    onFinished: (SensorPermissionStatus) -> Unit = {},
): SensorPermissionRequester {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val latestOnFinished = rememberUpdatedState(onFinished)
    val holder = remember { arrayOfNulls<SensorPermissionRequester>(1) }
    val runtime = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        holder[0]?.next()
    }
    val health = rememberLauncherForActivityResult(SensorPermissions.healthConnectRequestContract()) {
        holder[0]?.next()
    }
    return remember(context) {
        SensorPermissionRequester(
            context = context,
            scope = scope,
            launchRuntime = { runtime.launch(it) },
            launchHealthConnect = { health.launch(it) },
            onFinished = { latestOnFinished.value(it) },
        )
    }.also { holder[0] = it }
}
