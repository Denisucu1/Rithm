package app.ritm.sensors.gait

import app.ritm.sensors.data.GaitBoutEntity
import app.ritm.sensors.data.GaitDao
import app.ritm.sensors.data.GaitWindowEntity
import java.time.Instant
import java.time.ZoneId

/** Saves recordings as window and bout summaries; raw step times are not stored. */
class GaitStore(
    private val dao: GaitDao,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val analyzer: GaitAnalyzer = GaitAnalyzer(),
) {
    /**
     * @param coverageSec seconds of the day the recording stands for; null = only its own length
     * (a live session).
     */
    suspend fun save(recording: GaitRecording, coverageSec: Double? = null) {
        val sampledSec = (recording.endMs - recording.startMs) / 1000.0
        if (sampledSec <= 0) return
        val date = Instant.ofEpochMilli(recording.startMs).atZone(zone).toLocalDate().toString()
        val bouts = analyzer.bouts(recording.stepTimesMs)
        dao.insertWindow(
            GaitWindowEntity(
                date = date,
                startMs = recording.startMs,
                endMs = recording.endMs,
                sampledSec = sampledSec,
                coverageSec = maxOf(coverageSec ?: sampledSec, sampledSec),
                walkingSec = bouts.sumOf { it.durationMs } / 1000.0,
            ),
        )
        dao.insertBouts(
            bouts.map {
                GaitBoutEntity(
                    date = date,
                    startMs = it.startMs,
                    durationSec = it.durationMs / 1000.0,
                    steps = it.steps,
                    intervals = it.intervalsMs.size,
                    cadenceSpm = it.cadenceSpm,
                    intervalCv = it.intervalCv,
                )
            },
        )
    }

    suspend fun day(date: String): GaitDay = GaitDailyAggregator.aggregate(
        dao.windows(date).map { GaitWindow(it.startMs, it.endMs, it.sampledSec, it.coverageSec, it.walkingSec) },
        dao.bouts(date).map { GaitBoutSummary(it.startMs, it.durationSec, it.steps, it.intervals, it.cadenceSpm, it.intervalCv) },
    )

    suspend fun pruneBefore(beforeMs: Long) {
        dao.deleteWindowsBefore(beforeMs)
        dao.deleteBoutsBefore(beforeMs)
    }
}
