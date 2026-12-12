# android/core

**Owner:** Person 1 · **Branch:** `feat/keyboard` · **Contract files:** Person 4, on `main` only

## Purpose
Shared Kotlin types used by every Android module. No Android UI, no sensors.

## Contents
- `src/main/kotlin/app/ritm/core/contract/Metric.kt`: `Metric` data class and enums
  (`DeviceType`, `Source`, `Window`, `Direction`, `MetricName`) mirroring
  `docs/schema/metric.json`. **Contract file.**
- `src/main/kotlin/app/ritm/core/contract/SensorRepository.kt`: the interface
  `android/sensors` implements and `android/app` consumes. **Contract file.**

## Deliverables (Person 1)
- `build.gradle.kts` for a plain Kotlin/Android library module.
- JSON serialisation of `Metric` to the schema's snake_case format (outside `contract/`).
- A unit test that serialises a `Metric` for each `MetricName` and validates it against the schema
  rules, plus one that round-trips `docs/examples/metrics_sample.json`.

Anything inside `contract/` changes only on `main`, by Person 4.

## Status (feat/keyboard)

- `build.gradle.kts`: Android library, exposes kotlinx.serialization.
- `app.ritm.core.json.MetricJson`: `Metric` <-> snake_case JSON of the schema (counts written as
  whole numbers, `created_at` as a UTC instant, offsets accepted on input, unknown fields rejected),
  plus `Metric.identityKey()` (the upsert identity).
- Tests: every `MetricName` serialises to an object that validates against
  `docs/schema/metric.json` (networknt validator, formats asserted), and
  `docs/examples/metrics_sample.json` round-trips. Run: `./gradlew :core:testDebugUnitTest`.
