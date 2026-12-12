package app.ritm.sensors.sleep

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToLong

/** One sleep episode. [asleepMinutes] excludes awake stages when they are known. */
data class SleepEpisode(val startMs: Long, val endMs: Long, val asleepMinutes: Double) {
    val inBedMinutes: Double get() = (endMs - startMs) / 60_000.0
}

/** The daily sleep metrics of docs/contract.md section 3; null = omit. */
data class SleepDay(
    val durationMin: Double,
    val onsetMinutesFromMidnight: Double,
    val wakeMinutesFromMidnight: Double,
)

object SleepMath {
    /** Main episode for date D: the longest episode that ends on D (in the morning of D, usually). */
    fun mainEpisode(episodes: List<SleepEpisode>, date: LocalDate, zone: ZoneId): SleepEpisode? =
        episodes
            .filter { Instant.ofEpochMilli(it.endMs).atZone(zone).toLocalDate() == date && it.endMs > it.startMs }
            .maxByOrNull { it.asleepMinutes }

    fun day(episode: SleepEpisode, date: LocalDate, zone: ZoneId): SleepDay {
        val midnight = date.atStartOfDay(zone).toInstant().toEpochMilli()
        return SleepDay(
            durationMin = episode.asleepMinutes.coerceIn(0.0, 1440.0),
            onsetMinutesFromMidnight = ((episode.startMs - midnight) / 60_000.0).coerceIn(-720.0, 720.0),
            wakeMinutesFromMidnight = ((episode.endMs - midnight) / 60_000.0).coerceIn(0.0, 1440.0),
        )
    }

    /**
     * Sleep Regularity Index (0-100) over the 7 days ending on [date]: the chance of being in the
     * same state (asleep or awake) at the same clock time on consecutive days, scaled as
     * 200 * p - 100 and floored at 0. Each day is the noon-to-noon window ending at noon of that
     * day. Pairs of days are used only when both days have a main episode; fewer than
     * [minPairs] usable pairs means not enough data (null).
     */
    fun sleepRegularity(
        episodes: List<SleepEpisode>,
        date: LocalDate,
        zone: ZoneId,
        minPairs: Int = 4,
        epochMinutes: Int = 5,
    ): Double? {
        val days = (6 downTo 0).map { date.minusDays(it.toLong()) }
        val hasData = days.map { mainEpisode(episodes, it, zone) != null }
        val epochs = 24 * 60 / epochMinutes
        val states = days.map { d ->
            val windowStart = d.minusDays(1).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
            BooleanArray(epochs) { i ->
                val t = windowStart + (i * epochMinutes + epochMinutes / 2) * 60_000L
                episodes.any { t >= it.startMs && t < it.endMs }
            }
        }
        var same = 0L
        var total = 0L
        for (i in 0 until days.size - 1) {
            if (!hasData[i] || !hasData[i + 1]) continue
            for (e in 0 until epochs) {
                if (states[i][e] == states[i + 1][e]) same++
                total++
            }
        }
        if (total < minPairs.toLong() * epochs) return null
        val sri = (200.0 * same / total - 100.0).coerceIn(0.0, 100.0)
        return (sri * 10).roundToLong() / 10.0
    }

    /**
     * Phone-only estimate: the longest screen-off gap in the night window [D-1 18:00, D 12:00),
     * if it lasts at least [minGapHours] and no more than [maxGapHours] (longer means the phone
     * was not in use at all, which says nothing about sleep).
     */
    fun estimateFromScreen(
        screenOn: List<LongRange>,
        date: LocalDate,
        zone: ZoneId,
        minGapHours: Double = 3.0,
        maxGapHours: Double = 16.0,
    ): SleepEpisode? {
        val from = date.minusDays(1).atTime(18, 0).atZone(zone).toInstant().toEpochMilli()
        val to = date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val inWindow = screenOn.filter { it.last >= from && it.first < to }.sortedBy { it.first }
        if (inWindow.isEmpty()) return null
        var bestStart = 0L
        var bestEnd = 0L
        var cursor = from
        for (on in inWindow) {
            if (on.first - cursor > bestEnd - bestStart) {
                bestStart = cursor
                bestEnd = on.first
            }
            cursor = maxOf(cursor, on.last + 1)
        }
        if (to - cursor > bestEnd - bestStart) {
            bestStart = cursor
            bestEnd = to
        }
        val hours = (bestEnd - bestStart) / 3_600_000.0
        if (hours < minGapHours || hours > maxGapHours) return null
        return SleepEpisode(bestStart, bestEnd, (bestEnd - bestStart) / 60_000.0)
    }
}
