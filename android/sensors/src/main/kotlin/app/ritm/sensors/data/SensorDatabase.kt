package app.ritm.sensors.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import java.io.File

/** One recorded gait window (live session or background sample). No location, no identity. */
@Entity(tableName = "gait_window")
data class GaitWindowEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Device-local date of the window start, YYYY-MM-DD. */
    val date: String,
    val startMs: Long,
    val endMs: Long,
    val sampledSec: Double,
    val coverageSec: Double,
    val walkingSec: Double,
)

/** Summary of one walking bout. */
@Entity(tableName = "gait_bout")
data class GaitBoutEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String,
    val startMs: Long,
    val durationSec: Double,
    val steps: Int,
    val intervals: Int,
    val cadenceSpm: Double,
    val intervalCv: Double,
)

@Dao
interface GaitDao {
    @Insert
    suspend fun insertWindow(window: GaitWindowEntity): Long

    @Insert
    suspend fun insertBouts(bouts: List<GaitBoutEntity>)

    @Query("SELECT * FROM gait_window WHERE date = :date ORDER BY startMs")
    suspend fun windows(date: String): List<GaitWindowEntity>

    @Query("SELECT * FROM gait_bout WHERE date = :date ORDER BY startMs")
    suspend fun bouts(date: String): List<GaitBoutEntity>

    @Query("DELETE FROM gait_window WHERE startMs < :beforeMs")
    suspend fun deleteWindowsBefore(beforeMs: Long)

    @Query("DELETE FROM gait_bout WHERE startMs < :beforeMs")
    suspend fun deleteBoutsBefore(beforeMs: Long)
}

/** A cumulative step-counter reading (phone fallback for daily steps). */
@Entity(tableName = "step_counter")
data class StepCounterEntity(
    @PrimaryKey val tMs: Long,
    val cumulative: Double,
)

@Dao
interface StepCounterDao {
    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun insert(reading: StepCounterEntity)

    @Query("SELECT * FROM step_counter WHERE tMs >= :fromMs AND tMs < :toMs ORDER BY tMs")
    suspend fun between(fromMs: Long, toMs: Long): List<StepCounterEntity>

    @Query("DELETE FROM step_counter WHERE tMs < :beforeMs")
    suspend fun deleteBefore(beforeMs: Long)
}

/**
 * A raw location fix (privacy rule 3). Deleted as soon as its day is aggregated; never logged,
 * never sent, never part of a Metric.
 */
@Entity(tableName = "location_sample")
data class LocationSampleEntity(
    @PrimaryKey val tMs: Long,
    val date: String,
    val lat: Double,
    val lon: Double,
    val accuracyM: Double,
)

/** Night-time place cluster used to find home. On-device only. */
@Entity(tableName = "home_cluster")
data class HomeClusterEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val lat: Double,
    val lon: Double,
    val weight: Double,
)

/** A daily aggregate kept after the raw fixes are deleted, so repeated calls agree. */
@Entity(tableName = "daily_aggregate", primaryKeys = ["date", "metric"])
data class DailyAggregateEntity(
    val date: String,
    val metric: String,
    val value: Double,
)

@Dao
interface MobilityDao {
    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun insertSample(sample: LocationSampleEntity)

    @Query("SELECT * FROM location_sample WHERE date = :date ORDER BY tMs")
    suspend fun samples(date: String): List<LocationSampleEntity>

    @Query("SELECT DISTINCT date FROM location_sample WHERE date < :today ORDER BY date")
    suspend fun pastSampleDates(today: String): List<String>

    @Query("DELETE FROM location_sample WHERE date = :date")
    suspend fun deleteSamples(date: String)

    @Query("DELETE FROM location_sample WHERE tMs < :beforeMs")
    suspend fun deleteSamplesBefore(beforeMs: Long)

    @Query("SELECT * FROM home_cluster")
    suspend fun homeClusters(): List<HomeClusterEntity>

    @Query("DELETE FROM home_cluster")
    suspend fun clearHomeClusters()

    @Insert
    suspend fun insertHomeClusters(clusters: List<HomeClusterEntity>)

    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun insertAggregates(rows: List<DailyAggregateEntity>)

    @Query("SELECT * FROM daily_aggregate WHERE date = :date")
    suspend fun aggregates(date: String): List<DailyAggregateEntity>

    @Query("DELETE FROM daily_aggregate WHERE date < :before")
    suspend fun deleteAggregatesBefore(before: String)
}

/**
 * On-device store of android/sensors. The file lives in [Context.getNoBackupFilesDir], so it is
 * app-private and excluded from Android backup (docs/contract.md section 8, rule 3).
 */
@Database(
    entities = [
        GaitWindowEntity::class,
        GaitBoutEntity::class,
        StepCounterEntity::class,
        LocationSampleEntity::class,
        HomeClusterEntity::class,
        DailyAggregateEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
abstract class SensorDatabase : RoomDatabase() {
    abstract fun gaitDao(): GaitDao
    abstract fun stepCounterDao(): StepCounterDao
    abstract fun mobilityDao(): MobilityDao

    companion object {
        private const val FILE_NAME = "ritm_sensors.db"

        @Volatile
        private var instance: SensorDatabase? = null

        fun get(context: Context): SensorDatabase = instance ?: synchronized(this) {
            instance ?: build(context.applicationContext).also { instance = it }
        }

        private fun build(context: Context): SensorDatabase {
            val file = File(context.noBackupFilesDir, FILE_NAME)
            return Room.databaseBuilder(context, SensorDatabase::class.java, file.absolutePath)
                // Raw samples are short-lived; a schema change simply starts over.
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
        }
    }
}
