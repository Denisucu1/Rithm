package app.ritm.sensors

import app.ritm.core.contract.DeviceType
import app.ritm.core.contract.MetricName
import app.ritm.core.contract.Source
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SensorRepositoryImplTest {
    private val f = MetricFactory(SensorConfig("demo-user-001", "phone-test"))
    private val d = LocalDate.parse("2026-12-10")

    @Test
    fun `watch sleep and steps win over phone estimates`() = runTest {
        val watch = MetricCollector {
            listOf(
                f.device(MetricName.SLEEP_DURATION_MIN, 410.0, it, DeviceType.WATCH_VIRTUAL),
                f.device(MetricName.STEPS, 6400.0, it, DeviceType.WATCH_VIRTUAL),
            )
        }
        val phone = MetricCollector {
            listOf(
                f.phone(MetricName.SLEEP_DURATION_MIN, 380.0, it),
                f.phone(MetricName.SLEEP_REGULARITY, 74.0, it),
                f.phone(MetricName.STEPS, 5100.0, it),
                f.phone(MetricName.DAILY_SESSIONS, 40.0, it),
            )
        }
        val rows = SensorRepositoryImpl(listOf(phone, watch)).getDailyMetrics(d)
        val byMetric = rows.associateBy { it.metric }
        assertEquals(4, rows.size)
        assertEquals(DeviceType.WATCH_VIRTUAL, byMetric.getValue(MetricName.SLEEP_DURATION_MIN).deviceType)
        assertEquals(DeviceType.WATCH_VIRTUAL, byMetric.getValue(MetricName.STEPS).deviceType)
        assertEquals(DeviceType.PHONE, byMetric.getValue(MetricName.SLEEP_REGULARITY).deviceType)
        ContractTestSupport.assertSchemaValid(rows)
    }

    @Test
    fun `failing collector is skipped and other dates are dropped`() = runTest {
        val broken = MetricCollector { error("no permission") }
        val mixed = MetricCollector {
            listOf(f.phone(MetricName.CADENCE_SPM, 104.0, it), f.phone(MetricName.CADENCE_SPM, 99.0, it.minusDays(1)))
        }
        val rows = SensorRepositoryImpl(listOf(broken, mixed)).getDailyMetrics(d)
        assertEquals(1, rows.size)
        assertTrue(rows.all { it.date == d && it.source == Source.GAIT })
    }
}
