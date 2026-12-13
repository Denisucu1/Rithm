# Ritm

Ritm is a passive cognitive-monitoring Android app for older adults and the families who look
out for them. It needs no tests or questionnaires. It learns a person's own usual rhythm from
everyday signals and compares each new day against it:

- typing rhythm (key timings only, never the text);
- walking (cadence and step regularity);
- mobility outside the home (GPS, kept on the phone);
- sleep and daily activity (watch via Health Connect, or estimated by the phone);
- screen use, especially at night.

Single bad days and short dips (a cold, a busy week) are ignored. Only when several signals stay
well below the person's own usual range for weeks does Ritm show a calm message on the phone and
an alert on the family dashboard. Ritm flags changes and recommends a consultation: it is not a
medical device and never names a condition.

## How it works

1. **Collect on the phone.** The Ritm keyboard measures hold and flight times and corrections,
   summarised per hour. The sensors module produces daily summaries for walking, GPS mobility,
   sleep, activity and screen use. Everything waits in an on-device queue.
2. **Upload aggregates only.** Once a day (or with "Sync now") the app posts the hourly and daily
   summaries to the backend (`POST /metrics`). Raw text, key values and GPS traces never leave
   the phone.
3. **Compare with the person's own baseline.** The backend validates each metric against the
   contract, stores it and calls `ml.compute_index`:
   - the first 14 days with data for each device and metric form the personal baseline;
   - every later day gets a z-score per signal (negative = a concerning change);
   - an alert needs at least **2 signals at or below -1.5 on every day of at least 21
     consecutive days**.
4. **Show the result.**
   - **Family:** the dashboard shows the change index, the trends per signal and the alerts.
   - **Person:** on the next sync the app shows a large, quiet notification ("Nothing urgent")
     and a short message suggesting a talk with the family doctor.

## Architecture

```
  Android phone (one APK)
  +-------------------------------------------+
  | keyboard (IME): typing timings -> hourly  |
  | sensors: gait, GPS, sleep, activity,      |
  |          screen -> daily                  |
  | Health Connect: watch data preferred      |
  | app: queue + upload (aggregates only),    |
  |      gentle messages for the person       |
  +---------------------+---------------------+
                        |          ml/fixtures (synthetic demo
                        |          history, loaded by backend/scripts)
                        |                     |
                        +----------+----------+
                                   | POST /metrics
                                   v
                      +-----------------------------+
                      | backend (FastAPI)           |
                      | validate -> store           |
                      |        -> ml.compute_index  |----> ml (Python package)
                      +--------------+--------------+      baseline, z-scores,
                                     |                     multi-signal alert rule
                GET metrics / index / alerts
                    |                                |
                    v                                v
     +-----------------------------+   +-----------------------------+
     | dashboard (family view)     |   | Android app (person)        |
     | trends + alerts             |   | calm notification + message |
     +-----------------------------+   +-----------------------------+
```

## Repository

| Folder | Owner | Branch | What |
|---|---|---|---|
| [`android/app`](android/app) | Person 1 | `feat/keyboard` | The Ritm app: onboarding and consent, sensor access, Today / Walking / Typing / Settings screens, upload queue, gentle messages |
| [`android/core`](android/core) | Person 1 (contract files: Person 4) | `feat/keyboard` | Shared `Metric` type and `SensorRepository` interface |
| [`android/keyboard`](android/keyboard) | Person 1 | `feat/keyboard` | Ritm keyboard (IME) that records typing timings only |
| [`android/sensors`](android/sensors) | Person 2 | `feat/sensors` | Gait, GPS, sleep, activity and screen metrics |
| [`backend`](backend) | Person 3 | `feat/backend` | FastAPI API, storage, alerts |
| [`dashboard`](dashboard) | Person 3 | `feat/backend` | Family web view |
| [`ml`](ml) | Person 4 | `feat/ml` | `compute_index`: baselines, z-scores, alert rule |
| [`docs`](docs) | Person 4 | `main` | Contract, schemas, examples |

## Getting started

Requirements: Python 3.11+, Node.js 18+ (Vite 6), JDK 17, the Android SDK and an Android phone or emulator
(Android 8.0+, API 26; Health Connect is built in from Android 14 and an app before that).

### 1. Backend (port 8000)

```bash
cd backend
python -m venv .venv
.venv/bin/pip install -e ../ml -r requirements.txt
.venv/bin/python -m scripts.seed                 # creates .env, demo API keys, sample data
.venv/bin/uvicorn app.main:app --host 0.0.0.0 --port 8000
```

