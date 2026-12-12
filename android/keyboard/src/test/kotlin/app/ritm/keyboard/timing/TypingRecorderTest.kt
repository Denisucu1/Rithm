package app.ritm.keyboard.timing

import app.ritm.core.contract.DeviceType
import app.ritm.core.contract.MetricName
import app.ritm.core.contract.Window
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class TypingRecorderTest {
    private val zone = ZoneId.of("Europe/Bucharest")
    private val identity = KeyboardIdentity("test-user-1", "phone-test")

    /** Fake clocks: uptime starts at 0 when the wall clock reads 2026-12-11 09:58:00 local. */
    private val wallStart = ZonedDateTime.of(2026, 12, 11, 9, 58, 0, 0, zone).toInstant().toEpochMilli()
    private var uptime = 0L
    private val recorder = TypingRecorder(
        wallNowMs = { wallStart + uptime },
        uptimeNowMs = { uptime },
        zone = { zone },
    )

    private fun type(n: Int, backspaceEvery: Int = 0) {
        repeat(n) { i ->
            val down = uptime
            uptime += 100
            recorder.record(KeystrokeEvent(down, uptime, backspaceEvery > 0 && i % backspaceEvery == 0))
            uptime += 150
        }
    }

    @Test
    fun `current hour is kept until flushed with includeCurrent`() {
        type(10)
        assertTrue(recorder.flush(identity, includeCurrent = false).isEmpty())
        val snapshot = recorder.flush(identity, includeCurrent = true)
        assertEquals(10.0, snapshot.single { it.metric == MetricName.KEYSTROKES_COUNT }.value, 0.0)
        // The snapshot stays buffered: a later flush covers everything typed in the hour.
        type(5)
        val again = recorder.flush(identity, includeCurrent = true)
        assertEquals(15.0, again.single { it.metric == MetricName.KEYSTROKES_COUNT }.value, 0.0)
    }

    @Test
    fun `events are split by local hour and completed hours are released once`() {
        type(4)
        uptime += 3 * 60_000 // now 10:01
        val hourCompleted = run {
            val down = uptime
            uptime += 100
            recorder.record(KeystrokeEvent(down, uptime, false))
        }
        assertTrue(hourCompleted)

        val done = recorder.flush(identity, includeCurrent = false)
        assertTrue(done.isNotEmpty())
        done.forEach {
            assertEquals(Window.HOUR, it.window)
            assertEquals(9, it.hour)
            assertEquals(LocalDate.of(2026, 12, 11), it.date)
            assertEquals(DeviceType.PHONE, it.deviceType)
            assertEquals("test-user-1", it.userId)
        }
        assertEquals(4.0, done.single { it.metric == MetricName.KEYSTROKES_COUNT }.value, 0.0)
        assertTrue(recorder.flush(identity, includeCurrent = false).isEmpty())

        val current = recorder.flush(identity, includeCurrent = true)
        assertEquals(10, current.first().hour)
    }

    @Test
    fun `hourly metrics carry all five keyboard metrics`() {
        type(20, backspaceEvery = 5)
        val metrics = recorder.flush(identity, includeCurrent = true).associateBy { it.metric }
        assertEquals(
            setOf(
                MetricName.HOLD_TIME_MEDIAN_MS, MetricName.FLIGHT_TIME_MEDIAN_MS, MetricName.FLIGHT_TIME_IQR_MS,
                MetricName.BACKSPACE_RATE, MetricName.KEYSTROKES_COUNT,
            ),
            metrics.keys,
        )
        assertEquals(100.0, metrics.getValue(MetricName.HOLD_TIME_MEDIAN_MS).value, 1e-9)
        assertEquals(150.0, metrics.getValue(MetricName.FLIGHT_TIME_MEDIAN_MS).value, 1e-9)
        assertEquals(0.2, metrics.getValue(MetricName.BACKSPACE_RATE).value, 1e-9)
    }

    @Test
    fun `live window keeps only the last 60 seconds`() {
        type(10)
        assertEquals(10, recorder.liveEvents().size)
        uptime += 61_000
        assertTrue(recorder.liveEvents().isEmpty())
        type(3)
        assertEquals(3, recorder.liveAggregate()!!.keystrokes)
    }

    @Test
    fun `clear drops everything`() {
        type(5)
        recorder.clear()
        assertTrue(recorder.flush(identity, includeCurrent = true).isEmpty())
        assertFalse(recorder.liveEvents().isNotEmpty())
    }
}
