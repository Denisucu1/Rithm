package app.ritm.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.ritm.app.R
import app.ritm.app.appGraph
import app.ritm.keyboard.RitmKeyboard
import app.ritm.keyboard.system.SystemTyping
import app.ritm.keyboard.system.SystemTypingAggregate
import app.ritm.keyboard.timing.KeystrokeAggregator
import app.ritm.keyboard.timing.KeystrokeEvent
import app.ritm.keyboard.timing.TypingAggregate
import app.ritm.keyboard.timing.TypingRecorder
import kotlinx.coroutines.delay
import java.util.Locale

private val HoldColor = Color(0xFF2F5D62)
private val FlightColor = Color(0xFFD08C3A)
private val BackspaceColor = Color(0xFFB3412F)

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
    var usual by remember { mutableStateOf<SystemTypingAggregate?>(null) }

    LaunchedEffect(Unit) {
        while (true) {
            events = RitmKeyboard.liveEvents()
            aggregate = RitmKeyboard.liveAggregate()
            now = RitmKeyboard.uptimeNowMs()
            usual = SystemTyping.liveAggregate()
            delay(250)
        }
    }

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.typing_title), style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(R.string.typing_subtitle), style = MaterialTheme.typography.bodyMedium)
        if (!settings.readyToCollect) {
            Text(stringResource(R.string.typing_not_recording), color = MaterialTheme.colorScheme.error)
        }

        val a = aggregate
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            StatTile(stringResource(R.string.typing_hold), a?.holdMedianMs?.let { ms(it) }, HoldColor, Modifier.weight(1f))
            StatTile(stringResource(R.string.typing_flight), a?.flightMedianMs?.let { ms(it) }, FlightColor, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            StatTile(
                stringResource(R.string.typing_backspace),
                a?.let { "%.0f %%".format(Locale.ROOT, it.backspaceRate * 100) },
                BackspaceColor, Modifier.weight(1f),
            )
            StatTile(stringResource(R.string.typing_keystrokes), a?.keystrokes?.toString() ?: "0", Color.DarkGray, Modifier.weight(1f))
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.typing_chart_title), style = MaterialTheme.typography.titleSmall)
                TimingChart(events, now, Modifier.fillMaxWidth().height(180.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Legend(stringResource(R.string.typing_legend_hold), HoldColor)
                    Legend(stringResource(R.string.typing_legend_flight), FlightColor)
                    Legend(stringResource(R.string.typing_legend_backspace), BackspaceColor)
                }
            }
        }

        if (usual != null || isUsualKeyboardServiceEnabled(LocalContext.current)) UsualKeyboardCard(usual)

        OutlinedTextField(
            value = practice,
            onValueChange = { practice = it },
            label = { Text(stringResource(R.string.typing_practice_label)) },
            modifier = Modifier.fillMaxWidth().height(140.dp),
        )
        Text(stringResource(R.string.typing_privacy_note), style = MaterialTheme.typography.bodySmall)
    }
}

/** PROTOTYPE: rhythm measured with the phone's own keyboard; shown here only, never uploaded. */
@Composable
private fun UsualKeyboardCard(a: SystemTypingAggregate?) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.usual_card_title), style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                StatTile(stringResource(R.string.usual_card_interval), a?.intervalMedianMs?.let { ms(it) }, FlightColor, Modifier.weight(1f))
                StatTile(
                    stringResource(R.string.typing_backspace),
                    a?.let { "%.0f %%".format(Locale.ROOT, it.deletionRate * 100) }, BackspaceColor, Modifier.weight(1f),
                )
                StatTile(stringResource(R.string.typing_keystrokes), a?.keystrokes?.toString() ?: "0", Color.DarkGray, Modifier.weight(1f))
            }
            Text(stringResource(R.string.usual_card_note), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun StatTile(label: String, value: String?, color: Color, modifier: Modifier = Modifier) {
    Card(modifier) {
        Column(Modifier.padding(12.dp)) {
            Text(value ?: "–", style = MaterialTheme.typography.headlineSmall, color = color, fontWeight = FontWeight.SemiBold)
            Text(label, style = MaterialTheme.typography.bodySmall)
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
            drawCircle(HoldColor, radius = 5f, center = Offset(x(e.downTs), y(e.upTs - e.downTs)))
            if (e.isBackspace) {
                drawLine(BackspaceColor, Offset(x(e.downTs), size.height), Offset(x(e.downTs), size.height - 18f), strokeWidth = 4f)
            }
        }
        ordered.zipWithNext().forEach { (prev, next) ->
            val flight = next.downTs - prev.upTs
            if (flight <= KeystrokeAggregator.DEFAULT_MAX_FLIGHT_MS) {
                drawCircle(FlightColor, radius = 5f, center = Offset(x(next.downTs), y(flight.coerceAtLeast(0))))
            }
        }
    }
}

private fun ms(v: Double) = "%.0f ms".format(Locale.ROOT, v)
