package app.ritm.app.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Upload state of a queued metric. */
object UploadState {
    const val PENDING = 0
    const val SENT = 1
    /** The backend refused it with a non-retryable error (401/403/413/422); kept for the UI. */
    const val REJECTED = 2
}

/**
 * One metric in the offline queue. Keyed by the contract's upsert identity, so re-queuing the same
 * (user, device, metric, window, date, hour) replaces the older value and resets it to PENDING.
 * [json] is the schema-valid wire object; it holds only aggregates, never text or coordinates.
 */
@Entity(tableName = "queued_metric")
data class QueuedMetric(
    @PrimaryKey val identity: String,
    val json: String,
    val date: String,
    val hour: Int?,
    val source: String,
    val metric: String,
    val value: Double,
    val state: Int,
    val updatedAtMs: Long,
)

@Dao
interface QueuedMetricDao {
    @Upsert
    suspend fun upsert(rows: List<QueuedMetric>)

    @Query("SELECT * FROM queued_metric WHERE state = 0 ORDER BY updatedAtMs LIMIT :limit")
    suspend fun pending(limit: Int): List<QueuedMetric>

    @Query("UPDATE queued_metric SET state = :state WHERE identity IN (:identities) AND updatedAtMs <= :notAfterMs")
    suspend fun setState(identities: List<String>, state: Int, notAfterMs: Long)

    @Query("SELECT COUNT(*) FROM queued_metric WHERE state = 0")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT * FROM queued_metric WHERE date = :date ORDER BY source, metric, hour")
    fun observeForDate(date: String): Flow<List<QueuedMetric>>

    @Query("DELETE FROM queued_metric")
    suspend fun clear()
}

@Database(entities = [QueuedMetric::class], version = 1, exportSchema = false)
abstract class RitmDatabase : RoomDatabase() {
    abstract fun queuedMetricDao(): QueuedMetricDao
}
