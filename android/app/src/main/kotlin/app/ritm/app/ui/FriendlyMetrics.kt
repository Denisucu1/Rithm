package app.ritm.app.ui

import app.ritm.app.R
import app.ritm.app.data.QueuedMetric
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Everyday groups the metrics are shown in, in display order. */
enum class Area(val source: String, val title: Int) {
    TYPING("keyboard", R.string.area_title_typing),
    WALKING("gait", R.string.area_title_walking),
    OUTINGS("gps", R.string.area_title_outings),
    SLEEP("sleep", R.string.area_title_sleep),
    ACTIVITY("activity", R.string.area_title_activity),
    PHONE("screen", R.string.area_title_phone),
}

/** How a value is shown to people who are not programmers. */
sealed interface Friendly {
    data class Number(val text: String) : Friendly
    data class WithUnit(val number: String, val unit: Int) : Friendly
    data class HoursMinutes(val hours: Int, val minutes: Int) : Friendly
    data class ClockTime(val text: String) : Friendly
}

data class FriendlyRow(val metric: String, val label: Int, val value: Friendly)

/**
 * Translates catalogue metrics (docs/contract.md section 3) into labels and values a family member
 * understands: seconds instead of milliseconds, percentages instead of ratios, clock times for
 * sleep, grouped thousands in the phone's own language.
 */
object FriendlyMetrics {

    /** Display order and label of every catalogue metric. */
    private val LABELS: LinkedHashMap<String, Int> = linkedMapOf(
        "keystrokes_count" to R.string.metric_keystrokes_count,
        "hold_time_median_ms" to R.string.metric_hold_time,
        "flight_time_median_ms" to R.string.metric_flight_time,
        "flight_time_iqr_ms" to R.string.metric_flight_iqr,
        "backspace_rate" to R.string.metric_backspace_rate,
        "walking_minutes" to R.string.metric_walking_minutes,
        "cadence_spm" to R.string.metric_cadence,
        "step_interval_cv" to R.string.metric_step_cv,
        "time_at_home_ratio" to R.string.metric_time_at_home,
        "max_distance_home_km" to R.string.metric_max_distance,
        "unique_places" to R.string.metric_unique_places,
        "radius_of_gyration_km" to R.string.metric_radius,
        "sleep_duration_min" to R.string.metric_sleep_duration,
        "sleep_onset_minutes_from_midnight" to R.string.metric_sleep_onset,
        "wake_minutes_from_midnight" to R.string.metric_wake,
        "sleep_regularity" to R.string.metric_sleep_regularity,
        "steps" to R.string.metric_steps,
        "active_minutes" to R.string.metric_active_minutes,
        "m10_activity" to R.string.metric_m10,
        "relative_amplitude" to R.string.metric_relative_amplitude,
        "daily_sessions" to R.string.metric_daily_sessions,
        "night_screen_minutes" to R.string.metric_night_screen,
    )

    fun format(metric: String, value: Double, locale: Locale): Friendly {
        // Everyday rounding (82.5 -> 83, 0.175 -> 0.18): BigDecimal.valueOf keeps the decimal value
        // and HALF_UP avoids the banker's rounding NumberFormat uses by default.
        fun num(v: Double, decimals: Int): String = NumberFormat.getNumberInstance(locale).apply {
            minimumFractionDigits = 0
            maximumFractionDigits = decimals
            isGroupingUsed = true
            roundingMode = RoundingMode.HALF_UP
        }.format(BigDecimal.valueOf(v))
        return when (metric) {
            "hold_time_median_ms", "flight_time_median_ms", "flight_time_iqr_ms" ->
                Friendly.WithUnit(num(value / 1000.0, 2), R.string.unit_seconds)
            "backspace_rate", "time_at_home_ratio", "step_interval_cv", "relative_amplitude" ->
                Friendly.WithUnit(num(value * 100, 0), R.string.unit_percent)
            "max_distance_home_km", "radius_of_gyration_km" -> Friendly.WithUnit(num(value, 1), R.string.unit_km)
            "walking_minutes", "active_minutes", "night_screen_minutes" ->
                Friendly.WithUnit(num(value, 0), R.string.unit_minutes)
            "sleep_duration_min" -> value.roundToInt().let { Friendly.HoursMinutes(it / 60, it % 60) }
            "sleep_onset_minutes_from_midnight", "wake_minutes_from_midnight" -> Friendly.ClockTime(clock(value))
            "cadence_spm" -> Friendly.WithUnit(num(value, 0), R.string.unit_steps_per_minute)
            "m10_activity" -> Friendly.WithUnit(num(value, 0), R.string.unit_steps_per_hour)
            "sleep_regularity" -> Friendly.WithUnit(num(value, 0), R.string.unit_out_of_100)
            else -> Friendly.Number(num(value, if (value == Math.rint(value)) 0 else 1))
        }
    }

    /** Minutes relative to midnight (negative = the evening before) as a 24-hour clock time. */
    fun clock(minutesFromMidnight: Double): String {
        val m = ((minutesFromMidnight.roundToLong() % 1440) + 1440) % 1440
        return "%02d:%02d".format(Locale.ROOT, m / 60, m % 60)
    }

    /**
     * Rows of one day, grouped by area. Hourly keyboard rows are combined into the day the same
     * way the ML does (docs/contract.md 5.1): keystrokes summed, the rest weighted by keystrokes.
     */
    fun day(rows: List<QueuedMetric>, locale: Locale): Map<Area, List<FriendlyRow>> {
        val values = LinkedHashMap<String, Double>()
        val (keyboard, daily) = rows.partition { it.source == "keyboard" }

        val byHour = keyboard.groupBy { it.hour }
        val keysPerHour = byHour.mapValues { (_, r) -> r.firstOrNull { it.metric == "keystrokes_count" }?.value ?: 0.0 }
        val totalKeys = keysPerHour.values.sum()
        if (keyboard.isNotEmpty()) {
            values["keystrokes_count"] = totalKeys
            for (metric in listOf("hold_time_median_ms", "flight_time_median_ms", "flight_time_iqr_ms", "backspace_rate")) {
                val weighted = keyboard.filter { it.metric == metric }
                    .map { it.value to (keysPerHour[it.hour] ?: 0.0) }
                val weight = weighted.sumOf { it.second }
                if (weighted.isNotEmpty()) {
                    values[metric] = if (weight > 0) weighted.sumOf { it.first * it.second } / weight
                    else weighted.map { it.first }.average()
                }
            }
        }
        // Daily rows: one value per metric. The sensors already apply source priority within a
        // reading; across readings (or demo vs real data) the most recent one is shown.
        daily.groupBy { it.metric }.forEach { (metric, list) -> values[metric] = list.maxBy { it.updatedAtMs }.value }

        val sourceOf = rows.associate { it.metric to it.source }
        return Area.entries.associateWith { area ->
            LABELS.filterKeys { m -> m in values && sourceOf[m] == area.source }
                .map { (metric, label) -> FriendlyRow(metric, label, format(metric, values.getValue(metric), locale)) }
        }.filterValues { it.isNotEmpty() }
    }

    /** Small helper for tests and previews: the plain number of a formatted value. */
    fun plain(value: Friendly): String = when (value) {
        is Friendly.Number -> value.text
        is Friendly.WithUnit -> value.number
        is Friendly.HoursMinutes -> "${value.hours}h${value.minutes}"
        is Friendly.ClockTime -> value.text
    }
}
