# Ritm contract

**Contract version:** 1.0.0 · **Owner:** Person 4 · **Status:** frozen for the hackathon, changes only via main

This document is the single source of truth for everything that crosses a component boundary:
the metric format, the metric catalogue, the HTTP API, the ML interface, the Android sensor
interface, data-source priority, privacy rules and the branch strategy. If code and this document
disagree, this document wins and the code is fixed.

Machine-readable parts of the contract:

| File | What it defines |
|---|---|
| [`docs/schema/metric.json`](schema/metric.json) | JSON Schema (draft 2020-12) for one metric, including per-metric source, unit, window and value range |
| [`docs/schema/index.json`](schema/index.json) | JSON Schema for the `compute_index` result |
| [`docs/examples/metrics_sample.json`](examples/metrics_sample.json) | Valid sample metrics covering every source |
| [`docs/examples/index_sample.json`](examples/index_sample.json) | Sample `compute_index` result |
| [`android/core/src/main/kotlin/app/ritm/core/contract/`](../android/core/src/main/kotlin/app/ritm/core/contract/) | Kotlin mirror: `Metric`, enums, `SensorRepository` |

---

## 1. Architecture overview

```
+----------------------------- Android phone ------------------------------+
|                                                                           |
|  android/keyboard (IME) --- hourly keyboard metrics ---+                  |
|                                                         |                 |
|  android/sensors ---------- daily gait / gps / sleep ---+--> android/app --+--+
|    (Health Connect: watch      / activity / screen      |    (queue +     |  |
|     data preferred)                                      |    upload)      |  |
|                                                                           |  |
|  Raw GPS + home location stay here. Key values never exist outside IME.   |  |
+---------------------------------------------------------------------------+  |
                                                                                |
  extension/ (Chrome, desktop typing timings only) -- hourly keyboard ----------+
                                                                                |
  simulator/ (synthetic users, phone + watch_virtual) -- fixture metrics -------+
                                                                                |
                                         POST /metrics (aggregated only)        |
                                                                                v
                                                +-------------------------------+
                                                | backend/ (FastAPI)            |
                                                |  validate -> store -> index   |
                                                |        |                      |
                                                |        v                      |
                                                |  ml.compute_index(...)        |
                                                |  (python package in ml/)      |
                                                +---------------+---------------+
                                                                |
                                     GET /users/{id}/metrics, /index, /alerts
                                                                |
                                                                v
                                                +-------------------------------+
                                                | dashboard/ (family view)      |
                                                |  trends + alerts that         |
                                                |  recommend a consultation     |
                                                +-------------------------------+
```

Data flow in one sentence: producers aggregate on-device, the backend validates every metric
against `docs/schema/metric.json` and stores it, the backend calls `ml.compute_index` on the
user's stored metrics, and the dashboard shows the trend and any alert to family members.

Ritm flags changes and recommends a consultation. It never names a condition.

---

## 2. Metric format

Every metric that crosses a boundary (device to backend, backend to dashboard, backend to ml) is a
JSON object valid against [`docs/schema/metric.json`](schema/metric.json). No additional
properties are allowed.

| Field | Type | Rules |
|---|---|---|
| `user_id` | string | Pseudonymous id, `^[A-Za-z0-9][A-Za-z0-9_.:-]{0,63}$`. Never an email, name or phone number. |
| `device_id` | string | Stable pseudonymous id of the producing device, same pattern. |
| `device_type` | enum | `phone`, `desktop`, `watch`, `watch_virtual` (`watch_virtual` = simulated watch from `simulator/`). |
| `source` | enum | `keyboard`, `gait`, `gps`, `sleep`, `activity`, `screen`. Must match the metric (see catalogue). |
| `metric` | enum | One of the catalogue names below. |
| `value` | number | Within the range the schema gives for the metric. Counts are whole numbers. |
| `unit` | enum | Must equal the catalogue unit for the metric. |
| `window` | enum | `hour` or `day`. Allowed windows per metric are in the catalogue. |
| `date` | string | `YYYY-MM-DD`, device-local calendar date. |
| `hour` | integer | 0-23, device-local hour the window starts at. **Required** when `window = hour`, **forbidden** when `window = day`. |
| `created_at` | string | ISO 8601 / RFC 3339 timestamp with offset (`Z` or `+02:00`), when the aggregate was computed. |

Cross-field rules enforced by the schema:

