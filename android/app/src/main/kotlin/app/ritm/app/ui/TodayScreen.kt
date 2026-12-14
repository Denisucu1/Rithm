package app.ritm.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.automirrored.outlined.DirectionsRun
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.vector.ImageVector
import java.time.format.DateTimeFormatter
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.work.WorkInfo
import androidx.work.WorkManager
import app.ritm.app.settings.SyncKind
import app.ritm.app.settings.SyncStatus
import java.time.Instant
import java.time.ZoneId
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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

/**
 * Today and yesterday in plain words, grouped by everyday area, plus where the data stands.
 * The raw metric list stays available under "Technical details".
 */
@Composable
fun TodayScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val graph = context.appGraph
    val scope = rememberCoroutineScope()
    val today = remember { LocalDate.now() }
    val dao = graph.database.queuedMetricDao()

    // null until the database answers, so a cold start does not flash "Nothing collected yet".
    val todayRows by dao.observeForDate(today.toString()).collectAsStateWithLifecycle(null)
    val yesterdayRows by dao.observeForDate(today.minusDays(1).toString()).collectAsStateWithLifecycle(null)
    val pending by dao.observePendingCount().collectAsStateWithLifecycle(0)
    val sync by graph.settings.syncStatus.collectAsStateWithLifecycle()
    val syncWork by remember { WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(SyncScheduler.NOW) }
        .collectAsStateWithLifecycle(emptyList())
    val syncing = syncWork.any { it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED }
    val settings by graph.settings.settings.collectAsStateWithLifecycle()
    val pendingMessage by graph.messages.pending.collectAsStateWithLifecycle()
    val locale = LocalConfiguration.current.locales[0]
    var showDetails by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    ScreenHeading(stringResource(R.string.app_name))
                    Text(
                        today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", locale)).replaceFirstChar { it.titlecase(locale) },
                        modifier = Modifier.weight(1f).padding(start = 12.dp),
                        textAlign = TextAlign.End,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (!settings.readyToCollect) {
                    Text(stringResource(R.string.today_setup_needed), color = MaterialTheme.colorScheme.error)
                }
                SyncStatusCard(pending, sync, syncing) { SyncScheduler.syncNow(context) }
                pendingMessage?.let {
                    Card(modifier = Modifier.fillMaxWidth(), onClick = graph.messages::openMessage) {
                        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Icon(
                                Icons.Outlined.MailOutline, null,
                                Modifier.background(Color(0xFFFFE6EF), CircleShape).padding(10.dp),
                                tint = MaterialTheme.colorScheme.tertiary,
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(stringResource(R.string.message_title), style = MaterialTheme.typography.titleMedium)
                                Text(stringResource(R.string.message_card_body), style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(stringResource(R.string.message_card_open), color = Iris,
                                    style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
                            }
                        }
                    }
                }
            }
        }
        daySection(R.string.today_section_today, todayRows, locale)
        daySection(R.string.today_section_yesterday, yesterdayRows, locale)
        item {
            TextButton(enabled = settings.readyToCollect, onClick = {
                scope.launch { graph.queue.enqueue(graph.sensors.getDailyMetrics(today.minusDays(1))) }
            }) { Text(stringResource(R.string.today_collect_sensors)) }
            Text(stringResource(R.string.today_purpose), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
        }
        item {
            TextButton(onClick = { showDetails = !showDetails }, modifier = Modifier.padding(top = 8.dp)) {
                Text(stringResource(if (showDetails) R.string.today_hide_details else R.string.today_show_details))
            }
        }
        if (showDetails) {
            item { Text(stringResource(R.string.today_details_note), style = MaterialTheme.typography.bodySmall) }
            items(todayRows.orEmpty() + yesterdayRows.orEmpty(), key = { it.identity }) { MetricRow(it) }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

/** One sentence about what is waiting, one about the last attempt, in plain words. */
@Composable
private fun SyncStatusCard(pending: Int, sync: SyncStatus?, syncing: Boolean, onSync: () -> Unit) {
    val icon = if (pending == 0) Icons.Outlined.CloudDone else Icons.Outlined.Schedule
    WavePanel {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (syncing) {
                CircularProgressIndicator(Modifier.size(28.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 3.dp)
            } else {
                Icon(icon, null, Modifier.size(28.dp), tint = Color(0xFFB4F7E3))
            }
            Text(
                when {
                    syncing -> stringResource(R.string.status_sending)
                    pending == 0 -> stringResource(R.string.status_all_sent)
                    else -> pluralStringResource(R.plurals.status_waiting, pending, pending)
                },
                style = MaterialTheme.typography.titleLarge, color = Color.White,
            )
        }
        val outcome = when (sync?.kind) {
            null -> null
            SyncKind.UPLOADED -> if (sync.refused > 0) {
                pluralStringResource(R.plurals.status_refused, sync.refused, sync.refused)
            } else stringResource(R.string.status_uploaded)
            SyncKind.RETRY_LATER -> stringResource(R.string.status_retry)
            SyncKind.NOT_CONFIGURED -> stringResource(R.string.status_not_configured)
        }
        Text(
            if (sync == null || outcome == null) stringResource(R.string.status_never)
            else stringResource(R.string.status_last_attempt, whenText(sync.atEpochMs), outcome),
            style = MaterialTheme.typography.bodyMedium, color = Color(0xFFF0EEFF),
        )
        Button(
            onClick = onSync, enabled = !syncing, modifier = Modifier.padding(top = 6.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF38238E)),
        ) {
            Icon(Icons.Outlined.Sync, null, Modifier.size(20.dp))
            Text(stringResource(R.string.today_sync_now), Modifier.padding(start = 8.dp))
        }
    }
}

@Composable
private fun whenText(epochMs: Long): String {
    val time = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault())
    val hhmm = "%02d:%02d".format(Locale.ROOT, time.hour, time.minute)
    return when (time.toLocalDate()) {
        LocalDate.now() -> stringResource(R.string.when_today_at, hhmm)
        LocalDate.now().minusDays(1) -> stringResource(R.string.when_yesterday_at, hhmm)
        else -> DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(epochMs))
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.daySection(title: Int, rows: List<QueuedMetric>?, locale: Locale) {
    item {
        Text(stringResource(title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 12.dp))
    }
    if (rows == null) return // still loading
    val areas = FriendlyMetrics.day(rows, locale)
    if (areas.isEmpty()) {
        item {
            Row(
                Modifier.fillMaxWidth().background(Color.White, MaterialTheme.shapes.medium).padding(18.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Inbox, null, tint = Iris)
                Text(stringResource(R.string.today_empty), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    areas.forEach { (area, friendlyRows) ->
        item(key = "$title-${area.name}") { AreaCard(area, friendlyRows) }
    }
}

@Composable
private fun AreaCard(area: Area, rows: List<FriendlyRow>) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(areaIcon(area), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier
                    .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape)
                    .padding(9.dp).size(24.dp))
                Text(stringResource(area.title), style = MaterialTheme.typography.titleMedium)
            }
            HorizontalDivider()
            rows.forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(row.label), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Text(friendlyText(row.value), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

private fun areaIcon(area: Area): ImageVector = when (area) {
    Area.TYPING -> Icons.Outlined.Keyboard
    Area.WALKING -> Icons.AutoMirrored.Outlined.DirectionsWalk
    Area.OUTINGS -> Icons.Outlined.Place
    Area.SLEEP -> Icons.Outlined.Bedtime
    Area.ACTIVITY -> Icons.AutoMirrored.Outlined.DirectionsRun
    Area.PHONE -> Icons.Outlined.Smartphone
}

@Composable
fun friendlyText(value: Friendly): String = when (value) {
    is Friendly.Number -> value.text
    is Friendly.WithUnit -> stringResource(value.unit, value.number)
    is Friendly.HoursMinutes -> stringResource(R.string.unit_hours_minutes, value.hours, value.minutes)
    is Friendly.ClockTime -> value.text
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
