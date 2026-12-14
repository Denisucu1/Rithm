package app.ritm.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ritm.app.R
import app.ritm.sensors.data.SensorDatabase
import app.ritm.sensors.gait.GaitRecorder
import app.ritm.sensors.gait.GaitRecording
import app.ritm.sensors.gait.GaitStore
import app.ritm.sensors.gait.LiveGait
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun WalkScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val recorder = remember { GaitRecorder(context.applicationContext) }
    var recording by remember { mutableStateOf(false) }
    var live by remember { mutableStateOf(LiveGait(0, null, null, false)) }
    var message by remember { mutableStateOf<String?>(null) }
    val cadenceHistory = remember { mutableStateListOf<Float>() }

    fun stopAndSave() {
        val session = recorder.stop()
        recording = false
        saveInBackground(context.applicationContext, session)
    }

    LaunchedEffect(recording) {
        while (recording) {
            live = recorder.live()
            live.cadenceSpm?.let {
                cadenceHistory += it.toFloat()
                if (cadenceHistory.size > HISTORY) cadenceHistory.removeAt(0)
            }
            delay(REFRESH_MS)
        }
    }

    DisposableEffect(Unit) {
        onDispose { if (recorder.isRecording) stopAndSave() }
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f, fill = false)) {
                ScreenHeading(stringResource(R.string.walk_title))
            }
            if (recording) FootprintTrail(Modifier.weight(1f).height(56.dp))
        }
        Text(
            stringResource(R.string.walk_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(
            Modifier.fillMaxWidth().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Gait live", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Text(
                when {
                    !recording -> "Press Start, put the phone in a pocket and walk."
                    live.walking -> "Walking"
                    else -> "Waiting for steps..."
                },
                style = MaterialTheme.typography.bodyLarge,
            )

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Figure(Modifier.weight(1f), "Cadence", live.cadenceSpm?.let { "%.0f".format(Locale.US, it) }, "steps/min")
                Figure(
                    Modifier.weight(1f),
                    "Step-interval variability",
                    live.stepIntervalCv?.let { "%.1f".format(Locale.US, it * 100) },
                    "% (CV)",
                )
            }
            Text("Steps this session: ${live.totalSteps}", style = MaterialTheme.typography.bodyLarge)

            CadenceSparkline(cadenceHistory, Modifier.fillMaxWidth().height(96.dp))

            if (recording) {
                OutlinedButton(onClick = { stopAndSave() }) { Text("Stop") }
            } else {
                Button(onClick = {
                    cadenceHistory.clear()
                    live = LiveGait(0, null, null, false)
                    message = if (recorder.start()) null else "No accelerometer or step sensor available."
                    recording = recorder.isRecording
                }) { Text("Start") }
            }
            message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Text(
                "Only step timing is measured. Ritm flags changes against your own usual range " +
                    "and recommends a consultation; it does not assess a single walk.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/** Decorative header only. The session counter and chart use sensor data. */
@Composable
private fun FootprintTrail(modifier: Modifier) {
    val count = 6
    val phase = rememberInfiniteTransition(label = "Footsteps").animateFloat(
        initialValue = 0f,
        targetValue = count.toFloat(),
        animationSpec = infiniteRepeatable(tween(count * 460, easing = LinearEasing)),
        label = "Stride",
    )
    // A split sole pointing right, mirrored across the trail for the opposite foot.
    val print = remember {
        Path().apply {
            moveTo(-3f, -6f)
            cubicTo(4f, -10f, 16f, -8f, 16f, 0f)
            cubicTo(16f, 7f, 7f, 10f, 1f, 6f)
            lineTo(-3f, 3f)
            close()
            moveTo(-6f, -5f)
            cubicTo(-19f, -10f, -19f, 9f, -6f, 5f)
            close()
        }
    }
    val ink = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        val stride = size.width / count
        val unit = minOf(stride / 32f, size.height / 56f, 1.dp.toPx())
        repeat(count) { index ->
            val age = (phase.value + count - index) % count
            val land = (age / 0.32f).coerceIn(0f, 1f)
            val alpha = land * ((3.8f - age) / 3f).coerceIn(0f, 1f)
            if (alpha <= 0f) return@repeat
            val side = if (index % 2 == 0) -1f else 1f
            val footprintScale = unit * (0.78f + 0.22f * land)
            withTransform({
                translate(stride * (index + 0.5f), center.y + side * 12f * unit)
                rotate(side * 10f, pivot = androidx.compose.ui.geometry.Offset.Zero)
                scale(footprintScale, side * footprintScale, pivot = androidx.compose.ui.geometry.Offset.Zero)
            }) {
                drawPath(print, ink, alpha = alpha)
            }
        }
    }
}

@Composable
private fun Figure(modifier: Modifier, label: String, value: String?, unit: String) {
    Card(modifier) {
        Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text(value ?: "--", fontSize = 44.sp, fontWeight = FontWeight.Bold)
            Text(unit, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun CadenceSparkline(values: List<Float>, modifier: Modifier) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        if (values.size < 2) return@Canvas
        val lo = (values.min() - 5f).coerceAtLeast(0f)
        val hi = values.max() + 5f
        val path = Path()
        values.forEachIndexed { i, v ->
            val p = Offset(size.width * i / (HISTORY - 1), size.height * (1 - (v - lo) / (hi - lo)))
            if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
        }
        drawPath(path, color, style = Stroke(width = 3.dp.toPx()))
    }
}

/** Outlives the screen, so a session stopped by leaving the screen is still saved. */
private val saveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

private fun saveInBackground(context: android.content.Context, session: GaitRecording) {
    saveScope.launch {
        GaitStore(SensorDatabase.get(context.applicationContext).gaitDao()).save(session)
    }
}

private const val REFRESH_MS = 500L
private const val HISTORY = 60
