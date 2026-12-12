package app.ritm.simulator

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/** The virtual watch: pick a scenario, write it to Health Connect, or clear it. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val writer = HealthConnectWriter(applicationContext)
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) { VirtualWatchScreen(writer) }
            }
        }
    }
}

@Composable
private fun VirtualWatchScreen(writer: HealthConnectWriter) {
    val scope = rememberCoroutineScope()
    val zone = remember { ZoneId.systemDefault() }
    var scenario by remember { mutableStateOf(Scenario.HEALTHY_90) }
    var granted by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }
    var status by remember { mutableStateOf<String?>(null) }
    val endDate = remember { LocalDate.now(zone).minusDays(1) }
    val days = remember(scenario) { ScenarioGenerator.generate(scenario, endDate, zone) }

    val permissionLauncher = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract(),
    ) { result -> granted = result.containsAll(writer.permissions) }

    LaunchedEffect(Unit) { granted = writer.hasPermissions() }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Ritm virtual watch", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Writes simulated sleep and steps into Health Connect, so Ritm can be demoed without " +
                "a real watch. Ritm reads this data as device type \"watch_virtual\".",
            style = MaterialTheme.typography.bodyMedium,
        )

        when {
            !writer.isAvailable() -> Text("Health Connect is not available on this phone.", color = MaterialTheme.colorScheme.error)
            !granted -> Button(onClick = { permissionLauncher.launch(writer.permissions) }) {
                Text("Allow writing sleep and steps")
            }
        }

        Text("Scenario", style = MaterialTheme.typography.titleMedium)
        Scenario.entries.forEach { s ->
            Row(
                Modifier.fillMaxWidth().selectable(selected = s == scenario, onClick = { scenario = s }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = s == scenario, onClick = { scenario = s })
                Column {
                    Text(s.label, style = MaterialTheme.typography.bodyLarge)
                    Text(s.description, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        Card {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Preview: ${days.first().date} to ${days.last().date}", style = MaterialTheme.typography.titleSmall)
                Text("Daily steps", style = MaterialTheme.typography.labelMedium)
                Sparkline(days.map { it.totalSteps.toFloat() }, MaterialTheme.colorScheme.primary)
                Text("Sleep (hours)", style = MaterialTheme.typography.labelMedium)
                Sparkline(days.map { it.sleepHours.toFloat() }, MaterialTheme.colorScheme.tertiary)
            }
        }

        Button(
            enabled = granted && !busy,
            onClick = {
                busy = true
                status = null
                scope.launch {
                    status = runCatching { writer.write(days) { progress = it } }
                        .fold({ "Wrote ${days.size} days of \"${scenario.label}\"." }, { "Could not write: ${it.message}" })
                    busy = false
                }
            },
        ) { Text("Write ${days.size} days to Health Connect") }

        OutlinedButton(
            enabled = granted && !busy,
            onClick = {
                busy = true
                scope.launch {
                    status = runCatching { writer.clearAll() }
                        .fold({ "All simulated data cleared." }, { "Could not clear: ${it.message}" })
                    busy = false
                }
            },
        ) { Text("Clear all simulated data") }

        if (busy) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        status?.let { Text(it) }
    }
}

@Composable
private fun Sparkline(values: List<Float>, color: Color) {
    Canvas(Modifier.fillMaxWidth().height(64.dp)) {
        if (values.size < 2) return@Canvas
        val lo = values.min()
        val hi = values.max().coerceAtLeast(lo + 1e-3f)
        val path = Path()
        values.forEachIndexed { i, v ->
            val p = Offset(size.width * i / (values.size - 1), size.height * (1 - (v - lo) / (hi - lo)))
            if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
        }
        drawPath(path, color, style = Stroke(width = 2.dp.toPx()))
    }
}
