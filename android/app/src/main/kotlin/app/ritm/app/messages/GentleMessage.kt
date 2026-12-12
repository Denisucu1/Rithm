package app.ritm.app.messages

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A calm message for the person using the phone, created when the backend stores a new alert.
 * It carries only which areas changed (signal sources) and the date; the wording is the app's own.
 */
data class GentleMessage(val alertId: String, val asOfDate: String, val areas: List<String>)

/** Remembers the last alert turned into a message, the unread message and the on/off switch. */
class MessageStore(context: Context) {
    private val prefs = context.getSharedPreferences("ritm_messages", Context.MODE_PRIVATE)

    private val _pending = MutableStateFlow(loadPending())
    /** Message not yet acknowledged with "I understand"; shown on the Today screen. */
    val pending: StateFlow<GentleMessage?> = _pending.asStateFlow()

    private val _open = MutableStateFlow(false)
    /** True while the full-screen message should be shown (opened from the notification or card). */
    val open: StateFlow<Boolean> = _open.asStateFlow()

    private val _enabled = MutableStateFlow(prefs.getBoolean(KEY_ENABLED, true))
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    val lastAlertId: String? get() = prefs.getString(KEY_LAST_ALERT, null)

    fun setEnabled(on: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, on).apply()
        _enabled.value = on
    }

    /** A new alert from the backend: shown once, then remembered so it is not shown again. */
    fun receive(message: GentleMessage) {
        prefs.edit().putString(KEY_LAST_ALERT, message.alertId).apply()
        showPending(message)
    }

    /** The "show an example" message: shown like a real one, but the last real alert is kept. */
    fun showSample(message: GentleMessage) = showPending(message)

    private fun showPending(message: GentleMessage) {
        prefs.edit()
            .putString(KEY_PENDING_ID, message.alertId)
            .putString(KEY_PENDING_DATE, message.asOfDate)
            .putString(KEY_PENDING_AREAS, message.areas.joinToString(","))
            .apply()
        _pending.value = message
    }

    fun openMessage() { if (_pending.value != null) _open.value = true }

    fun acknowledge() {
        prefs.edit().remove(KEY_PENDING_ID).remove(KEY_PENDING_DATE).remove(KEY_PENDING_AREAS).apply()
        _pending.value = null
        _open.value = false
    }

    fun clear() {
        prefs.edit().clear().apply()
        _pending.value = null
        _open.value = false
        _enabled.value = true
    }

    private fun loadPending(): GentleMessage? {
        val id = prefs.getString(KEY_PENDING_ID, null) ?: return null
        return GentleMessage(
            alertId = id,
            asOfDate = prefs.getString(KEY_PENDING_DATE, "").orEmpty(),
            areas = prefs.getString(KEY_PENDING_AREAS, "").orEmpty().split(',').filter { it.isNotBlank() },
        )
    }

    private companion object {
        const val KEY_ENABLED = "enabled"
        const val KEY_LAST_ALERT = "last_alert_id"
        const val KEY_PENDING_ID = "pending_id"
        const val KEY_PENDING_DATE = "pending_date"
        const val KEY_PENDING_AREAS = "pending_areas"
    }
}
