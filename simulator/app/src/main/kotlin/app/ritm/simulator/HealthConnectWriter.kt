package app.ritm.simulator

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Writes and clears the virtual watch's sleep and steps in Health Connect. */
class HealthConnectWriter(private val context: Context, private val zone: ZoneId = ZoneId.systemDefault()) {

    val permissions: Set<String> = setOf(
        HealthPermission.getWritePermission(SleepSessionRecord::class),
        HealthPermission.getWritePermission(StepsRecord::class),
    )

    fun isAvailable(): Boolean = HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE

    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    suspend fun hasPermissions(): Boolean =
        isAvailable() && client.permissionController.getGrantedPermissions().containsAll(permissions)

    /** Replaces all simulated data with [days]. Reports progress from 0 to 1. */
    suspend fun write(days: List<SimDay>, onProgress: (Float) -> Unit) {
        clearAll()
        val records: List<Record> = days.flatMap { day -> listOf(sleepRecord(day.sleep)) + day.steps.map(::stepsRecord) }
        records.chunked(BATCH).forEachIndexed { i, batch ->
            client.insertRecords(batch)
            onProgress(((i + 1) * BATCH).coerceAtMost(records.size).toFloat() / records.size)
        }
    }

    /**
     * Deletes every sleep and steps record this app wrote. Health Connect only lets an app delete
     * its own records, so real watch data is never touched.
     */
    suspend fun clearAll() {
        val all = TimeRangeFilter.between(Instant.EPOCH, Instant.now().plus(2, ChronoUnit.DAYS))
        client.deleteRecords(StepsRecord::class, all)
        client.deleteRecords(SleepSessionRecord::class, all)
    }

    private fun sleepRecord(s: SimSleep): SleepSessionRecord {
        val stages = buildList {
            var cursor = s.start
            for ((a, b) in s.awake) {
                if (a > cursor) add(SleepSessionRecord.Stage(cursor, a, SleepSessionRecord.STAGE_TYPE_SLEEPING))
                add(SleepSessionRecord.Stage(a, b, SleepSessionRecord.STAGE_TYPE_AWAKE))
                cursor = b
            }
            if (s.end > cursor) add(SleepSessionRecord.Stage(cursor, s.end, SleepSessionRecord.STAGE_TYPE_SLEEPING))
        }
        return SleepSessionRecord(
            startTime = s.start,
            startZoneOffset = zone.rules.getOffset(s.start),
            endTime = s.end,
            endZoneOffset = zone.rules.getOffset(s.end),
            metadata = Metadata.autoRecorded(device = DEVICE),
            title = "Virtual watch",
            stages = stages,
        )
    }

    private fun stepsRecord(s: SimSteps) = StepsRecord(
        startTime = s.start,
        startZoneOffset = zone.rules.getOffset(s.start),
        endTime = s.end,
        endZoneOffset = zone.rules.getOffset(s.end),
        count = s.count,
        metadata = Metadata.autoRecorded(device = DEVICE),
    )

    private companion object {
        const val BATCH = 500
        val DEVICE = Device(type = Device.TYPE_WATCH, manufacturer = "Ritm", model = "Virtual watch")
    }
}
