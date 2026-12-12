package app.ritm.sensors.gps

import androidx.room.withTransaction
import app.ritm.sensors.data.DailyAggregateEntity
import app.ritm.sensors.data.HomeClusterEntity
import app.ritm.sensors.data.LocationSampleEntity
import app.ritm.sensors.data.SensorDatabase
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Stores fixes on the device and turns each finished day into aggregates. When a day is
 * aggregated, its night fixes update the home clusters, the four metrics are kept, and the raw
 * fixes of that day are deleted (privacy rule 3).
 */
class MobilityStore(
    private val db: SensorDatabase,
    private val zone: ZoneId,
    private val clock: Clock = Clock.systemUTC(),
) {
    private val dao = db.mobilityDao()

    suspend fun add(sample: LocationSample) {
        val date = Instant.ofEpochMilli(sample.tMs).atZone(zone).toLocalDate().toString()
        dao.insertSample(LocationSampleEntity(sample.tMs, date, sample.lat, sample.lon, sample.accuracyM))
    }

    /** Aggregates and deletes the fixes of every day before today. */
    suspend fun aggregateFinishedDays() {
        val today = LocalDate.now(clock.withZone(zone))
        for (date in dao.pastSampleDates(today.toString())) aggregate(LocalDate.parse(date))
        // Safety net: nothing raw survives more than a few days, aggregated or not.
        dao.deleteSamplesBefore(today.minusDays(RAW_RETENTION_DAYS).atStartOfDay(zone).toInstant().toEpochMilli())
        dao.deleteAggregatesBefore(today.minusDays(AGGREGATE_RETENTION_DAYS).toString())
    }

    /** Metrics for [date]: stored aggregates for past days, a live computation for today. */
    suspend fun day(date: LocalDate): MobilityDay {
        val today = LocalDate.now(clock.withZone(zone))
        if (date >= today) return compute(date, samples(date), currentHome())
        aggregateFinishedDays()
        val rows = dao.aggregates(date.toString()).associate { it.metric to it.value }
        return MobilityDay(
            maxDistanceHomeKm = rows[MAX_DISTANCE],
            uniquePlaces = rows[UNIQUE_PLACES]?.toInt(),
            timeAtHomeRatio = rows[AT_HOME],
            radiusOfGyrationKm = rows[ROG],
        )
    }

    private suspend fun aggregate(date: LocalDate) = db.withTransaction {
        val fixes = samples(date)
        val clusters = HomeEstimator.update(
            dao.homeClusters().map { PlaceCluster(it.lat, it.lon, it.weight) },
            fixes,
            zone,
        )
        dao.clearHomeClusters()
        dao.insertHomeClusters(clusters.map { HomeClusterEntity(lat = it.lat, lon = it.lon, weight = it.weight) })

        val day = compute(date, fixes, HomeEstimator.home(clusters))
        dao.insertAggregates(
            listOfNotNull(
                day.maxDistanceHomeKm?.let { DailyAggregateEntity(date.toString(), MAX_DISTANCE, it) },
                day.uniquePlaces?.let { DailyAggregateEntity(date.toString(), UNIQUE_PLACES, it.toDouble()) },
                day.timeAtHomeRatio?.let { DailyAggregateEntity(date.toString(), AT_HOME, it) },
                day.radiusOfGyrationKm?.let { DailyAggregateEntity(date.toString(), ROG, it) },
            ),
        )
        dao.deleteSamples(date.toString())
    }

    private suspend fun currentHome(): PlaceCluster? =
        HomeEstimator.home(dao.homeClusters().map { PlaceCluster(it.lat, it.lon, it.weight) })

    private suspend fun samples(date: LocalDate) =
        dao.samples(date.toString()).map { LocationSample(it.tMs, it.lat, it.lon, it.accuracyM) }

    private fun compute(date: LocalDate, fixes: List<LocationSample>, home: PlaceCluster?) =
        MobilityMath.day(fixes, home, date, zone)

    private companion object {
        const val MAX_DISTANCE = "max_distance_home_km"
        const val UNIQUE_PLACES = "unique_places"
        const val AT_HOME = "time_at_home_ratio"
        const val ROG = "radius_of_gyration_km"
        const val RAW_RETENTION_DAYS = 3L
        const val AGGREGATE_RETENTION_DAYS = 60L
    }
}
