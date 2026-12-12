# android/sensors

**Owner:** Person 2 · **Branch:** `feat/sensors`

## Purpose
Passive sensing on the phone. Implements `app.ritm.core.contract.SensorRepository`, returning daily
metrics for the `gait`, `gps`, `sleep`, `activity` and `screen` sources (see the catalogue in
`docs/contract.md` section 3).

## Deliverables
- `SensorRepositoryImpl`:
  - gait: `cadence_spm`, `step_interval_cv`, `walking_minutes` (accelerometer walking bouts).
  - gps: `max_distance_home_km`, `unique_places`, `time_at_home_ratio`, `radius_of_gyration_km`
    computed on-device from location samples and the on-device home location.
  - sleep: from Health Connect (watch) when available, otherwise a phone estimate.
  - activity: `steps`, `active_minutes`, `m10_activity`, `relative_amplitude` (Health Connect
    watch data preferred).
  - screen: `night_screen_minutes`, `daily_sessions`.
- Source priority (contract section 7): watch data wins; emit only the watch row, with
  `device_type = watch`.
- `FakeSensorRepository` returning the daily rows of `docs/examples/metrics_sample.json`, so
  `android/app` runs without sensors.
- Unit tests for each metric computation on synthetic inputs.

## Privacy (mandatory)
Raw GPS coordinates and the home location never leave the device, are never logged and are
excluded from Android backup. Only aggregated daily metrics are returned.
