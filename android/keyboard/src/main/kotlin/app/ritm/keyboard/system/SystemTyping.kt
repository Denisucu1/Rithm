package app.ritm.keyboard.system

import android.os.SystemClock
import app.ritm.keyboard.RitmKeyboard

/**
 * PROTOTYPE: typing rhythm with the phone's own keyboard, through an accessibility service.
 *
 * Measurements stay on the phone (live view only) and are NOT uploaded: keyboard metrics from an
 * accessibility source are not part of docs/contract.md yet. See
 * android/keyboard/CONTRACT_CHANGE_REQUEST.md.
 */
object SystemTyping {
    val recorder = SystemTypingRecorder(uptimeNowMs = SystemClock::uptimeMillis)

    /** Same gate as the Ritm keyboard: consent, a user id and collection not paused. */
    fun mayRecord(): Boolean = RitmKeyboard.host?.identity() != null

    fun liveAggregate(): SystemTypingAggregate? = recorder.liveAggregate()

    fun clear() = recorder.clear()
}
