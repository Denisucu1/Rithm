package app.ritm.sensors.demo

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.ritm.core.contract.Metric
import app.ritm.sensors.FakeSensorRepository
import app.ritm.sensors.RitmSensors
import app.ritm.sensors.SensorConfig
import app.ritm.sensors.SensorScheduler
import app.ritm.sensors.gait.GaitLiveScreen
import app.ritm.sensors.permissions.SensorPermissionStatus
import app.ritm.sensors.permissions.SensorPermissions
import app.ritm.sensors.permissions.rememberSensorPermissionRequester
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale

/** Three tabs: Gait live, permissions and sampling, daily metrics. */
class DemoActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    var tab by remember { mutableIntStateOf(0) }
                    Column(Modifier.fillMaxSize().padding(top = 32.dp)) {
                        TabRow(selectedTabIndex = tab) {
                            listOf("Gait live", "Setup", "Daily metrics").forEachIndexed { i, title ->
                                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(title) })
                            }
                        }
                        when (tab) {
                            0 -> GaitLiveScreen()
                            1 -> SetupTab()
                            else -> MetricsTab()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupTab() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<SensorPermissionStatus?>(null) }
    var scheduled by remember { mutableStateOf(false) }
    val requester = rememberSensorPermissionRequester { status = it }
    LaunchedEffect(Unit) { status = SensorPermissions.status(context) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Permissions", style = MaterialTheme.typography.titleLarge)
        status?.let { s ->
            Check("Activity recognition", s.activityRecognition)
            Check("Location (foreground)", s.foregroundLocation)
            Check("Location (all the time)", s.backgroundLocation)
            Check("Usage access (screen events)", s.usageAccess)
            Check("Health Connect available", s.healthConnectAvailable)
            Check("Health Connect read sleep + steps", s.healthConnect)
            Check("Health Connect history (older than 30 days)", s.healthHistory)
        }
        Button(onClick = { requester.requestAll() }) { Text("Request permissions") }
        OutlinedButton(onClick = { context.startActivity(SensorPermissions.usageAccessSettingsIntent()) }) {
            Text("Open usage access settings")
        }
        OutlinedButton(onClick = { scope.launch { status = SensorPermissions.status(context) } }) {
            Text("Refresh")
        }
        Text("Background sampling", style = MaterialTheme.typography.titleLarge)
        Text("Gait + step counter and one location fix every 15 minutes (WorkManager).")
        Button(onClick = {
            SensorScheduler.schedule(context)
            scheduled = true
        }) { Text(if (scheduled) "Sampling scheduled" else "Start background sampling") }
    }
}

@Composable
private fun Check(label: String, ok: Boolean) {
    Text((if (ok) "OK   " else "--   ") + label, style = MaterialTheme.typography.bodyLarge)
}

@Composable
private fun MetricsTab() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<Metric>?>(null) }
    var title by remember { mutableStateOf("") }
    var virtualOnly by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf<LocalDate?>(null) }

    fun load(date: LocalDate, fake: Boolean) {
        shown = if (fake) null else date
        val config = SensorConfig(userId = "demo-user-001", phoneDeviceId = "phone-demo", virtualWatchOnly = virtualOnly)
        title = (if (fake) "Fake repository, " else if (virtualOnly) "Virtual watch only, " else "Real sensors, ") + date
        rows = null
        scope.launch {
            val repo = if (fake) FakeSensorRepository.fromAssets(context) else RitmSensors.repository(context, config)
            rows = repo.getDailyMetrics(date)
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { load(LocalDate.now().minusDays(1), fake = false) }) { Text("Yesterday") }
            Button(onClick = { load(LocalDate.now(), fake = false) }) { Text("Today") }
            OutlinedButton(onClick = { load(LocalDate.now().minusDays(1), fake = true) }) { Text("Fake") }
        }
        shown?.let { day ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { load(day.minusDays(7), fake = false) }) { Text("-7 days") }
                OutlinedButton(onClick = { load(day.minusDays(1), fake = false) }) { Text("< Previous day") }
                OutlinedButton(
                    onClick = { load(day.plusDays(1), fake = false) },
                    enabled = day.isBefore(LocalDate.now()),
                ) { Text("Next day >") }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Switch(checked = virtualOnly, onCheckedChange = { virtualOnly = it })
            Text("Use virtual watch only (demo)")
        }
        if (title.isNotEmpty()) Text(title, style = MaterialTheme.typography.titleMedium)
        rows?.let { list ->
            if (list.isEmpty()) Text("No metrics yet for this day (each one is omitted until it has enough data).")
            list.sortedWith(compareBy({ it.source }, { it.metric })).forEach { m ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(m.metric.wire, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "%.2f %s  [%s]".format(Locale.US, m.value, m.unit, m.deviceType.wire),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}
