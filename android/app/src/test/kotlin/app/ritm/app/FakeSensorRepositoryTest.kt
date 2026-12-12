package app.ritm.app

import app.ritm.app.sensors.FakeSensorRepository
import app.ritm.core.contract.DeviceType
import app.ritm.core.contract.Source
import app.ritm.core.contract.Window
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class FakeSensorRepositoryTest {
    private val fixture = File(System.getProperty("ritm.repoRoot"), "docs/examples/metrics_sample.json").readText()

    private val repo = FakeSensorRepository(
        fixtureJson = { fixture },
        userId = { "test-user-1" },
        deviceId = { "phone-test" },
        clock = Clock.fixed(Instant.parse("2026-12-12T03:00:00Z"), ZoneOffset.UTC),
    )

    @Test
    fun `returns only daily non-keyboard metrics for the requested date`() = runTest {
        val date = LocalDate.of(2026, 12, 11)
        val metrics = repo.getDailyMetrics(date)
        assertTrue(metrics.isNotEmpty())
        metrics.forEach {
            assertEquals(Window.DAY, it.window)
            assertTrue(it.source != Source.KEYBOARD)
            assertEquals(date, it.date)
            assertEquals("test-user-1", it.userId)
            assertTrue(it.deviceType == DeviceType.PHONE || it.deviceType == DeviceType.WATCH)
        }
    }

    @Test
    fun `watch rows win over phone rows and the result is idempotent`() = runTest {
        val date = LocalDate.of(2026, 12, 11)
        val first = repo.getDailyMetrics(date)
        val watchMetrics = first.filter { it.deviceType == DeviceType.WATCH }.map { it.metric }.toSet()
        assertTrue(first.none { it.deviceType == DeviceType.PHONE && it.metric in watchMetrics })
        assertEquals(first, repo.getDailyMetrics(date))
    }
}
