// CONTRACT FILE: mirrors docs/contract.md section 6.
// Changes only on main, by Person 4. Do not edit on a feature branch.
package app.ritm.core.contract

import java.time.LocalDate

/**
 * Daily passive-sensing metrics, implemented in android/sensors and consumed by android/app.
 *
 * Implementations must:
 * - return only [Window.DAY] metrics of sources GAIT, GPS, SLEEP, ACTIVITY and SCREEN
 *   for the device-local [date] (never KEYBOARD);
 * - omit any metric that cannot be computed (no permission, no data, watch not worn)
 *   instead of returning 0 or throwing;
 * - prefer watch data from Health Connect over phone estimates for SLEEP and ACTIVITY,
 *   emitting only the watch row with [DeviceType.WATCH];
 * - be idempotent for a given date and main-safe;
 * - never return, store off-device or log raw coordinates or the home location.
 */
interface SensorRepository {
    suspend fun getDailyMetrics(date: LocalDate): List<Metric>
}
