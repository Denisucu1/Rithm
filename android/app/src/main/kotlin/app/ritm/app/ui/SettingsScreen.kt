package app.ritm.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ritm.app.R
import app.ritm.app.appGraph
import app.ritm.app.settings.Settings
import app.ritm.app.sync.SyncScheduler
import app.ritm.keyboard.RitmKeyboard
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val graph = context.appGraph
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle()

    var apiUrl by remember { mutableStateOf(settings.apiUrl) }
    var apiKey by remember { mutableStateOf(settings.apiKey) }
    var userId by remember { mutableStateOf(settings.userId) }
    var saved by remember { mutableStateOf(false) }
    val userIdValid = userId.isBlank() || Settings.isValidId(userId.trim())

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenHeading(stringResource(R.string.settings_title))

        SettingsGroup {
            LanguageSection()
        }

        SettingsGroup {
            Text(stringResource(R.string.settings_connection_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.settings_connection_body), style = MaterialTheme.typography.bodySmall)

            OutlinedTextField(
                value = apiUrl, onValueChange = { apiUrl = it; saved = false },
                label = { Text(stringResource(R.string.settings_api_url)) },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            )
            OutlinedTextField(
                value = apiKey, onValueChange = { apiKey = it; saved = false },
                label = { Text(stringResource(R.string.settings_api_key)) },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
                visualTransformation = PasswordVisualTransformation(),
                // A password field: the Ritm keyboard ignores it completely.
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            )
            OutlinedTextField(
                value = userId, onValueChange = { userId = it; saved = false },
                label = { Text(stringResource(R.string.settings_user_id)) },
                supportingText = { Text(stringResource(if (userIdValid) R.string.settings_user_id_hint else R.string.settings_user_id_invalid)) },
                isError = !userIdValid,
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            Text(stringResource(R.string.settings_device_id, settings.deviceId), style = MaterialTheme.typography.bodySmall)

            Button(
                modifier = Modifier.fillMaxWidth(),
                enabled = userIdValid,
                onClick = {
                    graph.settings.update { it.copy(apiUrl = apiUrl, apiKey = apiKey, userId = userId) }
                    saved = true
                },
            ) { Text(stringResource(if (saved) R.string.settings_saved else R.string.settings_save)) }
        }

        SettingsGroup {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Switch(
                    checked = settings.collectionPaused,
                    onCheckedChange = { paused -> graph.settings.update { it.copy(collectionPaused = paused) } },
                )
                Text(stringResource(R.string.settings_pause))
            }
        }

        SettingsGroup {
            KeyboardSetupSection()
        }

        SettingsGroup {
            GentleMessagesSection()
        }

        Text(stringResource(R.string.settings_sensors_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.settings_sensors_body), style = MaterialTheme.typography.bodySmall)
        SensorAccessCard()

        DemoSection()

        Text(stringResource(R.string.settings_withdraw_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.settings_withdraw_body), style = MaterialTheme.typography.bodySmall)
        // Deleting is permanent, so it always asks first (a stray tap while scrolling must not erase data).
        var confirmWithdraw by remember { mutableStateOf(false) }
        OutlinedButton(onClick = { confirmWithdraw = true }) { Text(stringResource(R.string.settings_withdraw_button)) }
        if (confirmWithdraw) {
            AlertDialog(
                onDismissRequest = { confirmWithdraw = false },
                title = { Text(stringResource(R.string.settings_withdraw_confirm_title)) },
                text = { Text(stringResource(R.string.settings_withdraw_confirm_body)) },
                confirmButton = {
                    TextButton(onClick = {
                        confirmWithdraw = false
                        scope.launch {
                            SyncScheduler.cancelAll(context)
                            RitmKeyboard.clear()
                            graph.messages.clear()
                            graph.database.queuedMetricDao().clear()
                            graph.settings.update { it.copy(consentGiven = false) }
                        }
                    }) { Text(stringResource(R.string.settings_withdraw_confirm_yes)) }
                },
                dismissButton = {
                    TextButton(onClick = { confirmWithdraw = false }) { Text(stringResource(R.string.settings_withdraw_confirm_no)) }
                },
            )
        }

        TextButton(onClick = {}, enabled = false) {
            Text(stringResource(R.string.settings_footer), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun SettingsGroup(content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            content()
        }
    }
}
