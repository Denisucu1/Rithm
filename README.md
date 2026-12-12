# Ritm

Ritm is a passive cognitive-monitoring Android app for older adults and the families who look
out for them. Without any tests or questionnaires, it learns a person's own baseline from
everyday signals (typing rhythm, gait, GPS mobility, sleep and activity, plus desktop typing
through a Chrome extension) and compares each new day against it. Single bad days and isolated
dips are ignored; only when several signals decline together for weeks does Ritm alert family
members. Ritm flags changes and recommends a consultation: it is not a medical device and never
names a condition. Raw text, key values and GPS traces never leave the user's devices.

## Architecture

```
  Android phone                                         Desktop
  +-------------------------------------------+         +----------------------+
  | keyboard (IME): typing timings -> hourly  |         | Chrome extension     |
  | sensors: gait, GPS, sleep, activity,      |         | typing timings only  |
  |          screen -> daily                  |         | -> hourly            |
  | Health Connect: watch data preferred      |         +----------+-----------+
  | app: queue + upload (aggregates only)     |                    |
  +---------------------+---------------------+                    |
                        |          simulator (synthetic users)     |
                        |                     |                    |
                        +----------+----------+--------------------+
                                   | POST /metrics
                                   v
                      +-----------------------------+
                      | backend (FastAPI)           |
                      | validate -> store           |
                      |        -> ml.compute_index  |----> ml (Python package)
                      +--------------+--------------+      baseline, z-scores,
                                     |                     multi-signal alert rule
                GET metrics / index / alerts
                                     v
                      +-----------------------------+
                      | dashboard (family view)     |
                      | trends + alerts             |
                      +-----------------------------+
```

## Folder ownership

| Folder | Owner | Branch | What |
|---|---|---|---|
| [`android/app`](android/app) | Person 1 | `feat/keyboard` | Android app: onboarding, permissions, upload |
| [`android/core`](android/core) | Person 1 (contract files: Person 4) | `feat/keyboard` | Shared `Metric` type and `SensorRepository` interface |
| [`android/keyboard`](android/keyboard) | Person 1 | `feat/keyboard` | Typing-rhythm keyboard (IME) |
| [`extension`](extension) | Person 1 | `feat/keyboard` | Chrome extension, desktop typing rhythm |
| [`android/sensors`](android/sensors) | Person 2 | `feat/sensors` | Gait, GPS, sleep, activity, screen metrics |
| [`simulator`](simulator) | Person 2 | `feat/sensors` | Synthetic users and metric histories |
| [`backend`](backend) | Person 3 | `feat/backend` | FastAPI API, storage, alerts |
| [`dashboard`](dashboard) | Person 3 | `feat/backend` | Family web view |
| [`ml`](ml) | Person 4 | `feat/ml` | `compute_index`: baselines, z-scores, alert rule |
| [`docs`](docs) | Person 4 | `main` | Contract, schemas, examples |

## Contract and rules

- [`docs/contract.md`](docs/contract.md): single source of truth (metric format, catalogue, API,
  ML contract, Android interface, privacy rules, branch strategy).
- [`docs/schema/metric.json`](docs/schema/metric.json) and
  [`docs/schema/index.json`](docs/schema/index.json): JSON Schemas.
- [`docs/examples/`](docs/examples): fixtures every component can run on.
- [`AGENTS.md`](AGENTS.md) / [`CLAUDE.md`](CLAUDE.md): rules for agents (ownership, privacy,
  wording, standalone components).

## Getting started

Each component runs standalone on fixtures from `docs/examples/`.

| Component | How to start |
|---|---|
| ml | `pip install -e ml` then `python -c "from ml import compute_index"` (Python 3.11+). Details: [`ml/README.md`](ml/README.md). |
| backend | TBD by Person 3. Expected: `cd backend && pip install -e ../ml -r requirements.txt && uvicorn ...` on port 8000, keys in `backend/.env`. |
| dashboard | TBD by Person 3. |
| android (app, core, keyboard, sensors) | TBD by Person 1 (Gradle root lands in the first hour). Open `android/` in Android Studio. |
| extension | TBD by Person 1. `chrome://extensions` -> Developer mode -> Load unpacked -> `extension/`. |
| simulator | TBD by Person 2. |

Validate a fixture against the schema (any machine with Python):

```bash
pip install "jsonschema[format]"
python -c "import json,jsonschema as j; s=json.load(open('docs/schema/metric.json')); [j.validate(m,s,format_checker=j.FormatChecker()) for m in json.load(open('docs/examples/metrics_sample.json'))]; print('ok')"
```
