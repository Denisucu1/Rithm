package app.ritm.sensors

import app.ritm.core.contract.DeviceType
import app.ritm.core.contract.MetricName
import app.ritm.core.contract.Source
import app.ritm.core.contract.Window
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class FakeSensorRepositoryTest {
    private val fixture = FixtureMetrics.parse(ContractTestSupport.fixtureJson)
    private val repo = FakeSensorRepository(fixture)

    @Test
    fun `fixture parses completely`() {
        assertEquals(31, fixture.size)
    }

    @Test
    fun `returns only daily sensor rows of the fixture date`() = runTest {
        val rows = repo.getDailyMetrics(LocalDate.parse("2026-12-10"))
        assertTrue(rows.isNotEmpty())
        assertTrue(rows.all { it.window == Window.DAY && it.source != Source.KEYBOARD })
        assertTrue(rows.all { it.userId == "demo-user-001" && it.date == LocalDate.parse("2026-12-10") })
        // 3 gait + 4 gps + 2 screen + 4 sleep + 4 activity.
        assertEquals(17, rows.size)
        ContractTestSupport.assertSchemaValid(rows)
    }

    @Test
    fun `watch wins for activity and sleep`() = runTest {
        val rows = repo.getDailyMetrics(LocalDate.parse("2026-12-10"))
        val steps = rows.filter { it.metric == MetricName.STEPS }
        assertEquals(1, steps.size)
        assertEquals(DeviceType.WATCH, steps.single().deviceType)
    }

    @Test
    fun `other dates reuse the latest fixture day`() = runTest {
        val date = LocalDate.parse("2027-01-05")
        val rows = repo.getDailyMetrics(date)
        assertEquals(17, rows.size)
        assertTrue(rows.all { it.date == date })
        ContractTestSupport.assertSchemaValid(rows)
    }

    @Test
    fun `is idempotent apart from createdAt`() = runTest {
        val date = LocalDate.parse("2026-12-11")
        val a = repo.getDailyMetrics(date).map { it.copy(createdAt = java.time.Instant.EPOCH) }.toSet()
        val b = repo.getDailyMetrics(date).map { it.copy(createdAt = java.time.Instant.EPOCH) }.toSet()
        assertEquals(a, b)
    }
}
