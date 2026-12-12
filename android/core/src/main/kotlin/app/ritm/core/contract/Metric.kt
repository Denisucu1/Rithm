// CONTRACT FILE: mirrors docs/schema/metric.json and docs/contract.md (sections 2-3).
// Changes only on main, by Person 4. Do not edit on a feature branch.
package app.ritm.core.contract

import java.time.Instant
import java.time.LocalDate

/** Kind of device that produced a metric. [wire] is the JSON value. */
enum class DeviceType(val wire: String) {
    PHONE("phone"),
    DESKTOP("desktop"),
    WATCH("watch"),
    /** Simulated watch: synthetic data only (e.g. ml.simulate). */
    WATCH_VIRTUAL("watch_virtual"),
}

/** Signal family. [wire] is the JSON value. */
enum class Source(val wire: String) {
    KEYBOARD("keyboard"),
    GAIT("gait"),
    GPS("gps"),
    SLEEP("sleep"),
    ACTIVITY("activity"),
    SCREEN("screen"),
}

/** Aggregation window. [wire] is the JSON value. */
enum class Window(val wire: String) {
    HOUR("hour"),
    DAY("day"),
}

/** How a change relates to cognition, relative to the personal baseline. */
enum class Direction {
    /** An increase is better; a decrease is a concerning change. */
    HIGHER_BETTER,
    /** An increase is a concerning change. */
    HIGHER_WORSE,
    /** A change in either direction is a concerning change. */
    DEVIATION,
}

/** The metric catalogue (docs/contract.md section 3). [wire] is the JSON value of `metric`. */
enum class MetricName(
    val wire: String,
    val source: Source,
    val unit: String,
    val direction: Direction,
    val allowedWindows: Set<Window>,
) {
    HOLD_TIME_MEDIAN_MS("hold_time_median_ms", Source.KEYBOARD, "ms", Direction.HIGHER_WORSE, setOf(Window.HOUR, Window.DAY)),
    FLIGHT_TIME_MEDIAN_MS("flight_time_median_ms", Source.KEYBOARD, "ms", Direction.HIGHER_WORSE, setOf(Window.HOUR, Window.DAY)),
    FLIGHT_TIME_IQR_MS("flight_time_iqr_ms", Source.KEYBOARD, "ms", Direction.HIGHER_WORSE, setOf(Window.HOUR, Window.DAY)),
    BACKSPACE_RATE("backspace_rate", Source.KEYBOARD, "ratio", Direction.HIGHER_WORSE, setOf(Window.HOUR, Window.DAY)),
    KEYSTROKES_COUNT("keystrokes_count", Source.KEYBOARD, "count", Direction.HIGHER_BETTER, setOf(Window.HOUR, Window.DAY)),
    CADENCE_SPM("cadence_spm", Source.GAIT, "steps_per_min", Direction.HIGHER_BETTER, setOf(Window.DAY)),
    STEP_INTERVAL_CV("step_interval_cv", Source.GAIT, "ratio", Direction.HIGHER_WORSE, setOf(Window.DAY)),
    WALKING_MINUTES("walking_minutes", Source.GAIT, "min", Direction.HIGHER_BETTER, setOf(Window.DAY)),
    MAX_DISTANCE_HOME_KM("max_distance_home_km", Source.GPS, "km", Direction.HIGHER_BETTER, setOf(Window.DAY)),
    UNIQUE_PLACES("unique_places", Source.GPS, "count", Direction.HIGHER_BETTER, setOf(Window.DAY)),
    TIME_AT_HOME_RATIO("time_at_home_ratio", Source.GPS, "ratio", Direction.HIGHER_WORSE, setOf(Window.DAY)),
    RADIUS_OF_GYRATION_KM("radius_of_gyration_km", Source.GPS, "km", Direction.HIGHER_BETTER, setOf(Window.DAY)),
    SLEEP_DURATION_MIN("sleep_duration_min", Source.SLEEP, "min", Direction.DEVIATION, setOf(Window.DAY)),
    SLEEP_ONSET_MINUTES_FROM_MIDNIGHT("sleep_onset_minutes_from_midnight", Source.SLEEP, "min", Direction.DEVIATION, setOf(Window.DAY)),
    WAKE_MINUTES_FROM_MIDNIGHT("wake_minutes_from_midnight", Source.SLEEP, "min", Direction.DEVIATION, setOf(Window.DAY)),
    SLEEP_REGULARITY("sleep_regularity", Source.SLEEP, "index", Direction.HIGHER_BETTER, setOf(Window.DAY)),
    STEPS("steps", Source.ACTIVITY, "count", Direction.HIGHER_BETTER, setOf(Window.DAY)),
    ACTIVE_MINUTES("active_minutes", Source.ACTIVITY, "min", Direction.HIGHER_BETTER, setOf(Window.DAY)),
    M10_ACTIVITY("m10_activity", Source.ACTIVITY, "steps_per_hour", Direction.HIGHER_BETTER, setOf(Window.DAY)),
    RELATIVE_AMPLITUDE("relative_amplitude", Source.ACTIVITY, "ratio", Direction.HIGHER_BETTER, setOf(Window.DAY)),
    NIGHT_SCREEN_MINUTES("night_screen_minutes", Source.SCREEN, "min", Direction.HIGHER_WORSE, setOf(Window.DAY)),
    DAILY_SESSIONS("daily_sessions", Source.SCREEN, "count", Direction.HIGHER_BETTER, setOf(Window.DAY));
}

/**
 * One aggregated metric. Mirrors docs/schema/metric.json field by field
 * (camelCase here, snake_case in JSON: userId -> user_id, createdAt -> created_at, ...).
 *
 * JSON serialisation: enums use their `wire` value, [date] is YYYY-MM-DD,
 * [createdAt] is an ISO 8601 UTC instant.
 *
 * Privacy: a Metric is always an hourly or daily aggregate. It never carries key values,
 * text or raw coordinates.
 */
data class Metric(
    val userId: String,
    val deviceId: String,
    val deviceType: DeviceType,
    val source: Source,
    val metric: MetricName,
    val value: Double,
    val unit: String,
    val window: Window,
    /** Device-local calendar date. */
    val date: LocalDate,
    /** Device-local hour 0-23 the window starts at; non-null only when [window] is HOUR. */
    val hour: Int? = null,
    val createdAt: Instant,
) {
    init {
        require(source == metric.source) { "source $source does not match ${metric.wire}" }
        require(unit == metric.unit) { "unit must be '${metric.unit}' for ${metric.wire}" }
        require(window in metric.allowedWindows) { "window $window not allowed for ${metric.wire}" }
        require((window == Window.HOUR) == (hour != null)) { "hour is required for HOUR and forbidden for DAY" }
        require(hour == null || hour in 0..23) { "hour must be 0-23" }
        require(value.isFinite()) { "value must be finite" }
    }
}
