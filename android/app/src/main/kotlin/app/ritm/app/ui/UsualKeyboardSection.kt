package app.ritm.app.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.ritm.app.R
import app.ritm.keyboard.system.SystemTypingService

/** PROTOTYPE: measure typing rhythm with the phone's own keyboard (accessibility service). */
@Composable
fun UsualKeyboardSection() {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(isUsualKeyboardServiceEnabled(context)) }
    LifecycleResumeEffect(Unit) {
        enabled = isUsualKeyboardServiceEnabled(context)
        onPauseOrDispose { }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.usual_keyboard_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.usual_keyboard_body), style = MaterialTheme.typography.bodySmall)
        Text(
            stringResource(if (enabled) R.string.usual_keyboard_on else R.string.usual_keyboard_off),
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedButton(onClick = {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }) { Text(stringResource(R.string.usual_keyboard_open_settings)) }
    }
}

fun isUsualKeyboardServiceEnabled(context: Context): Boolean {
    val mine = ComponentName(context, SystemTypingService::class.java).flattenToString()
    val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
    return enabled.split(':').any { it.equals(mine, ignoreCase = true) }
}
