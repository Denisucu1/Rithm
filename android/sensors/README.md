# android/sensors

**Owner:** Person 2 · **Branch:** `feat/sensors`

## Purpose
Passive sensing on the phone. Implements `app.ritm.core.contract.SensorRepository`, returning daily
metrics for the `gait`, `gps`, `sleep`, `activity` and `screen` sources (see the catalogue in
`docs/contract.md` section 3). Ritm flags changes and recommends a consultation; this module only
produces daily aggregates.

## Summary

### What works
| Milestone | What | Where |
|---|---|---|
| M1 | `:sensors` library module; `SensorRepositoryImpl`; `FakeSensorRepository` on `docs/examples/metrics_sample.json`; permission helper (activity recognition, foreground + background location, usage access, Health Connect) with a Compose requester and the Health Connect rationale screen | `SensorRepositoryImpl.kt`, `FakeSensorRepository.kt`, `permissions/` |
| M2 | Step detection from the accelerometer (step detector, then step counter as fallbacks); walking bouts; daily `cadence_spm`, `step_interval_cv`, `walking_minutes`; exported **Gait live** Compose screen | `gait/` |
| M3 | Health Connect `SleepSessionRecord` and `StepsRecord` (steps aggregated per hour and per minute, watch origins only, so nothing is double counted); origin mapped to `watch` or `watch_virtual`; phone fallback: steps from step-counter readings, sleep from the longest night screen-off gap, `night_screen_minutes`, `daily_sessions`; source priority (watch wins) | `health/`, `sleep/`, `activity/`, `screen/`, `SleepActivityCollector.kt`, `SourcePriority.kt` |
| M4 | Low-power location sampling (balanced power, every 15 min); home = most frequent night-time cluster, on-device only; daily `max_distance_home_km`, `unique_places` (stops of 10 min or more), `time_at_home_ratio`, `radius_of_gyration_km`; raw fixes deleted once their day is aggregated | `gps/` |

All 17 non-keyboard metrics of the catalogue are produced (`active_minutes` only from a watch, see the
limitations below). 47 unit tests cover every computation on synthetic signals, and every metric
the tests emit is validated against `docs/schema/metric.json`.

### How to run
The Android Gradle root in `android/` belongs to Person 1 and is not on `main` yet, so this folder
has its own standalone build. It compiles the frozen contract files of `android/core` in place,
read-only, and writes nothing outside `android/sensors/`.

```bash
cd android/sensors/standalone
./gradlew :sensors:testDebugUnitTest      # unit tests
./gradlew :sensors:assembleDebug          # build the AAR
```

Requirements: JDK 17+ and the Android SDK (platform 37.2) with `sdk.dir` in
`android/sensors/standalone/local.properties` (not committed).

To try it on a phone before android/app exists, install the test app **Ritm sensors demo**
(`./gradlew :demo:installDebug`). Its tabs: Gait live, Setup (permissions, background sampling)
and Daily metrics (real sensors for any day, stepped with Previous day / Next day, or the fake
repository). It is a test harness only, not part of the product.

### Using it from android/app (Person 1)
```kotlin
// Real sensors (pseudonymous ids come from the app; never personal data).
val repo: SensorRepository = RitmSensors.repository(context, SensorConfig(userId, phoneDeviceId))
// Without sensors: the contract fixture, re-dated to the requested day.
val fake: SensorRepository = FakeSensorRepository.fromAssets(context)

SensorScheduler.schedule(context)          // once, after onboarding: gait + location sampling
val requester = rememberSensorPermissionRequester { status -> /* ... */ }
requester.requestAll()                     // runtime permissions in the order Android requires
startActivity(SensorPermissions.usageAccessSettingsIntent()) // screen metrics need usage access

GaitLiveScreen()                           // the "Gait live" demo screen; add a navigation entry
```

`SensorConfig(..., virtualWatchOnly = true)` reads only a virtual watch (package
`app.ritm.simulator`, no longer in this repository). The default follows the contract: a real
watch wins.

The library manifest already declares its permissions, the Health Connect rationale activity and
the Android 14 permission-usage alias; they merge into the app.

Integration notes for the Gradle root:
- `:sensors` applies `com.android.library`, `org.jetbrains.kotlin.plugin.compose` and
  `com.google.devtools.ksp` (Room) **without versions**; the root must put them on the classpath.
  The standalone build uses AGP 9.5.3, Kotlin 2.5.0, KSP 2.3.15 and Gradle 9.9.4.
- Recent Compose and AndroidX libraries require `compileSdk` 37 (`release(37) { minorApiLevel = 2 }`).
- `:sensors` depends on `project(":core")` and only uses the contract types.

### What is faked
- `FakeSensorRepository` serves the daily rows of `docs/examples/metrics_sample.json`; for any
  other date it re-dates the fixture's latest day.
- Unit tests use synthetic accelerometer signals, synthetic screen events and synthetic
  coordinates around a made-up point in the ocean (no real data).
- Records written to Health Connect by the package `app.ritm.simulator` (a virtual watch, no
  longer in this repository) are read as `watch_virtual`.

### Known limitations
- Tested on one phone (Samsung, Android 17) with a Galaxy Watch through Samsung Health and with
  the virtual watch; other phones and watch apps may store data differently.
- Health Connect serves only data from up to 30 days before the first grant unless the optional
  `READ_HEALTH_DATA_HISTORY` permission is granted; with it, the watch's whole history is read.
- Android 9+ does not deliver sensor events to apps in the background. The 15-minute gait and
  step-counter sampling then records nothing, and daily gait metrics come from Gait live sessions
  (or from a foreground service the app could add). Steps on a phone without a watch need step
  counter readings that cover the day, otherwise they are omitted.
- `walking_minutes` from background sampling is an estimate (60 s sampled per 15 min, scaled up)
  and needs at least one hour of coverage.
- When a watch app stores steps in long blocks (seen on a phone with Samsung Health: one block
  for the whole day), only `steps` is produced; `active_minutes`, `m10_activity` and
  `relative_amplitude` are omitted because hours and minutes cannot be told apart.
- `active_minutes` is only produced from a watch: step-counter readings are minutes apart, so
  minutes at 100+ steps/min cannot be measured on a phone alone.
- Phone sleep is the longest night screen-off gap (3 to 16 h). It cannot tell lying awake from
  sleeping.
- With a fix every 15 minutes, stops shorter than about 15 minutes can be missed.
- Health Connect exposes no stable watch id, so watch rows use `<phone_device_id>-watch` (contract
  section 7) and the virtual watch uses `<phone_device_id>-vwatch`.
- The Room database starts over on a schema change (raw data is short-lived by design).

## Privacy (mandatory)
Raw GPS coordinates and the home location never leave the device and are never logged. They live
in a Room database in the app's no-backup directory (excluded from Android backup), raw fixes are
deleted as soon as their day is aggregated and never kept longer than 3 days. Only aggregated daily
metrics are returned. Screen events are read as types and times only, without app names.
