package app.ritm.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp

/** Calm palette: deep teal, sage, warm cream; no alarming reds in normal use. */
val RitmTeal = Color(0xFF2F5D62)
val RitmSage = Color(0xFF5E8B7E)
val RitmAmber = Color(0xFFC9893A)
val RitmCream = Color(0xFFF7F5F0)

private val RitmColors = lightColorScheme(
    primary = RitmTeal,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD7E7E3),
    onPrimaryContainer = Color(0xFF173337),
    secondary = RitmSage,
    secondaryContainer = Color(0xFFE3EEE9),
    tertiary = RitmAmber,
    background = RitmCream,
    surface = RitmCream,
    surfaceVariant = Color(0xFFECE9E2),
    surfaceContainer = Color(0xFFEFECE6),
    surfaceContainerHighest = Color(0xFFE8E4DC),
    onSurface = Color(0xFF1F2A2C),
    onSurfaceVariant = Color(0xFF4A5759),
)

/** Slightly larger than Material defaults, for older eyes; it still follows the phone's font size. */
private val base = Typography()
private val RitmTypography = Typography(
    headlineMedium = base.headlineMedium.copy(fontSize = 30.sp, lineHeight = 38.sp),
    headlineSmall = base.headlineSmall.copy(fontSize = 26.sp, lineHeight = 32.sp),
    titleLarge = base.titleLarge.copy(fontSize = 24.sp, lineHeight = 30.sp),
    titleMedium = base.titleMedium.copy(fontSize = 19.sp, lineHeight = 26.sp),
    titleSmall = base.titleSmall.copy(fontSize = 17.sp, lineHeight = 24.sp),
    bodyLarge = base.bodyLarge.copy(fontSize = 18.sp, lineHeight = 26.sp),
    bodyMedium = base.bodyMedium.copy(fontSize = 16.sp, lineHeight = 23.sp),
    bodySmall = base.bodySmall.copy(fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = base.labelLarge.copy(fontSize = 16.sp),
    labelMedium = base.labelMedium.copy(fontSize = 14.sp),
)

@Composable
fun RitmTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = RitmColors, typography = RitmTypography, content = content)
}

