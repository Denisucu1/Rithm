package app.ritm.sensors

import app.ritm.core.contract.DeviceType
import app.ritm.core.contract.MetricName
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class SourcePriorityTest {
    private val factory = MetricFactory(
        SensorConfig("demo-user-001", "phone-test"),
        Clock.fixed(Instant.parse("2026-12-11T03:00:00Z"), ZoneOffset.UTC),
    )
    private val day = LocalDate.parse("2026-12-10")

    @Test
    fun `watch beats virtual watch beats phone`() {
        val rows = listOf(
            factory.phone(MetricName.STEPS, 4000.0, day),
            factory.device(MetricName.STEPS, 6000.0, day, DeviceType.WATCH_VIRTUAL),
            factory.device(MetricName.STEPS, 7000.0, day, DeviceType.WATCH),
            factory.phone(MetricName.SLEEP_DURATION_MIN, 400.0, day),
            factory.device(MetricName.SLEEP_DURATION_MIN, 380.0, day, DeviceType.WATCH_VIRTUAL),
        )
        val out = SourcePriority.apply(rows).associateBy { it.metric }
        assertEquals(DeviceType.WATCH, out.getValue(MetricName.STEPS).deviceType)
        assertEquals("phone-test-watch", out.getValue(MetricName.STEPS).deviceId)
        assertEquals(DeviceType.WATCH_VIRTUAL, out.getValue(MetricName.SLEEP_DURATION_MIN).deviceType)
        assertEquals("phone-test-vwatch", out.getValue(MetricName.SLEEP_DURATION_MIN).deviceId)
        ContractTestSupport.assertSchemaValid(out.values.toList())
    }

    @Test
    fun `phone-only metrics are untouched`() {
        val rows = listOf(
            factory.phone(MetricName.CADENCE_SPM, 105.0, day),
            factory.phone(MetricName.DAILY_SESSIONS, 41.0, day),
        )
        assertEquals(rows.toSet(), SourcePriority.apply(rows).toSet())
    }

    @Test
    fun `counts are rounded to whole numbers`() {
        assertEquals(42.0, factory.phone(MetricName.DAILY_SESSIONS, 41.6, day).value, 0.0)
    }

    @Test
    fun `schema check rejects a metric outside its range`() {
        val bad = ContractTestSupport.toJson(factory.phone(MetricName.STEP_INTERVAL_CV, 0.04, day))
        bad.put("value", 3.5)
        val failed = runCatching { ContractTestSupport.assertSchemaValidJson(bad) }.isFailure
        org.junit.Assert.assertTrue("validator must reject value 3.5 for step_interval_cv", failed)
    }
}
