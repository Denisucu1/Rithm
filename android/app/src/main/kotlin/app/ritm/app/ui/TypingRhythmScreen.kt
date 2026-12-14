package app.ritm.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ritm.app.R
import app.ritm.app.appGraph
import app.ritm.keyboard.RitmKeyboard
import app.ritm.keyboard.timing.KeystrokeAggregator
import app.ritm.keyboard.timing.KeystrokeEvent
import app.ritm.keyboard.timing.TypingAggregate
import app.ritm.keyboard.timing.TypingRecorder
import kotlinx.coroutines.delay
import java.util.Locale

private val HoldColor = Iris
private val FlightColor = Color(0xFF007369)
private val BackspaceColor = Color(0xFFAE3061)

/**
 * Live "Typing rhythm" demo: rolling hold time, flight time and backspace rate over the last
 * 60 seconds of typing with the Ritm keyboard. Shows timings only; what is typed in the practice
 * field below is never read by Ritm.
 */
@Composable
fun TypingRhythmScreen(modifier: Modifier = Modifier) {
    val settings by LocalContext.current.appGraph.settings.settings.collectAsStateWithLifecycle()
    var aggregate by remember { mutableStateOf<TypingAggregate?>(null) }
    var events by remember { mutableStateOf<List<KeystrokeEvent>>(emptyList()) }
    var now by remember { mutableLongStateOf(0L) }
    var practice by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        while (true) {
            events = RitmKeyboard.liveEvents()
            aggregate = RitmKeyboard.liveAggregate()
            now = RitmKeyboard.uptimeNowMs()
            delay(250)
        }
    }

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenHeading(stringResource(R.string.typing_title))
        Text(stringResource(R.string.typing_subtitle), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!settings.readyToCollect) {
            Text(stringResource(R.string.typing_not_recording), color = MaterialTheme.colorScheme.error)
        }

        val a = aggregate
        AdaptivePair(320.dp, first = {
            StatTile(stringResource(R.string.typing_hold), a?.holdMedianMs?.let { seconds(it) }, HoldColor, it, stringResource(R.string.typing_hold_help))
        }, second = {
            StatTile(stringResource(R.string.typing_flight), a?.flightMedianMs?.let { seconds(it) }, FlightColor, it, stringResource(R.string.typing_flight_help))
        })
        AdaptivePair(320.dp, first = {
            StatTile(
                stringResource(R.string.typing_backspace),
                a?.let { "%.0f %%".format(Locale.ROOT, it.backspaceRate * 100) },
                BackspaceColor, it, stringResource(R.string.typing_backspace_help),
            )
        }, second = {
            StatTile(stringResource(R.string.typing_keystrokes), a?.keystrokes?.toString() ?: "0", Color(0xFF314DAF), it, stringResource(R.string.typing_keystrokes_help))
        })

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.typing_chart_title), style = MaterialTheme.typography.titleSmall)
                TimingChart(events, now, Modifier.fillMaxWidth().height(180.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Legend(stringResource(R.string.typing_legend_hold), HoldColor)
                    Legend(stringResource(R.string.typing_legend_flight), FlightColor)
                    Legend(stringResource(R.string.typing_legend_backspace), BackspaceColor)
                }
            }
        }

        OutlinedTextField(
            value = practice,
            onValueChange = { practice = it },
            label = { Text(stringResource(R.string.typing_practice_label)) },
            modifier = Modifier.fillMaxWidth().height(140.dp),
        )
        Text(stringResource(R.string.typing_privacy_note), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun StatTile(label: String, value: String?, color: Color, modifier: Modifier = Modifier, help: String? = null) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.075f))) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(value ?: "–", style = MaterialTheme.typography.headlineMedium, color = color, fontWeight = FontWeight.SemiBold)
            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            help?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
private fun Legend(label: String, color: Color) {
    Text("● $label", color = color, style = MaterialTheme.typography.bodySmall)
}

/**
 * Hold time (one dot per key press) and flight time (one dot per gap) against time, over the last
 * 60 seconds. Backspaces are marked as ticks on the baseline.
 */
@Composable
private fun TimingChart(events: List<KeystrokeEvent>, nowMs: Long, modifier: Modifier = Modifier) {
    val maxMs = 600f
    Canvas(modifier) {
        val start = nowMs - TypingRecorder.LIVE_WINDOW_MS
        fun x(t: Long) = ((t - start).toFloat() / TypingRecorder.LIVE_WINDOW_MS) * size.width
        fun y(v: Long) = size.height - (v.coerceIn(0, maxMs.toLong()) / maxMs) * size.height

        listOf(200L, 400L).forEach { g ->
            drawLine(Color.LightGray, Offset(0f, y(g)), Offset(size.width, y(g)), strokeWidth = 1f)
        }
        val ordered = events.sortedBy { it.downTs }
        ordered.forEach { e ->
            drawCircle(HoldColor, radius = 2.5.dp.toPx(), center = Offset(x(e.downTs), y(e.upTs - e.downTs)))
            if (e.isBackspace) {
                drawLine(BackspaceColor, Offset(x(e.downTs), size.height), Offset(x(e.downTs), size.height - 9.dp.toPx()), strokeWidth = 2.dp.toPx())
            }
        }
        ordered.zipWithNext().forEach { (prev, next) ->
            val flight = next.downTs - prev.upTs
            if (flight <= KeystrokeAggregator.DEFAULT_MAX_FLIGHT_MS) {
                drawCircle(FlightColor, radius = 2.5.dp.toPx(), center = Offset(x(next.downTs), y(flight.coerceAtLeast(0))))
            }
        }
    }
}

/** Milliseconds shown as seconds in the phone's language, e.g. "0,18 s". */
@Composable
private fun seconds(ms: Double): String =
    friendlyText(FriendlyMetrics.format("hold_time_median_ms", ms, LocalConfiguration.current.locales[0]))
