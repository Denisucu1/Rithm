package app.ritm.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.ritm.app.R

/** Placeholder until the keyboard module lands (M2). */
@Composable
fun KeyboardSetupSection() {
    Text(stringResource(R.string.settings_keyboard_title), style = MaterialTheme.typography.titleMedium)
}
