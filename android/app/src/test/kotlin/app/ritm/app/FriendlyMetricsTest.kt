package app.ritm.app

import app.ritm.app.data.QueuedMetric
import app.ritm.app.data.UploadState
import app.ritm.app.ui.Area
import app.ritm.app.ui.Friendly
import app.ritm.app.ui.FriendlyMetrics
import app.ritm.core.contract.MetricName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class FriendlyMetricsTest {
    private val ro = Locale.forLanguageTag("ro-RO")
    private val en = Locale.US

    private fun row(metric: String, source: String, value: Double, hour: Int? = null, at: Long = 0, device: String = "d") = QueuedMetric(
        identity = "$device|$metric|$hour", json = "{}", date = "2026-12-11", hour = hour, source = source,
        metric = metric, value = value, state = UploadState.PENDING, updatedAtMs = at,
    )

    @Test
    fun `the most recent reading of a daily metric is shown`() {
        val rows = listOf(
            row("steps", "activity", 6840.0, at = 100, device = "phone-demo-watch"),
            row("steps", "activity", 1932.0, at = 200, device = "phone-vwatch"),
        )
        assertEquals("1,932", FriendlyMetrics.plain(FriendlyMetrics.day(rows, en).getValue(Area.ACTIVITY).single().value))
    }

    @Test
    fun `every catalogue metric gets a label in its own area`() {
        val rows = MetricName.entries.map { row(it.wire, it.source.wire, 1.0, if (it.source.wire == "keyboard") 9 else null) }
        val shown = FriendlyMetrics.day(rows, en)
        assertEquals(MetricName.entries.map { it.wire }.toSet(), shown.values.flatten().map { it.metric }.toSet())
        shown.forEach { (area, list) -> list.forEach { assertEquals(area.source, MetricName.entries.first { m -> m.wire == it.metric }.source.wire) } }
    }

    @Test
    fun `values use everyday units in the phone's language`() {
        assertEquals(Friendly.WithUnit("0,18", R.string.unit_seconds), FriendlyMetrics.format("hold_time_median_ms", 177.0, ro))
        assertEquals(Friendly.WithUnit("0.18", R.string.unit_seconds), FriendlyMetrics.format("hold_time_median_ms", 177.0, en))
        assertEquals(Friendly.WithUnit("7", R.string.unit_percent), FriendlyMetrics.format("backspace_rate", 0.0702, ro))
        assertEquals(Friendly.WithUnit("71", R.string.unit_percent), FriendlyMetrics.format("time_at_home_ratio", 0.71, ro))
        assertEquals(Friendly.WithUnit("6,8", R.string.unit_km), FriendlyMetrics.format("max_distance_home_km", 6.8, ro))
        assertEquals(Friendly.Number("6.840"), FriendlyMetrics.format("steps", 6840.0, ro))
        assertEquals(Friendly.Number("6,840"), FriendlyMetrics.format("steps", 6840.0, en))
        assertEquals(Friendly.HoursMinutes(6, 52), FriendlyMetrics.format("sleep_duration_min", 412.0, ro))
        assertEquals(Friendly.ClockTime("23:22"), FriendlyMetrics.format("sleep_onset_minutes_from_midnight", -38.0, ro))
        assertEquals(Friendly.ClockTime("06:14"), FriendlyMetrics.format("wake_minutes_from_midnight", 374.0, ro))
        assertEquals(Friendly.WithUnit("83", R.string.unit_out_of_100), FriendlyMetrics.format("sleep_regularity", 82.5, ro))
        assertEquals(Friendly.WithUnit("108", R.string.unit_steps_per_minute), FriendlyMetrics.format("cadence_spm", 108.4, ro))
    }

    @Test
    fun `hourly typing is summed and weighted into one day`() {
        val rows = listOf(
            row("keystrokes_count", "keyboard", 100.0, 9), row("hold_time_median_ms", "keyboard", 100.0, 9),
            row("backspace_rate", "keyboard", 0.10, 9),
            row("keystrokes_count", "keyboard", 300.0, 10), row("hold_time_median_ms", "keyboard", 200.0, 10),
            row("backspace_rate", "keyboard", 0.02, 10),
            row("steps", "activity", 5210.0),
        )
        val day = FriendlyMetrics.day(rows, en)
        val typing = day.getValue(Area.TYPING).associate { it.metric to FriendlyMetrics.plain(it.value) }
        assertEquals("400", typing["keystrokes_count"])
        assertEquals("0.18", typing["hold_time_median_ms"]) // (100*100 + 200*300) / 400 = 175 ms
        assertEquals("4", typing["backspace_rate"])          // (0.10*100 + 0.02*300) / 400 = 4 %
        assertEquals(listOf(Area.TYPING, Area.ACTIVITY), day.keys.toList())
        assertTrue(day.getValue(Area.TYPING).first().metric == "keystrokes_count")
    }
}
