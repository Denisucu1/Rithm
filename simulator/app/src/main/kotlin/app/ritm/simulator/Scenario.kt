package app.ritm.simulator

import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToLong
import kotlin.random.Random

/** Scenarios of the virtual watch. Each one is deterministic (fixed seed). */
enum class Scenario(val label: String, val description: String, val seed: Int) {
    HEALTHY_90(
        "Healthy 90 days",
        "Stable sleep and activity with everyday noise and a weekend rhythm.",
        11,
    ),
    SLOW_DECLINE_45(
        "Slow decline from day 45",
        "From day 45 steps, walks and cadence fall slowly; sleep gets longer, later and less regular.",
        23,
    ),
    BAD_WEEK_THEN_RECOVERY(
        "One bad week (cold) then recovery",
        "Days 50-56: far fewer steps and longer, broken sleep; back to normal within a few days.",
        37,
    ),
}

/** One sleep session; [awake] spans lie inside it. */
data class SimSleep(val start: Instant, val end: Instant, val awake: List<Pair<Instant, Instant>>)

/** One step record. Records of a day never overlap, so totals are never double counted. */
data class SimSteps(val start: Instant, val end: Instant, val count: Long)

/** One simulated day: the night that ends on [date] and the steps taken on [date]. */
data class SimDay(val date: LocalDate, val sleep: SimSleep, val steps: List<SimSteps>) {
    val totalSteps: Long get() = steps.sumOf { it.count }
    val sleepHours: Double
        get() = (Duration.between(sleep.start, sleep.end).toMinutes() -
            sleep.awake.sumOf { Duration.between(it.first, it.second).toMinutes() }) / 60.0
}

/**
 * Generates [DAYS] days of watch data ending on `endDate`. Day 1 is the earliest day.
 * Steps are written in 5-minute records: walks at a steady cadence (so they count as active
 * minutes), light background steps while awake, and a few steps at each night-time awakening.
 */
object ScenarioGenerator {
    const val DAYS = 90
    private const val SLOT_MIN = 5

    fun generate(scenario: Scenario, endDate: LocalDate, zone: ZoneId, days: Int = DAYS): List<SimDay> {
        val rnd = Random(scenario.seed)
        val dates = (days - 1 downTo 0).map { endDate.minusDays(it.toLong()) }
        // Night n ends on dates[n]; one extra onset for the evening after the last day.
        val nights = dates.mapIndexed { i, date -> night(scenario, i + 1, date, zone, rnd) }
        val nextOnset = nights.last().start.plus(Duration.ofDays(1))
        return dates.mapIndexed { i, date ->
            val wake = nights[i].end
            val bedtime = if (i + 1 < nights.size) nights[i + 1].start else nextOnset
            val night = nightSteps(nights[i], rnd)
            SimDay(date, nights[i], night + steps(scenario, i + 1, date, wake, bedtime, rnd))
        }
    }

    /** 1.0 = usual activity; lower = less activity. */
    fun activityFactor(scenario: Scenario, day: Int): Double = when (scenario) {
        Scenario.HEALTHY_90 -> 1.0
        Scenario.SLOW_DECLINE_45 -> if (day < 45) 1.0 else 1.0 - 0.5 * (day - 45) / (DAYS - 45.0)
        Scenario.BAD_WEEK_THEN_RECOVERY -> when (day) {
            in 50..56 -> 0.4
            57 -> 0.6
            58 -> 0.75
            59 -> 0.9
            else -> 1.0
        }
    }

    /** 0 = usual sleep; 1 = fully changed. */
    private fun sleepChange(scenario: Scenario, day: Int): Double = when (scenario) {
        Scenario.HEALTHY_90 -> 0.0
        Scenario.SLOW_DECLINE_45 -> if (day < 45) 0.0 else (day - 45) / (DAYS - 45.0)
        Scenario.BAD_WEEK_THEN_RECOVERY -> when (day) {
            in 50..56 -> 1.0
            57 -> 0.5
            else -> 0.0
        }
    }

