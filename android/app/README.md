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

## Status (feat/keyboard)

What works:
- Consent onboarding that lists what is and is not collected; nothing is recorded or uploaded
  before consent and a valid user id. Withdrawing consent cancels sync and deletes the queue.
- Settings: backend URL (default `http://10.0.2.2:8000`, the host machine from the emulator), API
  key, user id (validated against the schema pattern), auto-generated device id, pause switch,
  enable/choose keyboard.
- Today screen: today's and yesterday's queued metrics with their upload state, pending count,
  last sync, "Sync now" and "Collect daily signals".
- Typing rhythm screen (demo): rolling hold time, flight time, backspace rate and keystrokes over the
  last 60 s, a timing chart and a practice text field.
- Offline queue in Room keyed by the contract identity (re-queuing replaces the value).
  `Uploader` posts batches of at most 1000 with `X-API-Key`: 2xx marks sent, 4xx marks refused
  (not retried), 5xx/429/network errors are retried by WorkManager with backoff.
- `DailySyncWorker` (every 24 h, needs network): queues yesterday's sensor metrics, flushes the
  keyboard buffer, uploads.
- Tests: `./gradlew :app:testDebugUnitTest` covers the uploader against MockWebServer and the
  fake sensor rules.

What is faked:
- `FakeSensorRepository` replays the daily non-keyboard rows of
  `docs/examples/metrics_sample.json` (shipped as assets straight from `docs/examples/`) for the
  requested date, under the configured ids, with watch rows winning over phone rows. Replace it in
  `AppGraph` with the real implementation when feat/sensors merges.

Known limitations (hackathon scope):
- The API key is stored in plain app-private SharedPreferences.
- Cleartext HTTP is allowed for the development backend (`res/xml/network_security_config.xml`).
- No runtime permission requests yet (Health Connect, activity recognition, location, usage
  access) and no home-location setup; both belong with the real sensors.
- Keyboard metrics are uploaded with the daily sync or "Sync now", not as each hour ends.

## One app: sensors, walking and the virtual watch

- Daily signals come from the real `android/sensors` module (`RitmSensors`). After consent, a
  plain-words step explains and requests activity, location (including background), Health
  Connect and usage access; the same card lives in Settings. Background sampling
  (`SensorScheduler`) starts after that step.
- **Walking** tab: the live gait view from `android/sensors`.
- **Demo mode** (Settings > Presentation): daily signals come from `docs/examples/` instead of the
  sensors, under separate `-demo` device ids so they never mix with real data.
- **Open the virtual watch** (Settings > Presentation) launches a virtual watch app (package
  `app.ritm.simulator`) if one is installed; its source is no longer in this repository, so the
  button normally says it is not installed. Data from that package is read as `watch_virtual`.
- Today shows the most recent reading of each daily metric.

