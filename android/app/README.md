# android/app

**Owner:** Person 1 · **Branch:** `feat/keyboard`

## Purpose
The Android application module: onboarding, permissions, settings and the upload pipeline. It
collects hourly keyboard metrics from `android/keyboard` and daily metrics from a
`SensorRepository` (`android/sensors`), queues them and sends them to `POST /metrics`.

## Deliverables
- Onboarding: consent screen, permission requests (Health Connect, activity recognition, location,
  usage access), keyboard enablement, API key entry.
- Home location setup, stored on-device only (privacy rule 3).
- Upload worker (WorkManager): batches of at most 1000 metrics, retries with upsert-safe resends.
- Daily job calling `SensorRepository.getDailyMetrics(yesterday)`.
- Minimal status screen (last upload, signals collected today). Wording: "flags changes and
  recommends a consultation".
- Runs standalone with `FakeSensorRepository` (fixture: `docs/examples/metrics_sample.json`) and a
  configurable backend URL.

## Must not
- Upload anything that is not a schema-valid metric (`docs/schema/metric.json`).
- Log or upload raw coordinates, key values or text.
