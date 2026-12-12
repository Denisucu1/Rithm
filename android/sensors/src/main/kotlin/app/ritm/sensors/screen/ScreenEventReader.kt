package app.ritm.sensors.screen

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import app.ritm.sensors.permissions.SensorPermissions

/**
 * Screen on/off and unlock events from UsageStatsManager (needs usage access, Android 9+).
 * Only the event type and time are read; package names and content are ignored.
 */
class ScreenEventReader(private val context: Context) {

    /** Events between [fromMs] and [toMs], or null when they cannot be read. */
    fun events(fromMs: Long, toMs: Long): List<ScreenEvent>? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        if (!SensorPermissions.hasUsageAccess(context)) return null
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return null
        val events = usm.queryEvents(fromMs, toMs) ?: return null
        val out = mutableListOf<ScreenEvent>()
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            val type = when (e.eventType) {
                UsageEvents.Event.SCREEN_INTERACTIVE -> ScreenEvent.Type.SCREEN_ON
                UsageEvents.Event.SCREEN_NON_INTERACTIVE -> ScreenEvent.Type.SCREEN_OFF
                UsageEvents.Event.KEYGUARD_HIDDEN -> ScreenEvent.Type.UNLOCK
                else -> null
            }
            if (type != null) out += ScreenEvent(e.timeStamp, type)
        }
        return out
    }
}
