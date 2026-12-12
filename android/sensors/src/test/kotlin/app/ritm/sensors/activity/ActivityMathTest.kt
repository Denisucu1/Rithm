package app.ritm.sensors.activity

import app.ritm.core.contract.DeviceType
import app.ritm.core.contract.MetricName
import app.ritm.sensors.ContractTestSupport
import app.ritm.sensors.MetricFactory
import app.ritm.sensors.SensorConfig
import app.ritm.sensors.health.WatchOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class ActivityMathTest {
    private val zone = ZoneId.of("Europe/Bucharest")
    private val d = LocalDate.parse("2026-12-10")

    /** Quiet night, active 08:00-18:00. */
    private val hourly = DoubleArray(24) { h -> if (h in 8 until 18) 600.0 else if (h in 0 until 6) 0.0 else 100.0 }

    @Test
    fun `M10 L5 and relative amplitude`() {
        assertEquals(600.0, ActivityMath.m10(hourly), 1e-9)
        assertEquals(0.0, ActivityMath.l5(hourly), 1e-9)
        assertEquals(1.0, ActivityMath.relativeAmplitude(hourly)!!, 1e-9)
        val flat = DoubleArray(24) { 200.0 }
        assertEquals(0.0, ActivityMath.relativeAmplitude(flat)!!, 1e-9)
        assertNull(ActivityMath.relativeAmplitude(DoubleArray(24)))
    }

    @Test
    fun `active minutes need moderate cadence`() {
        val perMinute = DoubleArray(1440) { if (it in 600 until 630) 112.0 else if (it in 700 until 760) 60.0 else 0.0 }
        assertEquals(30.0, ActivityMath.activeMinutes(perMinute), 1e-9)
    }

    @Test
    fun `phone steps from counter readings`() {
        fun t(h: Int, m: Int = 0) = d.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
        val readings = buildList {
            add(StepCounterReading(d.minusDays(1).atTime(23, 45).atZone(zone).toInstant().toEpochMilli(), 10_000.0))
            var value = 10_000.0
            for (h in 0..23) for (q in 0 until 4) {
                if (h in 9 until 11) value += 250.0
                add(StepCounterReading(t(h, q * 15), value))
            }
        }
        val hourly = PhoneSteps.hourly(readings, d, zone)!!
        assertEquals(2000.0, hourly.sum(), 1e-6)
        assertEquals(1000.0, hourly[9], 1e-6)
    }

    @Test
    fun `phone steps survive a reboot and need coverage`() {
        fun t(h: Int) = d.atTime(h, 0).atZone(zone).toInstant().toEpochMilli()
        val reboot = (0..23).map { h -> StepCounterReading(t(h), if (h < 12) 5_000.0 + h * 100 else (h - 12) * 50.0) }
        val hourly = PhoneSteps.hourly(reboot, d, zone)!!
        // 11 * 100 before the reboot, 0 at the reboot reading, 11 * 50 after.
        assertEquals(1100.0 + 550.0, hourly.sum(), 1e-6)
        val morningOnly = (0..10).map { h -> StepCounterReading(t(h), h * 100.0) }
        assertNull(PhoneSteps.hourly(morningOnly, d, zone))
    }

    @Test
    fun `health connect origins map to watch types`() {
        assertEquals(DeviceType.WATCH_VIRTUAL, WatchOrigin.classify(WatchOrigin.SIMULATOR_PACKAGE, recordedOnPhone = true))
        assertEquals(DeviceType.WATCH, WatchOrigin.classify("com.example.watchapp", recordedOnPhone = false))
        assertNull(WatchOrigin.classify("com.example.phoneapp", recordedOnPhone = true))
    }

    @Test
    fun `activity rows are schema valid for every device type`() {
        val f = MetricFactory(SensorConfig("demo-user-001", "phone-test"))
        val day = ActivityMath.fromHourly(hourly, DoubleArray(1440) { if (it < 45) 120.0 else 0.0 })
        val rows = listOf(DeviceType.WATCH, DeviceType.WATCH_VIRTUAL, DeviceType.PHONE).flatMap { type ->
            listOf(
                f.device(MetricName.STEPS, day.steps!!, d, type),
                f.device(MetricName.ACTIVE_MINUTES, day.activeMinutes!!, d, type),
                f.device(MetricName.M10_ACTIVITY, day.m10!!, d, type),
                f.device(MetricName.RELATIVE_AMPLITUDE, day.relativeAmplitude!!, d, type),
            )
        }
        ContractTestSupport.assertSchemaValid(rows)
    }
}
