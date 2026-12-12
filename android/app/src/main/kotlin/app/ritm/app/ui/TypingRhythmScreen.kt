package app.ritm.app.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.ritm.app.R

/** Placeholder; the live demo screen arrives with M4. */
@Composable
fun TypingRhythmScreen(modifier: Modifier = Modifier) {
    Text(stringResource(R.string.tab_typing), modifier = modifier.padding(16.dp))
}
