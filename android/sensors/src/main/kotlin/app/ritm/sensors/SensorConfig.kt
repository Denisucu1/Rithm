package app.ritm.sensors

import java.time.ZoneId

/**
 * Identity used to label the metrics this module produces.
 *
 * [userId] and [phoneDeviceId] are pseudonymous ids that match
 * `^[A-Za-z0-9][A-Za-z0-9_.:-]{0,63}$` (docs/schema/metric.json). They are provided by
 * android/app; this module never derives them from personal data.
 */
data class SensorConfig(
    val userId: String,
    val phoneDeviceId: String,
    val zone: ZoneId = ZoneId.systemDefault(),
    /**
     * Demo only: read just the virtual watch from simulator/ and ignore a real watch. Off by
     * default, which follows the contract (a real watch wins).
     */
    val virtualWatchOnly: Boolean = false,
) {
    init {
        require(ID_PATTERN.matches(userId)) { "userId is not a valid pseudonymous id" }
        require(ID_PATTERN.matches(phoneDeviceId)) { "phoneDeviceId is not a valid pseudonymous id" }
    }

    /** Device id of a real watch when Health Connect exposes no stable id (contract section 7). */
    val watchDeviceId: String get() = "$phoneDeviceId-watch".take(MAX_ID_LENGTH)

    /** Device id of the simulated watch written by simulator/. */
    val virtualWatchDeviceId: String get() = "$phoneDeviceId-vwatch".take(MAX_ID_LENGTH)

    companion object {
        val ID_PATTERN = Regex("^[A-Za-z0-9][A-Za-z0-9_.:-]{0,63}$")
        private const val MAX_ID_LENGTH = 64
    }
}