- `desktop` devices only send `keyboard` metrics.
- `watch` and `watch_virtual` devices only send `sleep` and `activity` metrics.
- `source`, `unit`, `window` and value range must match the metric's catalogue row.

Identity of a metric row (used for upserts): `(user_id, device_id, metric, window, date, hour)`.
Re-sending the same identity replaces the earlier value (last write wins), so producers can safely
retry uploads.

Conventions:

- Sleep metrics for `date` D describe the main sleep episode that **ends** on the morning of D.
- `sleep_onset_minutes_from_midnight` is relative to 00:00 of D and is negative before midnight
  (onset 23:30 on D-1 is `-30`).
- `night_screen_minutes` counts screen-on time between 00:00 and 05:00 on D.

Example:

```json
{
  "user_id": "demo-user-001",
  "device_id": "phone-7f3a",
  "device_type": "phone",
  "source": "keyboard",
  "metric": "flight_time_median_ms",
  "value": 182.0,
  "unit": "ms",
  "window": "hour",
  "date": "2026-12-10",
  "hour": 9,
  "created_at": "2026-12-10T10:00:04+02:00"
}
```

---

## 3. Metric catalogue

Direction says how a change relates to cognition, relative to the person's own baseline:

- `higher_better`: an increase is better; a decrease is a concerning change.
- `higher_worse`: an increase is a concerning change.
- `deviation`: a change in either direction is a concerning change (used for sleep timing and
  duration, where both too much and too little matter).

| Source | Metric | Unit | Window | Direction | Producer | Definition |
|---|---|---|---|---|---|---|
| keyboard | `hold_time_median_ms` | `ms` | hour or day | `higher_worse` (higher = worse) | android/keyboard, extension | Median key hold time (key down to key up). |
| keyboard | `flight_time_median_ms` | `ms` | hour or day | `higher_worse` (higher = worse) | android/keyboard, extension | Median time between releasing one key and pressing the next. |
| keyboard | `flight_time_iqr_ms` | `ms` | hour or day | `higher_worse` (higher = worse) | android/keyboard, extension | Interquartile range of flight times (rhythm variability). |
| keyboard | `backspace_rate` | `ratio` | hour or day | `higher_worse` (higher = worse) | android/keyboard, extension | Backspace presses / all keystrokes. |
| keyboard | `keystrokes_count` | `count` | hour or day | `higher_better` (higher = better) | android/keyboard, extension | Keystrokes in the window. Also a quality gate (see ML contract). |
| gait | `cadence_spm` | `steps_per_min` | day | `higher_better` (higher = better) | android/sensors | Median cadence during walking bouts. |
| gait | `step_interval_cv` | `ratio` | day | `higher_worse` (higher = worse) | android/sensors | Coefficient of variation (std / mean) of step intervals during walking bouts. |
| gait | `walking_minutes` | `min` | day | `higher_better` (higher = better) | android/sensors | Minutes spent in walking bouts. |
| gps | `max_distance_home_km` | `km` | day | `higher_better` (higher = better) | android/sensors | Maximum distance from the on-device home location. |
| gps | `unique_places` | `count` | day | `higher_better` (higher = better) | android/sensors | Distinct places visited (stay-point clusters). |
| gps | `time_at_home_ratio` | `ratio` | day | `higher_worse` (higher = worse) | android/sensors | Share of located time spent at home. |
| gps | `radius_of_gyration_km` | `km` | day | `higher_better` (higher = better) | android/sensors | Radius of gyration of the day's location samples. |
| sleep | `sleep_duration_min` | `min` | day | `deviation` (either way = worse) | android/sensors (watch via Health Connect preferred) | Total sleep time of the main sleep episode ending on `date`. |
| sleep | `sleep_onset_minutes_from_midnight` | `min` | day | `deviation` (either way = worse) | android/sensors (watch via Health Connect preferred) | Sleep onset relative to midnight starting `date`; negative = before midnight (23:30 -> -30). |
| sleep | `wake_minutes_from_midnight` | `min` | day | `deviation` (either way = worse) | android/sensors (watch via Health Connect preferred) | Final wake time on `date`, minutes after midnight (06:45 -> 405). |
| sleep | `sleep_regularity` | `index` | day | `higher_better` (higher = better) | android/sensors (watch via Health Connect preferred) | Sleep Regularity Index (0-100) over the 7 days ending on `date`. |
| activity | `steps` | `count` | day | `higher_better` (higher = better) | android/sensors (watch via Health Connect preferred) | Total steps. |
| activity | `active_minutes` | `min` | day | `higher_better` (higher = better) | android/sensors (watch via Health Connect preferred) | Minutes of at least moderate activity. |
| activity | `m10_activity` | `steps_per_hour` | day | `higher_better` (higher = better) | android/sensors (watch via Health Connect preferred) | M10: mean hourly steps over the most active 10 consecutive hours. |
| activity | `relative_amplitude` | `ratio` | day | `higher_better` (higher = better) | android/sensors (watch via Health Connect preferred) | (M10 - L5) / (M10 + L5); L5 = least active 5 consecutive hours. |
| screen | `night_screen_minutes` | `min` | day | `higher_worse` (higher = worse) | android/sensors | Screen-on minutes between 00:00 and 05:00 local time on `date`. |
| screen | `daily_sessions` | `count` | day | `higher_better` (higher = better) | android/sensors | Number of screen-on sessions (unlocks). |

