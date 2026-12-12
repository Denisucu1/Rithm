package app.ritm.sensors

import android.content.Context
import app.ritm.core.contract.Metric
import app.ritm.core.contract.SensorRepository
import app.ritm.core.contract.Source
import app.ritm.core.contract.Window
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.Instant
import java.time.LocalDate

/**
 * [SensorRepository] backed by docs/examples/metrics_sample.json, so android/app can run
 * without sensors, permissions or a watch.
 *
 * It returns the fixture's daily GAIT, GPS, SLEEP, ACTIVITY and SCREEN rows of [userId]. If the
 * fixture has rows for the requested date they are returned as-is; otherwise the rows of the
 * fixture's latest date are returned re-dated to the requested date, so every day has data.
 * Source priority (watch wins) is applied before returning.
 */
class FakeSensorRepository(
    fixture: List<Metric>,
    private val userId: String = DEFAULT_USER_ID,
    private val clock: Clock = Clock.systemUTC(),
) : SensorRepository {

    private val rows: List<Metric> = fixture.filter {
        it.userId == userId && it.window == Window.DAY && it.source in SENSOR_SOURCES
    }

    override suspend fun getDailyMetrics(date: LocalDate): List<Metric> = withContext(Dispatchers.Default) {
        if (rows.isEmpty()) return@withContext emptyList()
        val exact = rows.filter { it.date == date }
        val picked = exact.ifEmpty {
            val template = rows.maxOf { it.date }
            rows.filter { it.date == template }
        }
        val now = Instant.now(clock)
        SourcePriority.apply(picked.map { it.copy(date = date, createdAt = now) })
    }

    companion object {
        const val DEFAULT_USER_ID = "demo-user-001"
        const val ASSET_PATH = "ritm/metrics_sample.json"

        val SENSOR_SOURCES = setOf(Source.GAIT, Source.GPS, Source.SLEEP, Source.ACTIVITY, Source.SCREEN)

        /** Loads the fixture bundled as an asset of this module. */
        fun fromAssets(context: Context, userId: String = DEFAULT_USER_ID): FakeSensorRepository {
            val json = context.assets.open(ASSET_PATH).bufferedReader().use { it.readText() }
            return FakeSensorRepository(FixtureMetrics.parse(json), userId)
        }
    }
}
