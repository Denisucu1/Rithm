package app.ritm.sensors.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.aggregate.AggregationResultGroupedByDuration
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.request.AggregateGroupByDurationRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import app.ritm.core.contract.DeviceType
import app.ritm.sensors.activity.StepResolution
import app.ritm.sensors.activity.StepSpan
import app.ritm.sensors.permissions.SensorPermissions
import app.ritm.sensors.sleep.SleepEpisode
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Watch steps of one day, already aggregated by Health Connect (no double counting).
 * [hourly] and [perMinute] are null when the records are too coarse (see [StepResolution]).
 */
class WatchActivity(
    val deviceType: DeviceType,
    val total: Double,
    val hourly: DoubleArray?,
    val perMinute: DoubleArray?,
)

/**
 * Reads watch sleep and steps (real or simulated) from Health Connect.
 *
 * @param watchTypes the watch device types to use, in priority order. The default follows the
 * contract (a real watch wins over the virtual one); `listOf(WATCH_VIRTUAL)` is for demos with
 * simulator/ on a phone that also has a real watch.
 */
class HealthConnectSource(
    private val context: Context,
    private val zone: ZoneId,
    private val watchTypes: List<DeviceType> = listOf(DeviceType.WATCH, DeviceType.WATCH_VIRTUAL),
) {

    private val client: HealthConnectClient? by lazy {
        if (SensorPermissions.isHealthConnectAvailable(context)) HealthConnectClient.getOrCreate(context) else null
    }

    private suspend fun readyClient(): HealthConnectClient? {
        val c = client ?: return null
        val granted = c.permissionController.getGrantedPermissions()
        return if (granted.containsAll(SensorPermissions.healthConnectRequired)) c else null
    }

    /** Watch sleep episodes between [from] and [to], grouped by watch device type. */
    suspend fun sleepEpisodes(from: Instant, to: Instant): Map<DeviceType, List<SleepEpisode>> {
        val c = readyClient() ?: return emptyMap()
        val records = readAll(c, ReadRecordsRequest(SleepSessionRecord::class, TimeRangeFilter.between(from, to)))
        return records.mapNotNull { r ->
            val type = WatchOrigin.classify(r.metadata.dataOrigin.packageName, r.metadata.device?.type == Device.TYPE_PHONE)
                ?.takeIf { it in watchTypes }
                ?: return@mapNotNull null
            type to SleepEpisode(r.startTime.toEpochMilli(), r.endTime.toEpochMilli(), asleepMinutes(r))
        }.groupBy({ it.first }, { it.second })
    }

    /**
     * Watch steps for [date]: real-watch origins if any recorded steps that day, otherwise the
     * virtual watch. Null when no watch recorded steps (not worn, no watch).
     */
    suspend fun watchActivity(date: LocalDate): WatchActivity? {
        val c = readyClient() ?: return null
        val start = date.atStartOfDay(zone).toInstant()
        val end = date.plusDays(1).atStartOfDay(zone).toInstant()
        val records = readAll(c, ReadRecordsRequest(StepsRecord::class, TimeRangeFilter.between(start, end)))
        val byType = records.mapNotNull { r ->
            WatchOrigin.classify(r.metadata.dataOrigin.packageName, r.metadata.device?.type == Device.TYPE_PHONE)
                ?.takeIf { it in watchTypes }
                ?.let { it to r }
        }.groupBy({ it.first }, { it.second })
        val type = watchTypes.firstOrNull { byType[it].orEmpty().isNotEmpty() } ?: return null
        val chosen = byType.getValue(type)
        val origins = chosen.map { DataOrigin(it.metadata.dataOrigin.packageName) }.toSet()

        val hourly = buckets(c, start, end, Duration.ofHours(1), origins, 24)
        val total = hourly.sum()
        if (total <= 0.0) return null
        val spans = chosen.map { StepSpan(Duration.between(it.startTime, it.endTime).toMillis(), it.count) }
        if (!StepResolution.isIntraday(spans)) return WatchActivity(type, total, null, null)
        val perMinute = buckets(c, start, end, Duration.ofMinutes(1), origins, 1440)
        return WatchActivity(type, total, hourly, perMinute)
    }

    private suspend fun buckets(
        c: HealthConnectClient,
        start: Instant,
        end: Instant,
        slice: Duration,
        origins: Set<DataOrigin>,
        size: Int,
    ): DoubleArray {
        val groups: List<AggregationResultGroupedByDuration> = c.aggregateGroupByDuration(
            AggregateGroupByDurationRequest(
                metrics = setOf(StepsRecord.COUNT_TOTAL),
                timeRangeFilter = TimeRangeFilter.between(start, end),
                timeRangeSlicer = slice,
                dataOriginFilter = origins,
            ),
        )
        val out = DoubleArray(size)
        for (g in groups) {
            val i = (Duration.between(start, g.startTime).toMillis() / slice.toMillis()).toInt()
            if (i in 0 until size) out[i] += (g.result[StepsRecord.COUNT_TOTAL] ?: 0L).toDouble()
        }
        return out
    }

    private suspend fun <T : androidx.health.connect.client.records.Record> readAll(
        c: HealthConnectClient,
        first: ReadRecordsRequest<T>,
    ): List<T> {
        val out = mutableListOf<T>()
        var request = first
        while (true) {
            val response = c.readRecords(request)
            out += response.records
            val token = response.pageToken ?: break
            request = ReadRecordsRequest(
                recordType = first.recordType,
                timeRangeFilter = first.timeRangeFilter,
                pageToken = token,
            )
        }
        return out
    }

    private fun asleepMinutes(r: SleepSessionRecord): Double {
        val total = Duration.between(r.startTime, r.endTime).toMillis() / 60_000.0
        if (r.stages.isEmpty()) return total
        val awake = r.stages
            .filter { it.stage in AWAKE_STAGES }
            .sumOf { Duration.between(it.startTime, it.endTime).toMillis() } / 60_000.0
        return (total - awake).coerceAtLeast(0.0)
    }

    private companion object {
        val AWAKE_STAGES = setOf(
            SleepSessionRecord.STAGE_TYPE_AWAKE,
            SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED,
            SleepSessionRecord.STAGE_TYPE_OUT_OF_BED,
        )
    }
}
