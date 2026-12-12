package app.ritm.keyboard.ime

/** What a key does. Text keys carry their output; this never reaches the timing code. */
sealed interface KeyAction {
    /** [alternates] appear on a long press, like on common phone keyboards (a -> ă, â). */
    data class Text(
        val lower: String,
        val upper: String = lower.uppercase(),
        val alternates: List<String> = emptyList(),
    ) : KeyAction
    data object Backspace : KeyAction
    data object Shift : KeyAction
    data object Space : KeyAction
    data object Enter : KeyAction
    data object ToSymbols : KeyAction
    data object ToLetters : KeyAction
}

data class KeySpec(val action: KeyAction, val label: String? = null, val weight: Float = 1f)

/** QWERTY with Romanian diacritics on long press, plus a digits-and-symbols layer. */
object KeyboardLayouts {
    /** Romanian diacritics reached by holding the base letter. */
    val ALTERNATES: Map<String, List<String>> = mapOf(
        "a" to listOf("ă", "â"),
        "i" to listOf("î"),
        "s" to listOf("ș"),
        "t" to listOf("ț"),
    )

    private fun letters(row: String) = row.map {
        val c = it.toString()
        KeySpec(KeyAction.Text(c, alternates = ALTERNATES[c].orEmpty()))
    }

    val letters: List<List<KeySpec>> = listOf(
        letters("qwertyuiop"),
        letters("asdfghjkl"),
        listOf(KeySpec(KeyAction.Shift, "⇧", 1.5f)) + letters("zxcvbnm") +
            KeySpec(KeyAction.Backspace, "⌫", 1.5f),
        listOf(
            KeySpec(KeyAction.ToSymbols, "?123", 1.5f),
            KeySpec(KeyAction.Text(",")),
            KeySpec(KeyAction.Space, "Ritm", 5f),
            KeySpec(KeyAction.Text(".")),
            KeySpec(KeyAction.Enter, "⏎", 1.5f),
        ),
    )

    val symbols: List<List<KeySpec>> = listOf(
        letters("1234567890"),
        letters("@#%&-+()/"),
        letters("*\"':;!?=_"),
        listOf(KeySpec(KeyAction.ToLetters, "ABC", 1.5f)) + letters("€$<>[]") +
            KeySpec(KeyAction.Backspace, "⌫", 1.5f),
        listOf(
            KeySpec(KeyAction.ToLetters, "ABC", 1.5f),
            KeySpec(KeyAction.Text(",")),
            KeySpec(KeyAction.Space, "Ritm", 5f),
            KeySpec(KeyAction.Text(".")),
            KeySpec(KeyAction.Enter, "⏎", 1.5f),
        ),
    )
}
