package app.ritm.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ritm.app.R
import app.ritm.app.appGraph

/** Demo mode for presentations: daily signals from example data instead of the sensors. */
@Composable
fun DemoSection() {
    val context = LocalContext.current
    val graph = context.appGraph
    val settings by graph.settings.settings.collectAsStateWithLifecycle()

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.demo_title), style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Switch(checked = settings.demoMode, onCheckedChange = { on -> graph.settings.update { it.copy(demoMode = on) } })
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.demo_mode))
                Text(stringResource(R.string.demo_mode_body), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

