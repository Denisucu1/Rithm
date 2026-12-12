package app.ritm.keyboard.timing

/**
 * The only thing Ritm ever records about a key press (privacy rule 1, docs/contract.md section 8):
 * when it went down, when it came up (both `SystemClock.uptimeMillis()`), and whether it was a
 * backspace. There is deliberately no field for which key was pressed.
 */
data class KeystrokeEvent(
    val downTs: Long,
    val upTs: Long,
    val isBackspace: Boolean,
)
