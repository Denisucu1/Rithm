# backend/

**Owner:** Person 3 · **Branch:** `feat/backend`

## Purpose
FastAPI service that receives aggregated metrics, validates them against
`docs/schema/metric.json`, stores them, calls `ml.compute_index` and serves metrics, the change
index and alerts to the dashboard. The API is specified in `docs/contract.md` section 4.

## Deliverables
- Endpoints: `GET /health`, `POST /metrics`, `GET /users/{user_id}/metrics`,
  `GET /users/{user_id}/index`, `GET /users/{user_id}/alerts`.
- Per-user API key auth via `X-API-Key`, mapping read from `RITM_API_KEYS` in `backend/.env`
  (commit only a `.env.example`).
- Validation by loading `docs/schema/metric.json` (no re-declared rules), unified error body.
- Storage (SQLite is fine) with upsert on `(user_id, device_id, metric, window, date, hour)`.
- Alert creation on index transitions to `alert = true` (one per episode).
- A seed command loading `docs/examples/metrics_sample.json`, and tests for every error code.
- Runs standalone before `feat/ml` merges by using a stub `compute_index` that returns
  `docs/examples/index_sample.json`.

## Start
TBD by Person 3 (expected: `pip install -e ../ml`, then `uvicorn` on port 8000).