Keyboard producers send `window = hour` (one row per metric per hour with typing). `window = day`
is allowed for keyboard metrics (for example from the simulator); all other sources are daily only.

Units: `ms` milliseconds, `min` minutes, `km` kilometres, `ratio` 0-1, `count` whole number,
`index` 0-100, `steps_per_min`, `steps_per_hour`.

---

## 4. HTTP API (backend, FastAPI)

Base URL in development: `http://localhost:8000`. All bodies are JSON (`Content-Type:
application/json`). All dates are `YYYY-MM-DD`.

### 4.1 Authentication

Simple per-user API keys, acceptable for the hackathon only.

- Every request except `GET /health` sends the header `X-API-Key: <key>`.
- Each key maps to exactly one `user_id`. The backend reads the mapping from the environment
  variable `RITM_API_KEYS`, formatted `user_id:key,user_id:key` (kept in `backend/.env`, never
  committed).
- A key may only read or write its own user's data. The dashboard (family view) uses the
  monitored user's key.
- CORS allows the dashboard dev origin and `chrome-extension://*`.

### 4.2 Error format and codes

All errors use one body shape:

```json
{
  "error": {
    "code": "validation_error",
    "message": "metrics[3]: unit must be 'ms' for metric 'hold_time_median_ms'",
    "details": [
      { "index": 3, "field": "unit", "problem": "must be 'ms' for metric 'hold_time_median_ms'" }
    ]
  }
}
```

`details` is optional and is present for validation errors.

| HTTP | `code` | When |
|---|---|---|
| 400 | `invalid_query` | Bad query parameter (unparseable date, `from` after `to`, range over 366 days). |
| 401 | `unauthorized` | `X-API-Key` missing or unknown. |
| 403 | `forbidden` | Key belongs to another user than the path `user_id` or a metric's `user_id`. |
| 404 | `not_found` | Unknown `user_id` (no API key configured for it) or unknown route. |
| 413 | `batch_too_large` | More than 1000 metrics in one `POST /metrics`. |
| 422 | `validation_error` | Body is not valid JSON, or a metric fails `docs/schema/metric.json`. The whole batch is rejected. |
| 500 | `internal_error` | Unexpected server error (including an exception inside `ml.compute_index`). |

FastAPI's default `{"detail": ...}` responses must be mapped to this shape.

### 4.3 `GET /health`

No auth. `200 {"status": "ok", "contract_version": "1.0.0"}`.

### 4.4 `POST /metrics`

Upload a batch of metrics (1 to 1000). Every metric is validated against
`docs/schema/metric.json`; the backend loads that file rather than re-declaring the rules. All
metrics in the batch must belong to the key's user. The batch is atomic: either every metric is
stored or none is. Stored with upsert on the identity given in section 2.

After a successful insert the backend recomputes the user's index (section 5) and stores a new
alert if the result has `alert = true` and the user's most recent index did not (one alert per
episode).

Request:

```http
POST /metrics
X-API-Key: rk_demo_001
Content-Type: application/json
```

```json
{
  "metrics": [
    {
      "user_id": "demo-user-001",
      "device_id": "phone-7f3a",
      "device_type": "phone",
      "source": "gps",
      "metric": "max_distance_home_km",
      "value": 6.8,
      "unit": "km",
      "window": "day",
      "date": "2026-12-10",
      "created_at": "2026-12-11T03:10:00+02:00"
    }
  ]
}
```

Response `200`:

```json
{ "accepted": 1 }
```

Errors: 401, 403 (a metric's `user_id` is not the key's user), 413, 422.

