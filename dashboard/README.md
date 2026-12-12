# dashboard/

**Owner:** Person 3 · **Branch:** `feat/backend`

Family-facing React + Vite + TypeScript + Recharts web view of one monitored person:
- Monitored user selector (`demo-user-001`, `sim-user-002`, `demo-user-baseline`).
- Change-index trend chart with the 14-day personal baseline period shaded and the `-1.5` alert
  threshold marked.
- Per-signal z-score lines (`keyboard`, `gait`, `gps`, `sleep`, `activity`, `screen`) with toggle
  pills.
- Alert banner (*"Sustained change detected — we recommend a consultation"*) and alert history list.
- Automatic **Demo mode** backed by local fixtures whenever the backend API is unreachable (can also
  be toggled manually in the top bar).

Ritm flags sustained changes and recommends a consultation with a doctor. It is not a medical device
and does not replace a medical assessment.

## Quick start (one-command local run)

```bash
cd dashboard && npm install && npm run dev
```

Opens on `http://localhost:5173`. By default it connects to `http://localhost:8000` (override with
`VITE_API_URL` or the Backend URL input in the header). If the backend is not running, the dashboard
automatically switches to Demo mode so it can be demonstrated standalone.

## Production build & deployment (Render / Railway / Vercel)

```bash
cd dashboard
npm run build
```

Serve the static `dashboard/dist/` output on any static host (Render Static Site, Railway, Vercel,
or Netlify) with `VITE_API_URL=https://<your-backend-domain>`.

## Summary

### What works
- Monitored user selector, live backend integration (`GET /users/{id}/index`, `/metrics`, `/alerts`), and one-click/automatic Demo mode fallback when the backend is unreachable.
- Change-index trend chart with the 14-day personal baseline shaded and the `-1.5` alert threshold marked.
- Interactive per-signal z-score lines (`keyboard`, `gait`, `gps`, `sleep`, `activity`, `screen`), latest signal snapshot, consultation-focused alert banner, and alert history.

### What is faked
- In Demo mode (or when the backend is unreachable), `src/fixtures.ts` provides deterministic 60-day, 45-day, and 9-day synthetic histories anchored to `docs/examples/index_sample.json`.

### Known limitations
- Because `GET /users/{id}/index` returns only the latest point, multi-day trend lines in Live mode are computed client-side from `GET /users/{id}/metrics` using the 14-day baseline rules from `docs/contract.md` section 5.2.
- API keys for demo presets are embedded in `src/fixtures.ts` for hackathon convenience only.