    private fun night(scenario: Scenario, day: Int, date: LocalDate, zone: ZoneId, rnd: Random): SimSleep {
        val change = sleepChange(scenario, day)
        val weekend = date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY
        val noise = 20.0 + if (scenario == Scenario.SLOW_DECLINE_45) 70.0 * change else 15.0 * change
        val onsetShift = if (scenario == Scenario.BAD_WEEK_THEN_RECOVERY) -30.0 * change else 50.0 * change
        val wakeShift = if (scenario == Scenario.BAD_WEEK_THEN_RECOVERY) 70.0 * change else 100.0 * change
        // Minutes from midnight of `date`: onset around 23:00 the evening before, wake around 07:00.
        val onset = -60.0 + (if (weekend) 30.0 else 0.0) + onsetShift + gauss(rnd) * noise
        val wake = 420.0 + (if (weekend) 60.0 else 0.0) + wakeShift + gauss(rnd) * noise
        val midnight = date.atStartOfDay(zone).toInstant()
        val start = midnight.plus(minutes(onset))
        // Between 4 h and 12 h in bed.
        val end = midnight.plus(minutes(wake.coerceIn(onset + 240, onset + 720)))
        val wakeUps = (rnd.nextDouble() * (1.5 + 2 * change)).toInt()
        val total = Duration.between(start, end).toMinutes()
        val awake = (0 until wakeUps).map {
            val at = start.plus(Duration.ofMinutes(60 + rnd.nextLong(maxOf(1, total - 120))))
            at to at.plus(Duration.ofMinutes(5 + rnd.nextLong(10 + (15 * change).toLong())))
        }.sortedBy { it.first }.fold(mutableListOf<Pair<Instant, Instant>>()) { acc, span ->
            if (acc.isEmpty() || span.first > acc.last().second) acc += span
            acc
        }
        return SimSleep(start, end, awake)
    }

    private fun steps(
        scenario: Scenario,
        day: Int,
        date: LocalDate,
        wake: Instant,
        bedtime: Instant,
        rnd: Random,
    ): List<SimSteps> {
        val factor = activityFactor(scenario, day)
        val weekend = date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY
        val zoneStart = wake.truncatedToSlot()
        val slots = (Duration.between(zoneStart, bedtime).toMinutes() / SLOT_MIN).toInt().coerceAtLeast(0)
        val counts = LongArray(slots)

        // Light background steps while awake.
        for (s in 0 until slots) {
            if (rnd.nextDouble() < 0.55) counts[s] = (rnd.nextDouble() * 32 * factor).roundToLong()
        }
        // Walks: steady cadence, so each 5-minute record averages >= 100 steps/min when healthy.
        val walks = ((if (weekend) 3.4 else 2.6) * factor + rnd.nextDouble()).toInt()
        val cadence = 108.0 - 14.0 * (1 - factor)
        repeat(walks) {
            val length = ((2 + rnd.nextInt(5)) * factor).toInt().coerceAtLeast(1) // 5-min slots
            if (slots <= length + 2) return@repeat
            val at = 2 + rnd.nextInt(slots - length - 2)
            for (s in at until at + length) {
                counts[s] = ((cadence + gauss(rnd) * 3) * SLOT_MIN).roundToLong()
            }
        }
        return counts.indices.filter { counts[it] > 0 }.map { s ->
            val start = zoneStart.plus(Duration.ofMinutes((s * SLOT_MIN).toLong()))
            SimSteps(start, start.plus(Duration.ofMinutes(SLOT_MIN.toLong())), counts[s])
        }
    }

    /**
     * A few steps at the start of each night-time awakening (a trip to the bathroom), so the
     * least active hours are not exactly zero and relative amplitude stays realistic.
     */
    private fun nightSteps(night: SimSleep, rnd: Random): List<SimSteps> = night.awake.map { (from, _) ->
        SimSteps(from, from.plus(Duration.ofMinutes(SLOT_MIN.toLong())), 15L + rnd.nextLong(50))
    }

    private fun Instant.truncatedToSlot(): Instant {
        val slotMs = SLOT_MIN * 60_000L
        return Instant.ofEpochMilli((toEpochMilli() + slotMs - 1) / slotMs * slotMs)
    }

    private fun minutes(m: Double): Duration = Duration.ofSeconds((m * 60).roundToLong())

    private fun gauss(rnd: Random): Double {
        // Box-Muller.
        val u1 = rnd.nextDouble().coerceAtLeast(1e-12)
        val u2 = rnd.nextDouble()
        return kotlin.math.sqrt(-2 * kotlin.math.ln(u1)) * kotlin.math.cos(2 * Math.PI * u2)
    }
}