On Windows use `.venv/Scripts/` instead of `.venv/bin/`. Demo keys: `demo-user-001` /
`rk_demo_001`. Check with `curl http://localhost:8000/health`.

### 2. Demo history (optional, for an alert)

The phone needs weeks of data before Ritm can flag anything. For a demo, load the synthetic
90-day history (decline from day 45) into the demo user:

```bash
cd backend
.venv/bin/python -m scripts.load_metrics --file ../ml/fixtures/sim_decline_90d.json \
  --user-id demo-user-001 --api-key rk_demo_001 --rewrite-user-id
```

The fixture runs from 2026-09-13 to 2026-12-11. For the alert to be current on the demo day,
shift its dates so that the last day is today before loading.

### 3. Dashboard (port 5173)

```bash
cd dashboard
npm install
npm run dev
```

Open `http://localhost:5173`. It reads `http://localhost:8000` by default (change it in the
"Backend URL" field or with `VITE_API_URL`).

### 4. Android app

```bash
cd android
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Or open `android/` in Android Studio and run the `app` configuration. On the phone:

1. **Consent and access.** Read and accept the consent screen, then allow access: activity,
   location (including in the background), Health Connect, usage access and notifications.
2. **Connection.** In **Settings > Connection (for the team)** enter:
   - backend URL: the laptop's Wi-Fi address, e.g. `http://192.168.x.x:8000`;
     `http://10.0.2.2:8000` from the emulator; `http://localhost:8000` over USB after
     `adb reverse tcp:8000 tcp:8000`;
   - user id `demo-user-001` and API key `rk_demo_001`.
3. **Keyboard.** In **Settings**, enable the Ritm keyboard and choose it as the input method.
4. **First data.** On **Today**, use "Read yesterday's data" and "Sync now".

Phone and laptop must be on the same network, and some public Wi-Fi networks block
device-to-device traffic. A phone hotspot is the most reliable option for a demo.

### Tests

```bash
cd ml && pytest                                    # ML
cd backend && .venv/bin/pytest                     # backend
cd android && ./gradlew test                       # app, core, keyboard, sensors
```

## Demo flow

1. **Typing.** Type with the Ritm keyboard (in any app, e.g. a messenger). The **Typing rhythm**
   tab shows hold time, pauses and corrections live, with timings only and never the letters.
2. **Walking.** In the **Walking** tab, press Start and walk a few steps; cadence and step
   regularity update live.
3. **Today.** The **Today** tab explains yesterday's sleep, activity, outings and phone use in
   plain words, in Romanian or English (Settings > App language).
4. **Family view.** With the demo history loaded, the dashboard shows the sustained change and
   the recommendation for a consultation.
5. **Phone message.** "Sync now" on the phone fetches the same alert. A quiet, large-print
   notification opens a short message that suggests talking to the family doctor.
6. **Preview.** **Settings > Messages on this phone > Show an example** previews that message without
   the backend.

## Privacy

- The keyboard stores and sends only timings and an is-backspace flag, never key values or text.
  Password fields are ignored.
- Raw GPS coordinates and the home location stay on the phone; only daily mobility summaries are
  sent.
- Only hourly or daily aggregates reach the backend.
- Withdrawing consent in Settings stops collection and deletes everything still waiting on the
  phone.

## Contract and rules

- [`docs/contract.md`](docs/contract.md): single source of truth (metric format, catalogue, API,
  ML contract, Android interface, privacy rules, branch strategy).
- [`docs/schema/metric.json`](docs/schema/metric.json) and
  [`docs/schema/index.json`](docs/schema/index.json): JSON Schemas.
- [`docs/examples/`](docs/examples): fixtures every component can run on.
- [`AGENTS.md`](AGENTS.md) / [`CLAUDE.md`](CLAUDE.md): rules for agents (ownership, privacy,
  wording, standalone components).

Validate a fixture against the schema:

```bash
pip install "jsonschema[format]"
python -c "import json,jsonschema as j; s=json.load(open('docs/schema/metric.json')); [j.validate(m,s,format_checker=j.FormatChecker()) for m in json.load(open('docs/examples/metrics_sample.json'))]; print('ok')"
```

---

Ritm flags sustained changes and recommends a consultation with a doctor. It is not a medical
device and does not replace a medical assessment.
