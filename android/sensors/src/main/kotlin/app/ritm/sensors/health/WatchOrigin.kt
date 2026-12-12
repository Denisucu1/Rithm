package app.ritm.sensors.health

import app.ritm.core.contract.DeviceType

/**
 * Maps a Health Connect data origin to the device type Ritm records (contract section 7).
 * Records from simulator/ are WATCH_VIRTUAL; records from a phone are not watch data (null);
 * anything else (watch, ring, band or an app that does not say) counts as WATCH.
 */
object WatchOrigin {
    /** Package of the virtual watch app in simulator/. */
    const val SIMULATOR_PACKAGE = "app.ritm.simulator"

    fun classify(packageName: String, recordedOnPhone: Boolean): DeviceType? = when {
        packageName == SIMULATOR_PACKAGE -> DeviceType.WATCH_VIRTUAL
        recordedOnPhone -> null
        else -> DeviceType.WATCH
    }
}
