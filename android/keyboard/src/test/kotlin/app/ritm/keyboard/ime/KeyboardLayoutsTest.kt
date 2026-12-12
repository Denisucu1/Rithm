package app.ritm.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardLayoutsTest {
    private val letterKeys = KeyboardLayouts.letters.flatten().mapNotNull { it.action as? KeyAction.Text }

    @Test
    fun `no separate diacritics row, standard QWERTY rows first`() {
        val rows = KeyboardLayouts.letters.map { row -> row.mapNotNull { (it.action as? KeyAction.Text)?.lower }.joinToString("") }
        assertEquals("qwertyuiop", rows[0])
        assertEquals("asdfghjkl", rows[1])
        assertTrue(rows[2].startsWith("zxcvbnm"))
        assertTrue(letterKeys.none { it.lower in setOf("ă", "â", "î", "ș", "ț") })
    }

    @Test
    fun `every Romanian diacritic is reachable by long press`() {
        val byLetter = letterKeys.associate { it.lower to it.alternates }
        assertEquals(listOf("ă", "â"), byLetter["a"])
        assertEquals(listOf("î"), byLetter["i"])
        assertEquals(listOf("ș"), byLetter["s"])
        assertEquals(listOf("ț"), byLetter["t"])
        assertEquals(setOf("ă", "â", "î", "ș", "ț"), letterKeys.flatMap { it.alternates }.toSet())
        // Comma-below forms, as Romanian orthography requires (not cedilla ş ţ).
        assertTrue(letterKeys.flatMap { it.alternates }.none { it == "ş" || it == "ţ" })
    }
}
