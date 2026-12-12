package app.ritm.keyboard

import app.ritm.core.json.MetricJson
import app.ritm.keyboard.timing.KeyboardIdentity
import app.ritm.keyboard.timing.KeystrokeAggregator
import app.ritm.keyboard.timing.KeystrokeEvent
import app.ritm.keyboard.timing.TypingAggregate
import app.ritm.keyboard.timing.TypingRecorder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Field
import java.lang.reflect.Modifier

/**
 * Privacy self-check (docs/contract.md section 8, rule 1): fails if a keyboard or extension code
 * path could store, log or send a key value or a character.
 */
class PrivacySelfCheckTest {

    private val repoRoot = File(System.getProperty("ritm.repoRoot") ?: error("ritm.repoRoot not set"))
    private val keyboardMain = File(repoRoot, "android/keyboard/src/main/kotlin/app/ritm/keyboard")

    // ---- 1. Data structures: nothing that can hold a character ----

    @Test
    fun `a keystroke event is exactly two timestamps and a backspace flag`() {
        val fields = KeystrokeEvent::class.java.declaredFields.filterNot { it.isSynthetic || Modifier.isStatic(it.modifiers) }
        assertEquals(
            mapOf("downTs" to Long::class.javaPrimitiveType, "upTs" to Long::class.javaPrimitiveType, "isBackspace" to Boolean::class.javaPrimitiveType),
            fields.associate { it.name to it.type },
        )
    }

    @Test
    fun `recording classes have no field that can hold text`() {
        val classes = listOf(
            KeystrokeEvent::class.java, TypingAggregate::class.java, TypingRecorder::class.java,
            KeystrokeAggregator::class.java, RitmKeyboard::class.java,
        )
        val offenders = classes.flatMap { c -> c.declaredFields.filter(::canHoldText).map { "${c.simpleName}.${it.name}: ${it.genericType}" } }
        assertTrue("fields able to hold text: $offenders", offenders.isEmpty())
    }

    @Test
    fun `the recording entry point takes only timings and a flag`() {
        val method = RitmKeyboard::class.java.declaredMethods.single { it.name == "onKeystroke" }
        assertEquals(
            listOf(Long::class.javaPrimitiveType, Long::class.javaPrimitiveType, Boolean::class.javaPrimitiveType),
            method.parameterTypes.toList(),
        )
        val record = TypingRecorder::class.java.declaredMethods.single { it.name == "record" }
        assertEquals(listOf(KeystrokeEvent::class.java), record.parameterTypes.toList())
    }

    // ---- 2. Source code: timing path never sees the key, nothing is logged ----

    @Test
    fun `timing code never touches key actions or text APIs`() {
        val timingSources = File(keyboardMain, "timing").walk().filter { it.extension == "kt" }.toList() +
            File(keyboardMain, "RitmKeyboard.kt")
        val forbidden = Regex("""KeyAction|commitText|InputConnection|KeyEvent|CharSequence|\bChar\b|getText|label""")
        val offenders = timingSources.flatMap { f -> codeLines(f).filter { forbidden.containsMatchIn(it) }.map { "${f.name}: $it" } }
        assertTrue("timing code mentions keys or text: $offenders", offenders.isEmpty())
    }

    @Test
    fun `keyboard view hands the timing channel only timestamps and the flag`() {
        val view = File(keyboardMain, "ime/KeyboardView.kt").readText()
        assertTrue(view.contains("private val onTiming: (downTs: Long, upTs: Long, isBackspace: Boolean) -> Unit"))
        val calls = Regex("""onTiming\(([^)]*)\)""").findAll(view).map { it.groupValues[1] }.toList()
        assertEquals(listOf("downTs, upTs, isBackspace"), calls)
        val service = File(keyboardMain, "ime/RitmInputMethodService.kt").readText()
        val recordCalls = Regex("""RitmKeyboard\.onKeystroke\(([^)]*)\)""").findAll(service).map { it.groupValues[1] }.toList()
        assertEquals(listOf("downTs, upTs, isBackspace"), recordCalls)
    }

    @Test
    fun `keyboard module never logs`() {
        val logging = Regex("""\bLog\.[a-z]|println\(|System\.(out|err)|Timber|printStackTrace""")
        val offenders = keyboardMain.walk().filter { it.extension == "kt" }
            .flatMap { f -> codeLines(f).filter { logging.containsMatchIn(it) }.map { "${f.name}: $it" } }.toList()
        assertTrue("logging in keyboard module: $offenders", offenders.isEmpty())
    }

