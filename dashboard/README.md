# dashboard/

**Owner:** Person 3 · **Branch:** `feat/backend`

Family-facing React + Vite + TypeScript + Recharts web view of one monitored person:
- Monitored user: `demo-user-001` (the preset in `src/fixtures.ts`).
- Change-index trend chart with the 14-day personal baseline period shaded and the `-1.5` alert
  threshold marked.
- Per-signal z-score lines (`keyboard`, `gait`, `gps`, `sleep`, `activity`, `screen`) with toggle
  pills.
- Alert banner (*"Sustained change detected — we recommend a consultation"*) and alert history list.
- Live data only: if the backend cannot be reached, the page says so instead of showing anything.

Ritm flags sustained changes and recommends a consultation with a doctor. It is not a medical device
and does not replace a medical assessment.

## Quick start (one-command local run)

```bash
cd dashboard && npm install && npm run dev
```

Opens on `http://localhost:5173`. By default it connects to `http://localhost:8000` (override with
`VITE_API_URL` or the Backend URL input in the header). Start the backend and load the demo data
first (see `backend/README.md`); if the backend is not running, the page shows "Backend unreachable"
and Refresh retries.

## Production build & deployment (Render / Railway / Vercel)

```bash
cd dashboard
npm run build
```

Serve the static `dashboard/dist/` output on any static host (Render Static Site, Railway, Vercel,
or Netlify) with `VITE_API_URL=https://<your-backend-domain>`.

## Summary

### What works
- Live backend integration (`GET /users/{id}/index`, `/metrics`, `/alerts`), with a visible message when the backend is unreachable.
- Change-index trend chart with the 14-day personal baseline shaded and the `-1.5` alert threshold marked.
- Interactive per-signal z-score lines (`keyboard`, `gait`, `gps`, `sleep`, `activity`, `screen`), latest signal snapshot, consultation-focused alert banner, and alert history.

### What is faked
- Nothing in the dashboard itself: it shows what the backend returns. The demo data is the synthetic 90-day fixture `ml/fixtures/sim_decline_90d.json`, loaded into the backend.

### Known limitations
- Because `GET /users/{id}/index` returns only the latest point, multi-day trend lines in Live mode are computed client-side from `GET /users/{id}/metrics` using the 14-day baseline rules from `docs/contract.md` section 5.2.
- The demo API key is embedded in `src/fixtures.ts` for hackathon convenience only.

