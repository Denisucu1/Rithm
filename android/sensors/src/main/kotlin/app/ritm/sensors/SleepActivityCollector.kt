package app.ritm.sensors

import app.ritm.core.contract.DeviceType
import app.ritm.core.contract.Metric
import app.ritm.core.contract.MetricName
import app.ritm.sensors.activity.ActivityMath
import app.ritm.sensors.activity.StepCounterStore
import app.ritm.sensors.health.HealthConnectSource
import app.ritm.sensors.screen.ScreenEventReader
import app.ritm.sensors.screen.ScreenMath
import app.ritm.sensors.sleep.SleepEpisode
import app.ritm.sensors.sleep.SleepMath
import java.time.LocalDate
import java.time.ZoneId

/**
 * SLEEP and ACTIVITY metrics. Emits the watch rows (Health Connect) and the phone estimates
 * (screen gaps, step counter); [SensorRepositoryImpl] then keeps only the winner of each
 * (metric, date), so watch data wins when present (contract section 7).
 */
class SleepActivityCollector(
    private val health: HealthConnectSource?,
    private val screen: ScreenEventReader?,
    private val phoneSteps: StepCounterStore?,
    private val factory: MetricFactory,
    private val zone: ZoneId,
) : MetricCollector {

    override suspend fun collect(date: LocalDate): List<Metric> =
        watchSleep(date) + phoneSleep(date) + watchActivity(date) + phoneActivity(date)

    private suspend fun watchSleep(date: LocalDate): List<Metric> {
        val source = health ?: return emptyList()
        val from = date.minusDays(SRI_DAYS + 1).atTime(12, 0).atZone(zone).toInstant()
        val to = date.plusDays(1).atStartOfDay(zone).toInstant()
        val byType = source.sleepEpisodes(from, to)
        for (type in listOf(DeviceType.WATCH, DeviceType.WATCH_VIRTUAL)) {
            val rows = sleepRows(byType[type].orEmpty(), date, type)
            if (rows.isNotEmpty()) return rows
        }
        return emptyList()
    }

    private fun phoneSleep(date: LocalDate): List<Metric> {
        val reader = screen ?: return emptyList()
        val from = date.minusDays(SRI_DAYS + 1).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val to = date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val events = reader.events(from, to) ?: return emptyList()
        val on = ScreenMath.onIntervals(events, from, to)
        val episodes = (0..SRI_DAYS).mapNotNull { SleepMath.estimateFromScreen(on, date.minusDays(it), zone) }
        return sleepRows(episodes, date, DeviceType.PHONE)
    }

    private fun sleepRows(episodes: List<SleepEpisode>, date: LocalDate, type: DeviceType): List<Metric> {
        val main = SleepMath.mainEpisode(episodes, date, zone) ?: return emptyList()
        val day = SleepMath.day(main, date, zone)
        return listOfNotNull(
            factory.device(MetricName.SLEEP_DURATION_MIN, day.durationMin, date, type),
            factory.device(MetricName.SLEEP_ONSET_MINUTES_FROM_MIDNIGHT, day.onsetMinutesFromMidnight, date, type),
            factory.device(MetricName.WAKE_MINUTES_FROM_MIDNIGHT, day.wakeMinutesFromMidnight, date, type),
            SleepMath.sleepRegularity(episodes, date, zone)?.let {
                factory.device(MetricName.SLEEP_REGULARITY, it, date, type)
            },
        )
    }

    private suspend fun watchActivity(date: LocalDate): List<Metric> {
        val watch = health?.watchActivity(date) ?: return emptyList()
        val day = watch.hourly?.let { ActivityMath.fromHourly(it, watch.perMinute) }
            ?: ActivityMath.totalOnly(watch.total)
        return activityRows(day, date, watch.deviceType)
    }

    private suspend fun phoneActivity(date: LocalDate): List<Metric> {
        val hourly = phoneSteps?.hourly(date) ?: return emptyList()
        // Step-counter readings are minutes apart, so active minutes cannot be measured.
        return activityRows(ActivityMath.fromHourly(hourly, perMinute = null), date, DeviceType.PHONE)
    }

    private fun activityRows(day: app.ritm.sensors.activity.ActivityDay, date: LocalDate, type: DeviceType) =
        listOfNotNull(
            day.steps?.let { factory.device(MetricName.STEPS, it, date, type) },
            day.activeMinutes?.let { factory.device(MetricName.ACTIVE_MINUTES, it, date, type) },
            day.m10?.let { factory.device(MetricName.M10_ACTIVITY, it, date, type) },
            day.relativeAmplitude?.let { factory.device(MetricName.RELATIVE_AMPLITUDE, it, date, type) },
        )

    private companion object {
        const val SRI_DAYS = 7L
    }
}

/** SCREEN metrics: `night_screen_minutes` and `daily_sessions`. */
class ScreenCollector(
    private val screen: ScreenEventReader,
    private val factory: MetricFactory,
    private val zone: ZoneId,
) : MetricCollector {
    override suspend fun collect(date: LocalDate): List<Metric> {
        val from = date.minusDays(1).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val to = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val events = screen.events(from, to) ?: return emptyList()
        val midnight = date.atStartOfDay(zone).toInstant().toEpochMilli()
        if (events.none { it.tMs >= midnight }) return emptyList()
        val day = ScreenMath.day(events, ScreenMath.onIntervals(events, from, to), date, zone)
        return listOf(
            factory.phone(MetricName.NIGHT_SCREEN_MINUTES, day.nightScreenMinutes, date),
            factory.phone(MetricName.DAILY_SESSIONS, day.dailySessions.toDouble(), date),
        )
    }
}