### 4.5 `GET /users/{user_id}/metrics?from=&to=`

Stored metrics for a user, ordered by `date`, `hour`, `source`, `metric`.

| Query | Required | Default | Meaning |
|---|---|---|---|
| `from` | no | `to` minus 30 days | First date, inclusive. |
| `to` | no | today (server UTC date) | Last date, inclusive. |
| `source` | no | all | Optional filter on one source. |

Request: `GET /users/demo-user-001/metrics?from=2026-12-09&to=2026-12-10` with `X-API-Key`.

Response `200`:

```json
{
  "user_id": "demo-user-001",
  "from": "2026-12-09",
  "to": "2026-12-10",
  "metrics": [
    {
      "user_id": "demo-user-001",
      "device_id": "phone-7f3a",
      "device_type": "phone",
      "source": "activity",
      "metric": "steps",
      "value": 5210,
      "unit": "count",
      "window": "day",
      "date": "2026-12-09",
      "created_at": "2026-12-10T03:05:11+02:00"
    }
  ]
}
```

An empty range returns `200` with `"metrics": []`. Errors: 400, 401, 403, 404.

### 4.6 `GET /users/{user_id}/index`

Latest change index. The backend calls `ml.compute_index` on the user's stored metrics (at least
the last 120 days) and returns its result plus three envelope fields.

Response `200`:

```json
{
  "user_id": "demo-user-001",
  "as_of_date": "2026-12-10",
  "computed_at": "2026-12-11T03:15:02Z",
  "score": -0.83,
  "signals": {
    "keyboard": -1.84,
    "gps": -1.67,
    "gait": -0.42,
    "sleep": -0.31,
    "activity": -0.88,
    "screen": 0.12
  },
  "alert": true,
  "reason": "Typing rhythm and mobility have both stayed well below this person's usual range for 23 consecutive days. We recommend a consultation with a doctor.",
  "baseline_ready": true
}
```

`as_of_date` is the latest `date` in the user's metrics. A known user with no metrics yet gets
`200` with `score 0.0`, `signals {}`, `alert false`, `baseline_ready false` and `as_of_date null`.
Errors: 401, 403, 404, 500.

### 4.7 `GET /users/{user_id}/alerts`

Stored alerts for a user, newest first. Optional query `since=YYYY-MM-DD` (alerts with
`as_of_date >= since`).

Response `200`:

```json
{
  "user_id": "demo-user-001",
  "alerts": [
    {
      "alert_id": "alr_01HZX3K9",
      "user_id": "demo-user-001",
      "created_at": "2026-12-11T03:15:02Z",
      "as_of_date": "2026-12-10",
      "score": -0.83,
      "signals": { "keyboard": -1.84, "gps": -1.67 },
      "reason": "Typing rhythm and mobility have both stayed well below this person's usual range for 23 consecutive days. We recommend a consultation with a doctor."
    }
  ]
}
```

No alerts returns `200` with `"alerts": []`. Errors: 400, 401, 403, 404.

---

## 5. ML contract

The Python package `ml` (in `ml/`, installable with `pip install -e ml`) exposes:

```python
from ml import compute_index

def compute_index(metrics: list[dict], user_id: str) -> dict:
    """Returns {"score": float, "signals": {source: z_score}, "alert": bool,
                "reason": str, "baseline_ready": bool}"""
```

- `metrics` is a list of metric dicts valid against `docs/schema/metric.json`, in any order.
  Rows whose `user_id` differs from `user_id` are ignored.
- The result is valid against [`docs/schema/index.json`](schema/index.json) and has exactly the
  five keys above.
- The function is pure: no I/O, no network, no global state between calls. It must not raise on
  valid input, including an empty list.
- Thresholds are configurable (see 5.4). The package may add an optional keyword-only
  `config=` argument; the positional signature above must keep working.

### 5.1 Daily values

1. **Source priority** (section 7): for `sleep` and `activity` metrics, if a `watch` or
   `watch_virtual` row exists for `(user, metric, date)`, phone rows for that same
   `(user, metric, date)` are dropped. Priority: `watch` > `watch_virtual` > `phone`.
2. **Hourly to daily** (keyboard): for each `(user, device, metric, date)`, a `window = day` row
   is used if present. Otherwise hourly rows are combined: `keystrokes_count` is summed; every
   other keyboard metric is the keystroke-weighted mean of its hourly values.
3. **Quality gate**: keyboard days with fewer than `min_keystrokes_per_day` keystrokes on a device
   are discarded for all keyboard metrics of that device.

