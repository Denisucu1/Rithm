package app.ritm.app.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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

/** Lets the user enable and select the Ritm keyboard. */
@Composable
fun KeyboardSetupSection() {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(isRitmKeyboardEnabled(context)) }
    LifecycleResumeEffect(Unit) {
        enabled = isRitmKeyboardEnabled(context)
        onPauseOrDispose { }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.settings_keyboard_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(if (enabled) R.string.settings_keyboard_enabled else R.string.settings_keyboard_disabled),
            style = MaterialTheme.typography.bodySmall,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }) { Text(stringResource(R.string.settings_keyboard_enable)) }
            OutlinedButton(enabled = enabled, onClick = {
                context.getSystemService(InputMethodManager::class.java).showInputMethodPicker()
            }) { Text(stringResource(R.string.settings_keyboard_choose)) }
        }
    }
}

private fun isRitmKeyboardEnabled(context: Context): Boolean =
    context.getSystemService(InputMethodManager::class.java)
        .enabledInputMethodList
        .any { it.packageName == context.packageName }
