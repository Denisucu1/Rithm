package app.ritm.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ritm.app.R
import app.ritm.app.appGraph
import app.ritm.app.data.QueuedMetric
import app.ritm.app.data.UploadState
import app.ritm.app.sync.SyncScheduler
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale

/** Lists the metrics queued for today and yesterday, with their upload state. */
@Composable
fun TodayScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val graph = context.appGraph
    val scope = rememberCoroutineScope()
    val today = remember { LocalDate.now() }
    val dao = graph.database.queuedMetricDao()

    val todayRows by dao.observeForDate(today.toString()).collectAsStateWithLifecycle(emptyList())
    val yesterdayRows by dao.observeForDate(today.minusDays(1).toString()).collectAsStateWithLifecycle(emptyList())
    val pending by dao.observePendingCount().collectAsStateWithLifecycle(0)
    val sync by graph.settings.syncStatus.collectAsStateWithLifecycle()
    val settings by graph.settings.settings.collectAsStateWithLifecycle()
    val pendingMessage by graph.messages.pending.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.today_title), style = MaterialTheme.typography.headlineMedium)
                Text(stringResource(R.string.today_purpose), style = MaterialTheme.typography.bodyMedium)
                pendingMessage?.let {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = graph.messages::openMessage,
                    ) {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(R.string.message_title), style = MaterialTheme.typography.headlineSmall)
                            Text(stringResource(R.string.message_card_body), style = MaterialTheme.typography.bodyLarge)
                            Button(onClick = graph.messages::openMessage) { Text(stringResource(R.string.message_card_open)) }
                        }
                    }
                }
                if (!settings.readyToCollect) {
                    Text(stringResource(R.string.today_setup_needed), color = MaterialTheme.colorScheme.error)
                }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.today_pending, pending))
                        val last = sync?.let {
                            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it.atEpochMs)) +
                                " — " + it.message
                        } ?: stringResource(R.string.today_never_synced)
                        Text(stringResource(R.string.today_last_sync, last), style = MaterialTheme.typography.bodySmall)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { SyncScheduler.syncNow(context) }) { Text(stringResource(R.string.today_sync_now)) }
                    OutlinedButton(
                        enabled = settings.readyToCollect,
                        onClick = {
                            scope.launch {
                                graph.queue.enqueue(graph.sensors.getDailyMetrics(today.minusDays(1)))
                            }
                        },
                    ) { Text(stringResource(R.string.today_collect_sensors)) }
                }
            }
        }
        section(R.string.today_section_today, todayRows)
        section(R.string.today_section_yesterday, yesterdayRows)
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.section(title: Int, rows: List<QueuedMetric>) {
    item {
        Text(
            stringResource(title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
    if (rows.isEmpty()) {
        item { Text(stringResource(R.string.today_empty), style = MaterialTheme.typography.bodySmall) }
    }
    items(rows, key = { it.identity }) { MetricRow(it) }
}

@Composable
private fun MetricRow(row: QueuedMetric) {
    Column {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text(row.metric, style = MaterialTheme.typography.bodyMedium)
                val where = row.source + (row.hour?.let { " · %02d:00".format(Locale.ROOT, it) } ?: "")
                Text(where, style = MaterialTheme.typography.bodySmall)
            }
            Column {
                Text(formatValue(row.value), style = MaterialTheme.typography.bodyLarge)
                Text(
                    when (row.state) {
                        UploadState.SENT -> stringResource(R.string.state_sent)
                        UploadState.REJECTED -> stringResource(R.string.state_rejected)
                        else -> stringResource(R.string.state_pending)
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        HorizontalDivider()
    }
}

private fun formatValue(v: Double): String =
    if (v == Math.rint(v) && kotlin.math.abs(v) < 1e9) v.toLong().toString() else "%.3f".format(Locale.ROOT, v).trimEnd('0')