### 5.2 Baseline and z-scores

- Baseline = the **first 14 days with data** for each `(user, device, metric)`: mean `mu` and
  sample standard deviation `sigma` of those daily values.
- `sigma` is floored: `sigma = max(sigma, min_std_fraction * |mu|, 1e-6)`.
- Days inside the baseline window are not scored. A `(user, device, metric)` with fewer than 14
  days has no baseline yet and is not scored.
- For each later day: `z = (x - mu) / sigma`, then sign-adjusted by direction so that
  **negative always means a concerning change**:
  - `higher_better`: `z_adj = z`
  - `higher_worse`: `z_adj = -z`
  - `deviation`: `z_adj = -|z|`
- **Source z** for a day = mean of `z_adj` over that source's scored metrics and devices that day.

### 5.3 Output

- `as_of` = the latest `date` among the user's input rows.
- `signals` = for each source with at least one scored day, its source z on the latest scored day
  (rounded to 2 decimals). Sources without a baseline are omitted.
- `score` = mean of the values in `signals` (2 decimals), `0.0` if `signals` is empty. Negative =
  below the person's own baseline.
- `baseline_ready` = `true` when at least `min_sources_for_alert` sources have at least one ready
  baseline.
- `alert` = `true` only if at least `min_sources_for_alert` (2) sources **each** have
  source z `<= z_threshold` (-1.5) on **every** calendar day of a run of at least
  `min_consecutive_days` (21) consecutive days ending at `as_of`. A day with no source z for a
  source breaks that source's run.
- `reason` = one or two plain-English sentences for family members. It follows the wording rule
  (flags changes, recommends a consultation, never names a condition). Examples:
  - baseline not ready: `"Building a personal baseline: 9 of 14 days collected."`
  - no alert: `"No sustained change across signals."`
  - alert: `"Typing rhythm and mobility have both stayed well below this person's usual range for 23 consecutive days. We recommend a consultation with a doctor."`

### 5.4 Configuration

Defaults live in the `ml` package and can be overridden with environment variables or an
optional `config=` argument.

| Name | Env var | Default |
|---|---|---|
| `baseline_days` | `RITM_BASELINE_DAYS` | 14 |
| `z_threshold` | `RITM_Z_THRESHOLD` | -1.5 |
| `min_sources_for_alert` | `RITM_MIN_SOURCES_FOR_ALERT` | 2 |
| `min_consecutive_days` | `RITM_MIN_CONSECUTIVE_DAYS` | 21 |
| `min_keystrokes_per_day` | `RITM_MIN_KEYSTROKES_PER_DAY` | 200 |
| `min_std_fraction` | `RITM_MIN_STD_FRACTION` | 0.05 |

---

## 6. Android sensor interface (Kotlin)

Lives in `android/core` (package `app.ritm.core.contract`) so that `android/sensors` (Person 2)
implements it and `android/app` (Person 1) consumes it without depending on each other.

```kotlin
interface SensorRepository {
    suspend fun getDailyMetrics(date: LocalDate): List<Metric>
}
```

Rules for implementations (`android/sensors`):

- Returns only `window = DAY` metrics of sources `GAIT`, `GPS`, `SLEEP`, `ACTIVITY`, `SCREEN`
  for the device-local `date`. Never keyboard metrics.
- A metric that cannot be computed (missing permission, no data, watch not worn) is **omitted**,
  never sent as 0 and never thrown as an exception.
- Applies the source priority of section 7 before returning.
- Idempotent: calling twice for the same date returns the same metrics (fresh `createdAt` allowed).
- Main-safe (does its own dispatching). `android/app` calls it once a day for yesterday's date.
- A `FakeSensorRepository` backed by `docs/examples/metrics_sample.json` ships alongside the real
  implementation so `android/app` can run without sensors.

`Metric` mirrors the JSON schema; see
[`Metric.kt`](../android/core/src/main/kotlin/app/ritm/core/contract/Metric.kt). JSON field names
are the snake_case names of the schema; enums serialise to their `wire` value; `date` serialises
as `YYYY-MM-DD`; `createdAt` serialises as an ISO 8601 UTC instant.

Keyboard metrics flow from `android/keyboard` to `android/app` inside Person 1's code; that path
is not part of this contract beyond producing valid `Metric` objects.

---

## 7. Source priority

- If watch data (via Health Connect) exists for `sleep` or `activity` metrics on a date, it takes
  precedence over the phone's own estimates.
