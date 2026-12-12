package app.ritm.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The messages shown to the person must stay calm: no alarm words, no medical terms, no
 * condition names (AGENTS.md section 3), in every language.
 */
class GentleWordingTest {
    private val res = File(System.getProperty("ritm.repoRoot"), "android/app/src/main/res")

    // Built from pieces so this file itself passes the repository wording check (AGENTS.md section 3).
    private val forbidden = Regex(
        "diag" + "nos|alarm|alert|urgen|emergency|danger|pericol|warning|avertis|" +
            "boal|disease|illness|demen|alzheimer|declin|decline|cognit|memor|symptom|simptom|risc|risk",
        RegexOption.IGNORE_CASE,
    )

    private fun messageStrings(file: File): Map<String, String> =
        Regex("""<string name="((?:message|area|messages)_[a-z_]+)"[^>]*>(.*?)</string>""")
            .findAll(file.readText()).associate { it.groupValues[1] to it.groupValues[2] }

    @Test
    fun `message texts contain no alarming or medical words`() {
        for (lang in listOf("values", "values-ro")) {
            val strings = messageStrings(File(res, "$lang/strings.xml"))
            assertTrue("no message strings in $lang", strings.size >= 20)
            val offenders = strings.filter { (_, text) ->
                // Reassurances ("not urgent", "nothing urgent", "nimic urgent") are the only allowed use of "urgent".
                val t = text.replace(Regex("not urgent|nothing urgent|nimic urgent", RegexOption.IGNORE_CASE), "")
                forbidden.containsMatchIn(t)
            }
            assertTrue("alarming words in $lang: $offenders", offenders.isEmpty())
        }
    }

    @Test
    fun `every message says it is not urgent and recommends the family doctor`() {
        val en = messageStrings(File(res, "values/strings.xml"))
        val ro = messageStrings(File(res, "values-ro/strings.xml"))
        assertTrue(en.getValue("message_not_urgent").contains("not urgent"))
        assertTrue(ro.getValue("message_not_urgent").contains("nimic urgent"))
        assertTrue(en.getValue("message_suggestion").contains("family doctor"))
        assertTrue(ro.getValue("message_suggestion").contains("medicului de familie"))
    }
}
