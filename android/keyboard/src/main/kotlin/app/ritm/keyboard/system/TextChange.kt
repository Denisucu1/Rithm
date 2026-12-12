package app.ritm.keyboard.system

/**
 * What one text-change notification from the accessibility service means for typing rhythm.
 * Only character counts and the password flag are used; the text itself is never read.
 */
enum class TextChange {
    /** The field grew by exactly one character: one key typed (also during word composition). */
    TYPED,
    /** The field shrank by exactly one character: one deletion. */
    DELETED,
    /** Anything else (suggestion picked, swipe word, paste, autocorrect): breaks the rhythm chain. */
    OTHER,
    /** Password field: not measured at all. */
    IGNORED;

    companion object {
        /**
         * Classifies a change from its counts. Keyboards such as Gboard replace the word being
         * composed on every key (removed = k, added = k + 1), so the net change is what matters.
         */
        fun classify(addedCount: Int, removedCount: Int, isPassword: Boolean): TextChange = when {
            isPassword -> IGNORED
            addedCount - removedCount == 1 -> TYPED
            addedCount - removedCount == -1 -> DELETED
            else -> OTHER
        }
    }
}
