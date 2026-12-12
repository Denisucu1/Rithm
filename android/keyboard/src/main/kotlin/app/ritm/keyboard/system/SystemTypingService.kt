package app.ritm.keyboard.system

import android.accessibilityservice.AccessibilityService
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

/**
 * PROTOTYPE accessibility service measuring typing rhythm with the phone's own keyboard.
 *
 * Privacy: it subscribes only to text-change and focus events, cannot read window content
 * (canRetrieveWindowContent=false), and uses only the event time, the added/removed character
 * counts and the password flag. It never reads the event's text, description or source node,
 * and never logs.
 */
class SystemTypingService : AccessibilityService() {

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> onTextChanged(event)
            AccessibilityEvent.TYPE_VIEW_FOCUSED, AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ->
                SystemTyping.recorder.breakChain()
        }
    }

    private fun onTextChanged(event: AccessibilityEvent) {
        // The Ritm keyboard already measures precisely; never count the same typing twice.
        if (!SystemTyping.mayRecord() || ritmKeyboardIsCurrent()) return
        val change = TextChange.classify(event.addedCount, event.removedCount, event.isPassword)
        // Defensive: if an event carries no time (0), use the delivery time, which is immediate
        // because notificationTimeout is 0.
        val at = event.eventTime.takeIf { it > 0 } ?: SystemClock.uptimeMillis()
        SystemTyping.recorder.onChange(at, change)
    }

    private fun ritmKeyboardIsCurrent(): Boolean =
        Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            ?.startsWith("$packageName/") == true

    override fun onInterrupt() = SystemTyping.recorder.breakChain()

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        SystemTyping.clear()
        return super.onUnbind(intent)
    }
}
