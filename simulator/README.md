# simulator/

**Owner:** Person 2 · **Branch:** `feat/sensors`

## Purpose
Generates realistic synthetic metric histories so every other component can be built and demoed
without real devices or weeks of waiting: synthetic users with a phone and a simulated watch
(`device_type = watch_virtual`).

## Deliverables
- A CLI (Python 3.11+ recommended) that generates N days of metrics for one or more users,
  covering every metric in the catalogue, with personal noise and weekly rhythm.
- Scenarios: `stable`, `single_signal_dip` (should NOT alert), `sustained_multi_signal_decline`
  (should alert after 14 baseline days + 21 days of decline), `missing_days`.
- Output to JSON files (each metric valid against `docs/schema/metric.json`) and an option to POST
  them to the backend in batches of at most 1000.
- Generated fixtures under `simulator/fixtures/` that `ml` and `backend` may use in tests.

## Start
TBD by Person 2.
