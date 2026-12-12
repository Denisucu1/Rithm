package app.ritm.sensors.gps

import app.ritm.core.contract.MetricName
import app.ritm.sensors.ContractTestSupport
import app.ritm.sensors.MetricFactory
import app.ritm.sensors.SensorConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/**
 * Synthetic coordinates only, around a made-up point in the open ocean (privacy rule: no real
 * coordinates in fixtures). 0.01 degree of latitude is about 1.11 km.
 */
class MobilityMathTest {
    private val zone = ZoneId.of("UTC")
    private val d = LocalDate.parse("2026-12-10")
    private val home = 0.0 to 0.0
    private val shop = 0.02 to 0.0 // ~2.2 km north
    private val park = 0.0 to 0.03 // ~3.3 km east

    private fun t(h: Int, m: Int = 0) = d.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private fun fix(tMs: Long, p: Pair<Double, Double>) = LocationSample(tMs, p.first, p.second, 30.0)

    /** Fixes every 15 min: home until 10:00, shop 10:00-11:00, transit, park 12:00-13:00, home. */
    private fun ordinaryDay(): List<LocationSample> = (0 until 96).map { q ->
        val tMs = t(0) + q * 15 * 60_000L
        val hour = q / 4.0
        val place = when {
            hour < 10 -> home
            hour < 11 -> shop
            hour < 12 -> (0.01 + (hour - 11) * 0.01) to (hour - 11) * 0.03 // moving
            hour < 13 -> park
            else -> home
        }
        fix(tMs, place)
    }

    @Test
    fun `home is the most frequent night location`() {
        val nights = (0 until 24).map { q -> fix(t(0) + q * 15 * 60_000L, home) } +
            listOf(fix(t(23), shop))
        val clusters = HomeEstimator.update(emptyList(), nights, zone)
        val h = HomeEstimator.home(clusters)!!
        assertEquals(0.0, h.lat, 1e-9)
        assertEquals(0.0, h.lon, 1e-9)
        // Day-time fixes are ignored.
        assertEquals(clusters, HomeEstimator.update(clusters, listOf(fix(t(14), park)), zone))
    }

    @Test
    fun `ordinary day`() {
        val homeCluster = PlaceCluster(0.0, 0.0, 20.0)
        val day = MobilityMath.day(ordinaryDay(), homeCluster, d, zone)
        assertEquals(3, day.uniquePlaces)
        assertEquals(GeoMath.distanceKm(0.0, 0.0, park.first, park.second), day.maxDistanceHomeKm!!, 1e-6)
        // 10 h + 11 h at home out of 24 h of located time.
        assertEquals(21.0 / 24.0, day.timeAtHomeRatio!!, 0.02)
        assertTrue("rog ${day.radiusOfGyrationKm}", day.radiusOfGyrationKm!! in 0.3..2.0)
    }

    @Test
    fun `staying home all day`() {
        val fixes = (0 until 96).map { fix(t(0) + it * 15 * 60_000L, home) }
        val day = MobilityMath.day(fixes, PlaceCluster(0.0, 0.0, 20.0), d, zone)
        assertEquals(1, day.uniquePlaces)
        assertEquals(1.0, day.timeAtHomeRatio!!, 1e-9)
        assertEquals(0.0, day.maxDistanceHomeKm!!, 1e-9)
        assertEquals(0.0, day.radiusOfGyrationKm!!, 1e-9)
    }

    @Test
    fun `short passes are not places`() {
        val fixes = listOf(
            fix(t(9, 0), home), fix(t(9, 5), home), fix(t(9, 12), home),
            fix(t(9, 20), shop), // 1 fix only: passing by
            fix(t(9, 30), park), fix(t(9, 35), park), // 5 min: too short
            fix(t(9, 45), home), fix(t(10, 0), home),
        )
        val places = MobilityMath.stayPoints(fixes.sortedBy { it.tMs }, 0.2, 10 * 60_000L)
        assertEquals(2, places.size) // the two home stays, merged later into one place
        assertEquals(1, MobilityMath.day(fixes, null, d, zone).uniquePlaces)
    }

    @Test
    fun `without home only home-free metrics are computed`() {
        val day = MobilityMath.day(ordinaryDay(), null, d, zone)
        assertNull(day.maxDistanceHomeKm)
        assertNull(day.timeAtHomeRatio)
        assertNotNull(day.uniquePlaces)
        assertNotNull(day.radiusOfGyrationKm)
    }

    @Test
    fun `too few fixes omit everything`() {
        val day = MobilityMath.day(ordinaryDay().take(3), PlaceCluster(0.0, 0.0, 20.0), d, zone)
        assertEquals(MobilityDay(null, null, null, null), day)
    }

    @Test
    fun `gps metrics are schema valid and carry no coordinates`() {
        val day = MobilityMath.day(ordinaryDay(), PlaceCluster(0.0, 0.0, 20.0), d, zone)
        val f = MetricFactory(SensorConfig("demo-user-001", "phone-test"))
        val rows = listOf(
            f.phone(MetricName.MAX_DISTANCE_HOME_KM, day.maxDistanceHomeKm!!, d),
            f.phone(MetricName.UNIQUE_PLACES, day.uniquePlaces!!.toDouble(), d),
            f.phone(MetricName.TIME_AT_HOME_RATIO, day.timeAtHomeRatio!!, d),
            f.phone(MetricName.RADIUS_OF_GYRATION_KM, day.radiusOfGyrationKm!!, d),
        )
        ContractTestSupport.assertSchemaValid(rows)
        rows.forEach { row ->
            val json = ContractTestSupport.toJson(row).toString()
            assertTrue(json, !json.contains("lat") && !json.contains("lon"))
        }
    }
}
