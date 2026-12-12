# ml/

**Owner:** Person 4 · **Branch:** `feat/ml`

## Purpose
Python package `ml` that turns a user's metrics into the change index:
`compute_index(metrics, user_id) -> {"score", "signals", "alert", "reason", "baseline_ready"}`.
Rules (baseline, z-scores, direction, alert rule, configuration) are in `docs/contract.md`
section 5; the result schema is `docs/schema/index.json`.

## Deliverables
- `ml/__init__.py` exporting `compute_index` (signature fixed by the contract; a stub is in place).
- Hourly-to-daily keyboard aggregation, quality gate, source priority, per-device baselines,
  direction-adjusted z-scores, multi-signal alert rule, configurable thresholds.
- Pure function: no I/O, no network, deterministic.
- Tests: every output validates against `docs/schema/index.json`; scenarios from `simulator/`
  (stable, single-signal dip, sustained multi-signal decline, missing days); empty input.
- `reason` strings follow the wording rule.

## Start
```bash
pip install -e ml
python -c "import json; from ml import compute_index; print(compute_index(json.load(open('docs/examples/metrics_sample.json')), 'demo-user-001'))"
```
(Raises `NotImplementedError` until `feat/ml` merges.)
