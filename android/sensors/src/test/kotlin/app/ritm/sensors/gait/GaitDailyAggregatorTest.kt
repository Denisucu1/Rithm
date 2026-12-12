package app.ritm.sensors.gait

import app.ritm.core.contract.MetricName
import app.ritm.sensors.ContractTestSupport
import app.ritm.sensors.MetricFactory
import app.ritm.sensors.SensorConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class GaitDailyAggregatorTest {
    private fun bout(cadence: Double, cv: Double, intervals: Int) =
        GaitBoutSummary(0, intervals * 0.55, intervals + 1, intervals, cadence, cv)

    @Test
    fun `day figures are interval weighted`() {
        val windows = List(8) { GaitWindow(it * 900_000L, it * 900_000L + 60_000, 60.0, 900.0, 12.0) }
        val bouts = listOf(bout(100.0, 0.02, 100), bout(110.0, 0.04, 20), bout(120.0, 0.10, 10))
        val day = GaitDailyAggregator.aggregate(windows, bouts)
        assertEquals(100.0, day.cadenceSpm!!, 0.0)
        assertEquals((0.02 * 100 + 0.04 * 20 + 0.10 * 10) / 130, day.stepIntervalCv!!, 1e-9)
        // 8 windows x 12 s walking x (900 / 60) = 1440 s = 24 min.
        assertEquals(24.0, day.walkingMinutes!!, 1e-9)
    }

    @Test
    fun `too little data omits metrics`() {
        val day = GaitDailyAggregator.aggregate(
            listOf(GaitWindow(0, 120_000, 120.0, 120.0, 30.0)),
            listOf(bout(105.0, 0.03, 12)),
        )
        assertNull(day.cadenceSpm)
        assertNull(day.stepIntervalCv)
        assertNull(day.walkingMinutes)
    }

    @Test
    fun `emitted gait metrics are schema valid`() {
        val windows = List(6) { GaitWindow(0, 60_000, 60.0, 900.0, 20.0) }
        val day = GaitDailyAggregator.aggregate(windows, listOf(bout(104.0, 0.035, 80)))
        val f = MetricFactory(SensorConfig("demo-user-001", "phone-test"))
        val date = LocalDate.parse("2026-12-10")
        val rows = listOf(
            f.phone(MetricName.CADENCE_SPM, day.cadenceSpm!!, date),
            f.phone(MetricName.STEP_INTERVAL_CV, day.stepIntervalCv!!, date),
            f.phone(MetricName.WALKING_MINUTES, day.walkingMinutes!!, date),
        )
        ContractTestSupport.assertSchemaValid(rows)
    }
}
