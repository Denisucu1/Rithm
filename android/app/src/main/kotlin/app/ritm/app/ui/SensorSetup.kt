package app.ritm.app.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.ritm.app.R
import app.ritm.app.appGraph
import app.ritm.sensors.SensorScheduler
import app.ritm.sensors.permissions.SensorPermissionStatus
import app.ritm.sensors.permissions.SensorPermissions
import app.ritm.sensors.permissions.rememberSensorPermissionRequester
import kotlinx.coroutines.launch

/** Current sensor access, refreshed whenever the screen comes back (e.g. from system settings). */
@Composable
private fun rememberSensorStatus(): Pair<SensorPermissionStatus?, () -> Unit> {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<SensorPermissionStatus?>(null) }
    val refresh: () -> Unit = { scope.launch { status = SensorPermissions.status(context) } }
    LifecycleResumeEffect(Unit) {
        refresh()
        onPauseOrDispose { }
    }
    return status to refresh
}

/**
 * What the sensors can measure, each with plain words and whether access is given, plus the
 * buttons to give it. Used after consent and in Settings.
 */
@Composable
fun SensorAccessCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val (status, refresh) = rememberSensorStatus()
    val requester = rememberSensorPermissionRequester { refresh() }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AccessRow(Icons.AutoMirrored.Outlined.DirectionsWalk, R.string.access_walking, R.string.access_walking_body, status?.activityRecognition)
        AccessRow(Icons.Outlined.Place, R.string.access_outings, R.string.access_outings_body, status?.let { it.foregroundLocation && it.backgroundLocation })
        if (status?.healthConnectAvailable != false) {
            AccessRow(Icons.Outlined.Bedtime, R.string.access_watch, R.string.access_watch_body, status?.healthConnect)
        }
        AccessRow(Icons.Outlined.Smartphone, R.string.access_phone, R.string.access_phone_body, status?.usageAccess)

        val everything = status?.allGranted == true
        Button(onClick = { requester.requestAll() }, enabled = !everything, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(if (everything) R.string.access_all_given else R.string.access_allow))
        }
        if (status?.usageAccess == false) {
            OutlinedButton(onClick = { openUsageAccess(context) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.access_open_usage))
            }
        }
    }
}

private fun openUsageAccess(context: Context) =
    context.startActivity(SensorPermissions.usageAccessSettingsIntent().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

@Composable
private fun AccessRow(icon: ImageVector, title: Int, body: Int, granted: Boolean?) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(body), style = MaterialTheme.typography.bodySmall)
            }
            Icon(
                if (granted == true) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                contentDescription = stringResource(if (granted == true) R.string.access_granted else R.string.access_missing),
                tint = if (granted == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(26.dp),
            )
        }
    }
}

/** Shown once after consent: explains each kind of access before Android asks for it. */
@Composable
fun SensorSetupScreen() {
    val context = LocalContext.current
    val graph = context.appGraph
    val finish = {
        graph.settings.update { it.copy(sensorsSetupDone = true) }
        SensorScheduler.schedule(context)
    }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(R.string.setup_intro), style = MaterialTheme.typography.bodyLarge)
        SensorAccessCard()
        Text(stringResource(R.string.setup_privacy), style = MaterialTheme.typography.bodySmall)
        Button(onClick = finish, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.setup_continue)) }
        TextButton(onClick = finish, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text(stringResource(R.string.setup_later))
        }
    }
}
