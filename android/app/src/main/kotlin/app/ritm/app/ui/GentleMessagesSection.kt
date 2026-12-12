package app.ritm.app.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ritm.app.R
import app.ritm.app.appGraph
import app.ritm.app.messages.GentleNotifier

/** Turn the calm messages on or off, allow notifications, and preview one. */
@Composable
fun GentleMessagesSection() {
    val context = LocalContext.current
    val messages = context.appGraph.messages
    val enabled by messages.enabled.collectAsStateWithLifecycle()

    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun ensurePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !GentleNotifier.canPost(context)) {
            askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.messages_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.messages_body), style = MaterialTheme.typography.bodySmall)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Switch(checked = enabled, onCheckedChange = { on ->
                messages.setEnabled(on)
                if (on) ensurePermission()
            })
            Text(stringResource(R.string.messages_switch))
        }
        OutlinedButton(onClick = {
            ensurePermission()
            val sample = GentleNotifier.sample()
            messages.showSample(sample)
            GentleNotifier.post(context, sample)
        }) { Text(stringResource(R.string.messages_preview)) }
    }
}
