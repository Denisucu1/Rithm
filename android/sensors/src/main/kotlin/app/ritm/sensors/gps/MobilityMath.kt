package app.ritm.sensors.gps

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** A location fix. Lives only in app-private, no-backup storage; never logged or sent. */
data class LocationSample(val tMs: Long, val lat: Double, val lon: Double, val accuracyM: Double)

/** A candidate home cluster: weighted centroid of night-time fixes. On-device only. */
data class PlaceCluster(val lat: Double, val lon: Double, val weight: Double)

/** The daily GPS metrics; null = omit. */
data class MobilityDay(
    val maxDistanceHomeKm: Double?,
    val uniquePlaces: Int?,
    val timeAtHomeRatio: Double?,
    val radiusOfGyrationKm: Double?,
)

object GeoMath {
    private const val EARTH_RADIUS_KM = 6371.0088

    fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dp = p2 - p1
        val dl = Math.toRadians(lon2 - lon1)
        val a = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
        return 2 * EARTH_RADIUS_KM * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }
}

/**
 * Home = the most frequent night-time location (contract: stored on-device only). Night fixes
 * (22:00-06:00) are merged into clusters of [radiusKm]; the heaviest cluster is home.
 */
object HomeEstimator {
    const val RADIUS_KM = 0.15
    const val MIN_WEIGHT = 3.0
    private const val MAX_CLUSTERS = 10

    fun isNight(tMs: Long, zone: ZoneId): Boolean {
        val h = Instant.ofEpochMilli(tMs).atZone(zone).hour
        return h >= 22 || h < 6
    }

    fun update(clusters: List<PlaceCluster>, samples: List<LocationSample>, zone: ZoneId): List<PlaceCluster> {
        val out = clusters.toMutableList()
        for (s in samples.filter { isNight(it.tMs, zone) }) {
            val i = out.indices.minByOrNull { GeoMath.distanceKm(out[it].lat, out[it].lon, s.lat, s.lon) }
            if (i != null && GeoMath.distanceKm(out[i].lat, out[i].lon, s.lat, s.lon) <= RADIUS_KM) {
                val c = out[i]
                val w = c.weight + 1
                out[i] = PlaceCluster(c.lat + (s.lat - c.lat) / w, c.lon + (s.lon - c.lon) / w, w)
            } else {
                out += PlaceCluster(s.lat, s.lon, 1.0)
            }
        }
        return out.sortedByDescending { it.weight }.take(MAX_CLUSTERS)
    }

    fun home(clusters: List<PlaceCluster>): PlaceCluster? = clusters.maxByOrNull { it.weight }?.takeIf { it.weight >= MIN_WEIGHT }
}

/**
 * Daily mobility from one day's fixes:
 * - each fix stands for the time until the next fix (at most [maxDwellMs]);
 * - `time_at_home_ratio`: share of that located time within [HomeEstimator.RADIUS_KM] of home;
 * - `max_distance_home_km`: farthest fix from home;
 * - `radius_of_gyration_km`: time-weighted RMS distance from the day's centroid;
 * - `unique_places`: distinct stay points (fixes within [stayRadiusKm] for at least
 *   [minStayMs], i.e. stops of 10 minutes or more), merged when closer than [stayRadiusKm].
 */
object MobilityMath {
    const val MIN_SAMPLES = 6

    fun day(
        samples: List<LocationSample>,
        home: PlaceCluster?,
        date: LocalDate,
        zone: ZoneId,
        maxDwellMs: Long = 30 * 60_000L,
        stayRadiusKm: Double = 0.2,
        minStayMs: Long = 10 * 60_000L,
    ): MobilityDay {
        val dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val fixes = samples.sortedBy { it.tMs }
        if (fixes.size < MIN_SAMPLES) return MobilityDay(null, null, null, null)

        val dwell = fixes.mapIndexed { i, s ->
            val next = fixes.getOrNull(i + 1)?.tMs ?: dayEnd
            (next - s.tMs).coerceIn(0, maxDwellMs).toDouble()
        }
        val totalDwell = dwell.sum()

        // Radius of gyration in a local flat projection (km), weighted by dwell time.
        val lat0 = fixes.map { it.lat }.average()
        val kx = 111.320 * kotlin.math.cos(Math.toRadians(lat0))
        val ky = 110.574
        val xs = fixes.map { it.lon * kx }
        val ys = fixes.map { it.lat * ky }
        val rog = if (totalDwell > 0) {
            val cx = xs.indices.sumOf { xs[it] * dwell[it] } / totalDwell
            val cy = ys.indices.sumOf { ys[it] * dwell[it] } / totalDwell
            sqrt(xs.indices.sumOf { ((xs[it] - cx) * (xs[it] - cx) + (ys[it] - cy) * (ys[it] - cy)) * dwell[it] } / totalDwell)
        } else null

        val places = stayPoints(fixes, stayRadiusKm, minStayMs)
        val unique = mergePlaces(places, stayRadiusKm).size

        var maxDistance: Double? = null
        var atHome: Double? = null
        if (home != null) {
            val dist = fixes.map { GeoMath.distanceKm(home.lat, home.lon, it.lat, it.lon) }
            maxDistance = dist.max()
            if (totalDwell > 0) {
                atHome = dist.indices.filter { dist[it] <= HomeEstimator.RADIUS_KM }.sumOf { dwell[it] } / totalDwell
            }
        }
        return MobilityDay(
            maxDistanceHomeKm = maxDistance,
            uniquePlaces = unique,
            timeAtHomeRatio = atHome?.coerceIn(0.0, 1.0),
            radiusOfGyrationKm = rog,
        )
    }

    fun stayPoints(fixes: List<LocationSample>, radiusKm: Double, minStayMs: Long): List<PlaceCluster> {
        val out = mutableListOf<PlaceCluster>()
        var i = 0
        while (i < fixes.size) {
            var j = i + 1
            while (j < fixes.size && GeoMath.distanceKm(fixes[i].lat, fixes[i].lon, fixes[j].lat, fixes[j].lon) <= radiusKm) j++
            if (fixes[j - 1].tMs - fixes[i].tMs >= minStayMs) {
                val group = fixes.subList(i, j)
                out += PlaceCluster(group.map { it.lat }.average(), group.map { it.lon }.average(), group.size.toDouble())
                i = j
            } else {
                i++
            }
        }
        return out
    }

    private fun mergePlaces(points: List<PlaceCluster>, radiusKm: Double): List<PlaceCluster> {
        val merged = mutableListOf<PlaceCluster>()
        for (p in points) {
            if (merged.none { GeoMath.distanceKm(it.lat, it.lon, p.lat, p.lon) <= radiusKm }) merged += p
        }
        return merged
    }
}