    @Test
    fun `extension content script reads the key only inside its in-memory helpers`() {
        val content = File(repoRoot, "extension/src/content.ts").readText()
        val rest = removeFunctions(content, listOf("pressToken", "isBackspaceEvent", "isModifierEvent"))
        val keyReads = Regex("""\.(key|code|keyCode|which|charCode|data|value|textContent|innerText)\b|console\.""")
        val offenders = rest.lines().filterNot { it.trim().startsWith("//") }.filter { keyReads.containsMatchIn(it) }
        assertTrue("extension reads key or text outside helpers: $offenders", offenders.isEmpty())
        assertEquals(
            listOf("batch.push({ d: press.down, u: now(), b: press.backspace });"),
            Regex("""batch\.push\(.*\);""").findAll(content).map { it.value }.toList(),
        )
    }

    @Test
    fun `usual-keyboard prototype never reads text, descriptions or the screen`() {
        val systemDir = File(keyboardMain, "system")
        val forbidden = Regex("""\.text\b|getText|beforeText|contentDescription|\bsource\b|getSource|AccessibilityNodeInfo|rootInActiveWindow|getWindows|\bwindows\b""")
        val offenders = systemDir.walk().filter { it.extension == "kt" }
            .flatMap { f -> codeLines(f).filter { forbidden.containsMatchIn(it) }.map { "${f.name}: $it" } }.toList()
        assertTrue("prototype reads text or screen content: $offenders", offenders.isEmpty())

        val config = File(repoRoot, "android/keyboard/src/main/res/xml/ritm_accessibility.xml").readText()
        assertTrue(config.contains("""android:canRetrieveWindowContent="false""""))
        assertTrue(!config.contains("typeAllMask") && !config.contains("flagRequestFilterKeyEvents"))
    }

    @Test
    fun `usual-keyboard prototype does not upload anything`() {
        val sources = File(keyboardMain, "system").walk().filter { it.extension == "kt" }.joinToString("\n") { it.readText() }
        assertTrue(!Regex("""deliver\(|flush|KeyboardMetrics""").containsMatchIn(sources))
    }

    // ---- 3. Behaviour: what leaves the recorder is numbers only ----

    @Test
    fun `metrics produced from a typing session contain no text`() {
        var uptime = 0L
        val recorder = TypingRecorder(wallNowMs = { 1_765_350_000_000L + uptime }, uptimeNowMs = { uptime })
        repeat(30) { i ->
            val down = uptime
            uptime += 90
            recorder.record(KeystrokeEvent(down, uptime, i % 7 == 0))
            uptime += 160
        }
        val metrics = recorder.flush(KeyboardIdentity("test-user-1", "phone-test"), includeCurrent = true)
        val json = Json.parseToJsonElement(MetricJson.encodeList(metrics)).jsonArray
        val allowedStrings = setOf("user_id", "device_id", "device_type", "source", "metric", "unit", "window", "date", "created_at")
        json.forEach { row ->
            row.jsonObject.forEach { (key, value) ->
                if (value.jsonPrimitive.isString) assertTrue("unexpected text field $key", key in allowedStrings)
            }
            assertEquals("keyboard", row.jsonObject["source"]!!.jsonPrimitive.content)
        }
    }

    // ---- helpers ----

    private fun canHoldText(f: Field): Boolean {
        if (f.isSynthetic) return false
        val t = f.genericType.typeName
        return f.type == Char::class.javaPrimitiveType || f.type == CharArray::class.java ||
            CharSequence::class.java.isAssignableFrom(f.type) || t.contains("String") || t.contains("Character") ||
            t.contains("CharSequence")
    }

    private fun codeLines(f: File) = f.readLines().map { it.trim() }
        .filterNot { it.startsWith("//") || it.startsWith("*") || it.startsWith("/**") || it.startsWith("import ") || it.startsWith("package ") }

    private fun removeFunctions(src: String, names: List<String>): String {
        var out = src
        for (name in names) {
            val start = out.indexOf("function $name(")
            require(start >= 0) { "helper $name not found" }
            var i = out.indexOf('{', start)
            var depth = 0
            while (i < out.length) {
                if (out[i] == '{') depth++ else if (out[i] == '}' && --depth == 0) break
                i++
            }
            out = out.removeRange(start, i + 1)
        }
        return out
    }
}
