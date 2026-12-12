package app.ritm.keyboard.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SystemTypingRecorderTest {

    @Test
    fun `net one-character changes are keys, larger changes break the chain`() {
        assertEquals(TextChange.TYPED, TextChange.classify(addedCount = 1, removedCount = 0, isPassword = false))
        // Gboard re-commits the word being composed on every key: "ce" -> "cev".
        assertEquals(TextChange.TYPED, TextChange.classify(addedCount = 3, removedCount = 2, isPassword = false))
        assertEquals(TextChange.DELETED, TextChange.classify(addedCount = 0, removedCount = 1, isPassword = false))
        assertEquals(TextChange.DELETED, TextChange.classify(addedCount = 2, removedCount = 3, isPassword = false))
        assertEquals(TextChange.OTHER, TextChange.classify(addedCount = 6, removedCount = 0, isPassword = false)) // suggestion / swipe
        assertEquals(TextChange.OTHER, TextChange.classify(addedCount = 0, removedCount = 12, isPassword = false)) // clear field
        assertEquals(TextChange.IGNORED, TextChange.classify(addedCount = 1, removedCount = 0, isPassword = true))
    }

    private var now = 0L
    private val recorder = SystemTypingRecorder(uptimeNowMs = { now })

    private fun at(t: Long, change: TextChange) { now = t; recorder.onChange(t, change) }

    @Test
    fun `intervals are press-to-press within a burst`() {
        at(1_000, TextChange.TYPED)
        at(1_200, TextChange.TYPED)
        at(1_500, TextChange.TYPED)
        at(1_900, TextChange.DELETED)
        val a = recorder.liveAggregate()!!
        assertEquals(4, a.keystrokes)
        assertEquals(300.0, a.intervalMedianMs!!, 1e-9) // gaps 200, 300, 400
        assertEquals(100.0, a.intervalIqrMs!!, 1e-9)
        assertEquals(0.25, a.deletionRate, 1e-9)
    }

    @Test
    fun `suggestions, password fields, focus changes and long pauses start a new burst`() {
        at(1_000, TextChange.TYPED)
        at(1_100, TextChange.OTHER)     // suggestion picked
        at(1_200, TextChange.TYPED)     // no gap: burst restarted
        at(1_300, TextChange.IGNORED)   // password field
        at(1_400, TextChange.TYPED)
        recorder.breakChain()           // focus moved
        at(1_500, TextChange.TYPED)
        at(9_000, TextChange.TYPED)     // 7.5 s pause
        val events = recorder.liveEvents()
        assertEquals(5, events.size)
        events.forEach { assertNull(it.gapMs) }
        assertNull(recorder.liveAggregate()!!.intervalMedianMs)
    }

    @Test
    fun `only the last 60 seconds are kept`() {
        at(0, TextChange.TYPED)
        at(100, TextChange.TYPED)
        now = 61_000
        assertNull(recorder.liveAggregate())
    }
}
