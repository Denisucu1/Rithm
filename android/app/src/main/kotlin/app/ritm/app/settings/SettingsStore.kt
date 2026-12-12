package app.ritm.app.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/** User-facing configuration. The API key is a hackathon credential (docs/contract.md 4.1). */
data class Settings(
    val consentGiven: Boolean,
    val apiUrl: String,
    val apiKey: String,
    val userId: String,
    val deviceId: String,
    val collectionPaused: Boolean,
    /** Demo mode: daily signals come from the contract's example data instead of the sensors. */
    val demoMode: Boolean = false,
    /** The permission step after consent was shown (granted or skipped). */
    val sensorsSetupDone: Boolean = false,
) {
    /** True when the app may record and upload: consent given and identity configured. */
    val readyToCollect: Boolean
        get() = consentGiven && !collectionPaused && isValidId(userId) && isValidId(deviceId)

    val readyToUpload: Boolean
        get() = readyToCollect && apiUrl.isNotBlank() && apiKey.isNotBlank()

    companion object {
        /** Pseudonymous id pattern from docs/schema/metric.json. */
        private val ID_PATTERN = Regex("^[A-Za-z0-9][A-Za-z0-9_.:-]{0,63}$")
        fun isValidId(id: String): Boolean = ID_PATTERN.matches(id)
        const val DEFAULT_API_URL = "http://10.0.2.2:8000"
    }
}

/** What happened at the last upload attempt; the UI turns it into plain words. */
enum class SyncKind { UPLOADED, RETRY_LATER, NOT_CONFIGURED }

/** Last upload outcome shown on the Today screen. */
data class SyncStatus(val atEpochMs: Long, val kind: SyncKind, val sent: Int = 0, val refused: Int = 0)

/** SharedPreferences-backed settings (app-private storage, excluded from backup). */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("ritm_settings", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    private val _syncStatus = MutableStateFlow(loadSyncStatus())
    val syncStatus: StateFlow<SyncStatus?> = _syncStatus.asStateFlow()

    val current: Settings get() = _settings.value

    private fun load(): Settings {
        val deviceId = prefs.getString(KEY_DEVICE_ID, null) ?: newDeviceId().also {
            prefs.edit().putString(KEY_DEVICE_ID, it).apply()
        }
        return Settings(
            consentGiven = prefs.getBoolean(KEY_CONSENT, false),
            apiUrl = prefs.getString(KEY_API_URL, Settings.DEFAULT_API_URL).orEmpty(),
            apiKey = prefs.getString(KEY_API_KEY, "").orEmpty(),
            userId = prefs.getString(KEY_USER_ID, "").orEmpty(),
            deviceId = deviceId,
            collectionPaused = prefs.getBoolean(KEY_PAUSED, false),
            demoMode = prefs.getBoolean(KEY_DEMO, false),
            sensorsSetupDone = prefs.getBoolean(KEY_SENSORS_SETUP, false),
        )
    }

    fun update(transform: (Settings) -> Settings) {
        val next = transform(_settings.value)
        prefs.edit()
            .putBoolean(KEY_CONSENT, next.consentGiven)
            .putString(KEY_API_URL, next.apiUrl.trim())
            .putString(KEY_API_KEY, next.apiKey.trim())
            .putString(KEY_USER_ID, next.userId.trim())
            .putString(KEY_DEVICE_ID, next.deviceId)
            .putBoolean(KEY_PAUSED, next.collectionPaused)
            .putBoolean(KEY_DEMO, next.demoMode)
            .putBoolean(KEY_SENSORS_SETUP, next.sensorsSetupDone)
            .apply()
        _settings.value = next.copy(
            apiUrl = next.apiUrl.trim(), apiKey = next.apiKey.trim(), userId = next.userId.trim(),
        )
    }

    fun recordSync(kind: SyncKind, sent: Int = 0, refused: Int = 0, atEpochMs: Long = System.currentTimeMillis()) {
        prefs.edit()
            .putLong(KEY_SYNC_AT, atEpochMs)
            .putString(KEY_SYNC_KIND, kind.name)
            .putInt(KEY_SYNC_SENT, sent)
            .putInt(KEY_SYNC_REFUSED, refused)
            .apply()
        _syncStatus.value = SyncStatus(atEpochMs, kind, sent, refused)
    }

    private fun loadSyncStatus(): SyncStatus? {
        val at = prefs.getLong(KEY_SYNC_AT, 0L)
        if (at == 0L) return null
        val kind = SyncKind.entries.firstOrNull { it.name == prefs.getString(KEY_SYNC_KIND, null) } ?: SyncKind.RETRY_LATER
        return SyncStatus(at, kind, prefs.getInt(KEY_SYNC_SENT, 0), prefs.getInt(KEY_SYNC_REFUSED, 0))
    }

    private companion object {
        const val KEY_CONSENT = "consent_given"
        const val KEY_API_URL = "api_url"
        const val KEY_API_KEY = "api_key"
        const val KEY_USER_ID = "user_id"
        const val KEY_DEVICE_ID = "device_id"
        const val KEY_PAUSED = "collection_paused"
        const val KEY_DEMO = "demo_mode"
        const val KEY_SENSORS_SETUP = "sensors_setup_done"
        const val KEY_SYNC_AT = "last_sync_at"
        const val KEY_SYNC_KIND = "last_sync_kind"
        const val KEY_SYNC_SENT = "last_sync_sent"
        const val KEY_SYNC_REFUSED = "last_sync_refused"

        fun newDeviceId(): String = "phone-" + UUID.randomUUID().toString().replace("-", "").take(8)
    }
}
