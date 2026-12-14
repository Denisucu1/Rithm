package app.ritm.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp

internal val Iris = Color(0xFF5741CF)
private val Mist = Color(0xFFF5F6FB)
private val RitmColors = lightColorScheme(
    primary = Iris,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEAE6FF),
    onPrimaryContainer = Color(0xFF30227F),
    secondary = Color(0xFF08776E),
    secondaryContainer = Color(0xFFEAE6FF),
    onSecondaryContainer = Iris,
    outline = Color(0xFF78768C),
    outlineVariant = Color(0xFFE4E4F0),
    tertiary = Color(0xFFAC365D),
    background = Mist,
    surface = Mist,
    surfaceVariant = Color(0xFFEBEDF6),
    surfaceContainer = Color.White,
    surfaceContainerHighest = Color.White,
    onSurface = Color(0xFF19192E),
    onSurfaceVariant = Color(0xFF58596F),
)

/** Slightly larger than Material defaults, for older eyes; it still follows the phone's font size. */
private val base = Typography()
private val RitmTypography = Typography(
    headlineMedium = base.headlineMedium.copy(letterSpacing = (-1).sp, fontWeight = FontWeight.ExtraBold, fontSize = 32.sp, lineHeight = 38.sp),
    headlineSmall = base.headlineSmall.copy(fontSize = 26.sp, lineHeight = 32.sp),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp, fontSize = 23.sp, lineHeight = 30.sp),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 26.sp),
    titleSmall = base.titleSmall.copy(fontSize = 17.sp, lineHeight = 24.sp),
    bodyLarge = base.bodyLarge.copy(fontSize = 18.sp, lineHeight = 26.sp),
    bodyMedium = base.bodyMedium.copy(fontSize = 16.sp, lineHeight = 23.sp),
    bodySmall = base.bodySmall.copy(fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = base.labelLarge.copy(fontSize = 16.sp),
    labelMedium = base.labelMedium.copy(fontSize = 14.sp),
)

@Composable
fun RitmTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = RitmColors,
        typography = RitmTypography,
        shapes = Shapes(extraSmall = RoundedCornerShape(14.dp), medium = RoundedCornerShape(24.dp)),
        content = content,
    )
}

/** Keep paired controls equally tall, stacking them when text needs more room. */
@Composable
internal fun AdaptivePair(
    minimumWidth: Dp,
    first: @Composable (Modifier) -> Unit,
    second: @Composable (Modifier) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val spacing = Arrangement.spacedBy(8.dp)
        if (maxWidth < minimumWidth * LocalDensity.current.fontScale.coerceAtLeast(1f)) {
            Column(verticalArrangement = spacing) {
                first(Modifier.fillMaxWidth())
                second(Modifier.fillMaxWidth())
            }
        } else {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = spacing) {
                val half = Modifier.weight(1f).fillMaxHeight()
                first(half)
                second(half)
            }
        }
    }
}

@Composable
internal fun RhythmMark() {
    Canvas(Modifier.size(38.dp).background(Iris, RoundedCornerShape(13.dp))) {
        listOf(6, 15, 23, 12, 7).forEachIndexed { index, height ->
            val x = center.x + (index - 2) * 5.dp.toPx()
            val dy = height.dp.toPx() / 2
            drawLine(Color.White, Offset(x, center.y - dy), Offset(x, center.y + dy), 3.dp.toPx(), StrokeCap.Round)
        }
    }
}

@Composable
internal fun ScreenHeading(title: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        RhythmMark()
        Text(title, style = MaterialTheme.typography.headlineMedium)
    }
}

/** Decorative waves are independent of the user's measurements. */
@Composable
internal fun WavePanel(content: @Composable ColumnScope.() -> Unit) {
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF252056), Color(0xFF4931B0), Color(0xFF8855E4)))),
    ) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            repeat(21) { i ->
                val t = i / 20f
                val wave = Path().apply {
                    moveTo(w * 0.26f, h * 1.15f)
                    cubicTo(w * 0.65f, h * (1.25f - t), w * 0.78f, h * (0.32f + t), w * 1.05f, h * (0.1f + t * 0.48f))
                }
                drawPath(wave, Color(0xFFCFC3FF).copy(alpha = 0.14f + t * 0.21f), style = Stroke(1.dp.toPx()))
            }
        }
        Column(Modifier.fillMaxWidth().padding(22.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}
