# dashboard/

**Owner:** Person 3 · **Branch:** `feat/backend`

## Purpose
Family-facing web view of one monitored person: per-source trends against the personal baseline,
the current change index and any alerts. Reads only the backend API (`docs/contract.md` section 4).

## Deliverables
- Overview: score, per-source signals, baseline status ("Building a personal baseline: 9 of 14
  days").
- Trend charts per source with the baseline band.
- Alerts list. Alert copy flags the change and recommends a consultation with a doctor; it never
  names a condition.
- Runs standalone from `docs/examples/metrics_sample.json` and `docs/examples/index_sample.json`
  (fixture mode) without a backend.
- Clear statement in the UI that Ritm flags changes and recommends a consultation; it does not
  replace a medical assessment.

## Start
TBD by Person 3 (stack to be chosen; keep it a static build served on a dev port).