- `android/sensors` applies this on-device: for each `(metric, date)` it emits the watch value
  with `device_type = watch`, and does **not** emit the phone estimate. The watch row's
  `device_id` is the watch's stable id when Health Connect exposes one, otherwise
  `<phone_device_id>-watch`.
- `ml` applies the same rule defensively (section 5.1), so a stray phone row never overrides a
  watch row.
- `device_type` always records which device the value came from. `watch_virtual` is used only by
  `simulator/`.
- Baselines are per device, so switching between watch and phone data does not mix baselines.

---

## 8. Privacy rules (MANDATORY)

1. **The keyboard and extension store or send ONLY timings and an is_backspace flag, never key values or text, not even in debug logs.**
   *Rationale:* Timing alone is enough to measure typing rhythm, so anything that could reveal what a person wrote is pure risk with no benefit.
2. **Password fields (Android password input types; web input[type=password]) are fully ignored.**
   *Rationale:* Password entry is the most sensitive typing a person does, and even its timing can leak information about the secret.
3. **Raw GPS coordinates never leave the device; only aggregated daily metrics are sent. The home location is stored on-device only.**
   *Rationale:* A location trace reveals where someone lives and whom they see, while the model only needs daily mobility summaries.
4. **Only aggregated (hourly or daily) metrics reach the backend.**
   *Rationale:* Aggregation limits what a backend breach or a curious operator could learn and keeps raw behavioural streams on the user's devices.

Implementation notes (clarifications, not exceptions):

- Rule 1: a raw keystroke event in memory is `(down_ts, up_ts, is_backspace)`. Matching a key-down
  to its key-up may use the key identity in memory for the duration of that key press only; it is
  never stored, logged, sent or put in a crash report.
- Rule 2, Android: ignore fields whose `inputType` variation is `TYPE_TEXT_VARIATION_PASSWORD`,
  `TYPE_TEXT_VARIATION_VISIBLE_PASSWORD`, `TYPE_TEXT_VARIATION_WEB_PASSWORD` or
  `TYPE_NUMBER_VARIATION_PASSWORD`. Web: ignore events whose target is (or is inside a shadow root
  of) an `input[type=password]`, including fields that switch type while focused.
- Rule 3: home location, stay points and raw samples live in app-private storage only, are
  excluded from Android backup, and are never logged.
- Rule 4: the backend rejects anything that is not a schema-valid metric, which by construction
  is an hourly or daily aggregate.

---

## 9. Branch strategy and merge order

| Branch | Owner | Folders |
|---|---|---|
| `feat/keyboard` | Person 1 | `android/app`, `android/core`, `android/keyboard`, `extension/`, Android Gradle root files in `android/` |
| `feat/sensors` | Person 2 | `android/sensors`, `simulator/` |
| `feat/backend` | Person 3 | `backend/`, `dashboard/` |
| `feat/ml` | Person 4 | `ml/` |
| `main` (direct) | Person 4 | `docs/` and the contract files in `android/core/.../contract/` |

Merge order (hours from the start of the hackathon):

0. **First hour:** Person 1 merges a small `chore/android-gradle` branch to `main` with the
   Android Gradle root (`settings.gradle.kts` including `:app`, `:core`, `:keyboard`, `:sensors`,
   wrapper, version catalog) and an empty `android/sensors/build.gradle.kts`, so Person 2 can
   build `:sensors` on `feat/sensors`. After that, Person 2 owns `android/sensors/build.gradle.kts`.
1. **~hour 8:** `feat/ml`, then `feat/backend` (the backend imports `ml`).
2. **~hour 12:** `feat/sensors`, then `feat/keyboard` (the app integrates the real sensors last).
3. **After hour 12:** only `fix/*` branches, cut from `main`, small and merged quickly.

Rules:

- Rebase on `main` before merging; never force-push `main`.
- Before merging, the component runs standalone on fixture data and every metric it emits
  validates against `docs/schema/metric.json`.
- **The contract changes only on `main`, by Person 4.** The contract is this file,
  `docs/schema/`, `docs/examples/` and `android/core/src/main/kotlin/app/ritm/core/contract/`.
  Anyone who needs a change asks Person 4; everyone else rebases afterwards.
- Every contract change bumps the version at the top of this file and adds a changelog line.

---

## 10. Changelog

| Version | Change |
|---|---|
| 1.0.0 | Initial contract (scaffold). |
