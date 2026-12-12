# backend/

**Owner:** Person 3 · **Branch:** `feat/backend`

FastAPI service implementing [`docs/contract.md`](../docs/contract.md) section 4: validates every
incoming metric against [`docs/schema/metric.json`](../docs/schema/metric.json), stores aggregates
in SQLite (SQLModel), calls `ml.compute_index` via a single adapter (`app/ml_adapter.py`), and
tracks de-duplicated sustained-change alerts.

Ritm flags changes and recommends a consultation; it is not a medical device and never names a
condition.

## Quick start (one-command local run)

From the repository root:

```bash
cd backend && python -m venv .venv && .venv/Scripts/pip install -e ../ml -r requirements.txt && .venv/Scripts/python -m scripts.seed && .venv/Scripts/uvicorn app.main:app --reload --port 8000
```

On macOS / Linux replace `.venv/Scripts/` with `.venv/bin/`.

The seed step automatically creates `backend/.env` from `.env.example` (if missing), registers the
demo API keys (`demo-user-001:rk_demo_001`, `sim-user-002:rk_sim_002`), and loads
`docs/examples/metrics_sample.json`.

## Endpoints

| Method & Path | Auth | Description |
|---|---|---|
| `GET /health` | None | Returns `{"status": "ok", "contract_version": "1.0.0"}`. |
| `POST /metrics` | `X-API-Key` | Atomic batch ingest (1–1000 metrics), schema-validated against `docs/schema/metric.json`, upserted by identity, then recomputes index and stores an alert on `false -> true` transitions. |
| `GET /users/{user_id}/metrics` | `X-API-Key` | Stored metrics filtered by `from`, `to` (defaults: last 30 days, max 366 days) and optional `source`. |
| `GET /users/{user_id}/index` | `X-API-Key` | Latest change index from `ml.compute_index` (or stub fixture before `feat/ml` merges). |
| `GET /users/{user_id}/alerts` | `X-API-Key` | Stored alerts newest first, with optional `since=YYYY-MM-DD`. |

## Demo tooling (M5)

Load a synthetic metrics JSON file (JSON array or `{"metrics": [...]}`) from `simulator/` or `ml/`:

```bash
# Via HTTP POST /metrics (chunked in batches of 1000)
python -m scripts.load_metrics --file ../docs/examples/metrics_sample.json --user-id demo-user-001 --api-key rk_demo_001

# Directly into SQLite without starting uvicorn
python -m scripts.load_metrics --file ../docs/examples/metrics_sample.json --user-id demo-user-001 --direct

# Optional: remap all rows in a synthetic file to a demo user
python -m scripts.load_metrics --file path/to/synthetic.json --user-id demo-user-001 --rewrite-user-id
```

## ML integration (`app/ml_adapter.py`)

`compute_user_index` calls `ml.compute_index(metrics, user_id)`. While `feat/ml` is still unmerged
(`NotImplementedError`), `RITM_ML_MODE=auto` automatically serves `docs/examples/index_sample.json`.
Once `feat/ml` merges into `main`, the real `ml.compute_index` is used automatically with no code
changes. Set `RITM_ML_MODE=stub` to force fixture output or `RITM_ML_MODE=ml` to require the real
package.

## Optional email alerts

Set `RITM_EMAIL_ALERTS_ENABLED=true` and configure `RITM_SMTP_HOST`, `RITM_SMTP_PORT`,
`RITM_SMTP_USER`, `RITM_SMTP_PASSWORD`, `RITM_ALERT_FROM_EMAIL`, and `RITM_ALERT_TO_EMAIL` in
`backend/.env`.

## Tests

```bash
cd backend
pytest -v
```

Covers `GET /health`, valid/invalid `POST /metrics` batches, atomicity, upserts, alert episode
de-duplication, and every contract error code (`400`, `401`, `403`, `404`, `413`, `422`, `500`).

## Deployment notes (Render / Railway)

Both Render and Railway can deploy `backend/` directly from the repository root (so `../docs` and
`../ml` remain accessible):

- **Root Directory:** repository root (`.`)
- **Build Command:**
  ```bash
  pip install -e ./ml -r ./backend/requirements.txt
  ```
- **Start Command:**
  ```bash
  uvicorn app.main:app --app-dir backend --host 0.0.0.0 --port $PORT
  ```
- **Required Environment Variables:**
  - `RITM_API_KEYS=demo-user-001:rk_demo_001,sim-user-002:rk_sim_002`
  - `RITM_CORS_ORIGINS=https://<your-dashboard-domain>`
  - `RITM_DB_URL=sqlite:////var/data/ritm.db` (attach a persistent disk on Render/Railway, or omit
    for an ephemeral hackathon demo DB)
  - `RITM_ML_MODE=auto`
- **Health Check Path:** `/health`

## Summary

### What works
- Full HTTP contract (`GET /health`, `POST /metrics`, `GET /users/{user_id}/metrics`, `GET /users/{user_id}/index`, `GET /users/{user_id}/alerts`) with unified error responses (`400`, `401`, `403`, `404`, `413`, `422`, `500`).
- Atomic batch ingestion validated directly against `docs/schema/metric.json` with idempotent SQLite upserts.
- Per-episode alert de-duplication (`false -> true` transitions only) and optional SMTP email notifications.
- Seed script (`scripts/seed.py`), synthetic JSON loader CLI (`scripts/load_metrics.py`), and 10 passing `pytest` tests.

### What is faked
- Until `feat/ml` merges into `main`, `app/ml_adapter.py` catches `NotImplementedError` from `ml.compute_index` and returns `docs/examples/index_sample.json` (`RITM_ML_MODE=auto`). Once `feat/ml` merges, the real `ml.compute_index` runs automatically with zero code changes.

### Known limitations
- Per-user static API keys in `RITM_API_KEYS` are intended for the hackathon only (no OAuth/JWT or key rotation).
- SQLite is single-node; production deployments at scale would swap `RITM_DB_URL` to PostgreSQL.
- Email alerts use synchronous `smtplib` behind `RITM_EMAIL_ALERTS_ENABLED=false` by default.

