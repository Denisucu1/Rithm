package app.ritm.keyboard

import android.os.SystemClock
import app.ritm.core.contract.Metric
import app.ritm.keyboard.timing.KeyboardIdentity
import app.ritm.keyboard.timing.KeystrokeEvent
import app.ritm.keyboard.timing.TypingAggregate
import app.ritm.keyboard.timing.TypingRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Implemented by android/app: who the metrics belong to and where they go. */
interface KeyboardHost {
    /** Null when collection is not allowed (no consent, paused, no user id): nothing is recorded. */
    fun identity(): KeyboardIdentity?

    /** Receives hourly keyboard metrics; the app queues them for upload. */
    suspend fun deliver(metrics: List<Metric>)
}

/**
 * Process-wide hand-off between the IME and the app (they run in the same process).
 * Holds only timing events, never key values or text.
 */
object RitmKeyboard {
    @Volatile
    var host: KeyboardHost? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val recorder = TypingRecorder(
        wallNowMs = System::currentTimeMillis,
        uptimeNowMs = SystemClock::uptimeMillis,
    )

    /** Called by the IME for every completed key press in a field that may be recorded. */
    fun onKeystroke(downTs: Long, upTs: Long, isBackspace: Boolean) {
        val identity = host?.identity() ?: return
        val hourCompleted = recorder.record(KeystrokeEvent(downTs, upTs, isBackspace))
        if (hourCompleted) scope.launch { flushTo(identity, includeCurrent = false) }
    }

    /** Called when the keyboard is hidden: hands the current hour's snapshot to the app. */
    fun onKeyboardHidden() {
        val identity = host?.identity() ?: return
        scope.launch { flushTo(identity, includeCurrent = true) }
    }

    /** Used by the app's sync worker right before uploading. */
    suspend fun flushNow() {
        val identity = host?.identity() ?: return
        flushTo(identity, includeCurrent = true)
    }

    /** Rolling aggregate of the last 60 s, for the live demo screen. */
    fun liveAggregate(): TypingAggregate? = recorder.liveAggregate()

    /** Timing events of the last 60 s (timestamps and backspace flags only). */
    fun liveEvents(): List<KeystrokeEvent> = recorder.liveEvents()

    /** Uptime clock the live events are expressed in. */
    fun uptimeNowMs(): Long = SystemClock.uptimeMillis()

    fun clear() = recorder.clear()

    private suspend fun flushTo(identity: KeyboardIdentity, includeCurrent: Boolean) {
        val metrics = recorder.flush(identity, includeCurrent)
        if (metrics.isNotEmpty()) host?.deliver(metrics)
    }
}
