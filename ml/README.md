# ml/

**Owner:** Person 4 · **Branch:** `feat/ml`

Python package `ml`: turns a user's metrics into the change index defined in
`docs/contract.md` section 5:

```python
from ml import compute_index
compute_index(metrics, user_id)
# -> {"score": float, "signals": {source: z}, "alert": bool, "reason": str, "baseline_ready": bool}
```

Ritm flags changes against a person's own baseline and recommends a consultation. It never names
a condition.

## What works

| Piece | Module | Notes |
|---|---|---|
| Metric catalogue (source, unit, windows, direction) | `ml/catalogue.py` | Tests fail if it drifts from `docs/schema/metric.json`. |
| Daily values | `ml/daily.py` | Last write wins per identity; watch > watch_virtual > phone for sleep/activity; hourly keyboard -> daily (sum / keystroke-weighted mean); days under 200 keystrokes dropped. |
| Baseline and z-scores | `ml/baseline.py` | First 14 days with data per (user, device, metric); sigma floored at 5% of the mean; sign-adjusted so negative = concerning change. |
| Change index and alert rule | `ml/index.py` | Source z = mean over its metrics and devices; score = mean of sources. Alert only if at least 2 sources each stay at or below -1.5 on every day of a 21-day run ending at the latest date. The reason names the sources and the duration. Output validates against `docs/schema/index.json`. |
| Configuration | `ml/config.py` | `IndexConfig` with the contract defaults; `RITM_*` env overrides; or `compute_index(..., config=IndexConfig(...))`. |
| Synthetic data | `ml/simulate.py` | `python -m ml.simulate`; scenarios `healthy`, `decline`, `cold`, `new_phone`. |
| Unusual days (M4) | `ml/anomaly.py` | Per-user Isolation Forest over daily z-score vectors. Informational, **off by default** (see below). |
| NHANES analysis (M5) | `ml/nhanes.py`, `notebooks/nhanes_activity_cognition.ipynb` | Activity rhythm vs. DSST in adults 60+; suggested activity weights. |
| Onboarding profile evidence | `ml/nhanes.py`, `scripts/profile_evidence.py` | How much age, sex, height, weight and activity level explain about usual activity and sleep (backs `CONTRACT_CHANGE_REQUEST.md` section 4). |
| Activity weights | `config/activity_weights.json`, `ml/weights.py`, `scripts/write_activity_weights.py` | Optional weighted mean inside a source, **off by default**. |

`compute_index` default output is exactly the contract. Two extras are opt-in because the contract
does not allow them yet; both are proposed in [`CONTRACT_CHANGE_REQUEST.md`](CONTRACT_CHANGE_REQUEST.md):

- `IndexConfig(include_unusual_days=True)` or `RITM_INCLUDE_UNUSUAL_DAYS=1` adds
  `"unusual_days": [{"date", "anomaly_score"}]`. It never changes `alert` (tested).
  Without a contract change use `ml.anomaly.unusual_days(metrics, user_id)`.
- `IndexConfig().with_activity_weights()` or `RITM_ACTIVITY_WEIGHTS=default` weights activity
  metrics by the NHANES result (relative amplitude 1.99, M10 0.70, steps 0.31).

## How to run

Python 3.12 (3.11+ works).

```bash
cd ml
python -m venv .venv && . .venv/bin/activate
pip install -e ".[dev]"            # backend only needs: pip install -e ../ml
pytest                             # 156 tests, about 40 s
```

```bash
# Change index on the committed fixture (alerts) and on the docs example (baseline not ready)
python -c "import json; from ml import compute_index; print(compute_index(json.load(open('fixtures/sim_decline_90d.json')), 'sim-decline-001'))"
python -c "import json; from ml import compute_index; print(compute_index(json.load(open('../docs/examples/metrics_sample.json')), 'demo-user-001'))"

# Synthetic histories
python -m ml.simulate --days 90 --scenario decline --start-decline 45 --out decline.json
python -m ml.simulate --days 60 --scenario cold --keyboard-window hour --seed 3 --out cold.json
```

NHANES notebook (needs the XPT files in `ml/data/raw/`, which are git-ignored):

```bash
pip install -e ".[dev,notebook]"
jupyter nbconvert --to notebook --execute --inplace notebooks/nhanes_activity_cognition.ipynb
python scripts/write_activity_weights.py     # -> config/activity_weights.json
python scripts/profile_evidence.py           # also needs BMX_G.xpt and PAQ_G.xpt; -> data/processed/
```

## Fixtures

`fixtures/sim_decline_90d.json`: 90 days (2026-09-13 to 2026-12-11), 2430 schema-valid metrics,
user `sim-decline-001`, decline from day 45; first alert on 2026-11-27. Details and the command to
regenerate it are in [`fixtures/README.md`](fixtures/README.md). The backend takes at most 1000
metrics per `POST /metrics`, so send it in 3 batches.

## What is faked

- **All metric data is synthetic**: unit-test histories, `ml.simulate` output and the committed
  fixture. No real person, text or location is involved. Devices are `sim-phone-01`,
  `sim-desktop-01` and a simulated watch `sim-vwatch-01` (`watch_virtual`).
- Simulator realism is limited: independent day-to-day noise around weekday/weekend means with a
  personal level offset; no missing days, holidays, seasonality or correlated "bad days" outside
  the scenarios. Scenario effect sizes were chosen so `decline` alerts and the others don't.
- NHANES is real public data, but it is never committed; only aggregate results are (in the
  notebook outputs and `config/activity_weights.json`).

## Results (NHANES 2011-2012, adults 60+)

1153 participants after the inclusion steps (counts per step are in the notebook). Adjusted for
age, sex and education, relative amplitude is associated with the DSST score (+2.7 points per SD,
95% CI 1.7 to 3.7). Total activity and M10 are almost collinear (r = 0.95) and add little on their
own. Cross-validated R2 goes from 0.388 (covariates) to 0.415 with relative amplitude. The
notebook ends with caveats: wrist research actigraph rather than a phone, cross-sectional, single
cycle, test scores are not clinical assessments, association not causation, unweighted.

## Known limitations

- **Strict runs.** Per the contract, a day with no z-score for a source breaks that source's run.
  Real data with gaps (phone off, a weekend under 200 keystrokes on every device) will delay or
  reset alerts. `as_of` is the latest date over all sources, so a source whose data for that day
  has not arrived yet has a run of 0 until it does.
- **Fixed baseline.** The baseline is never updated after the first 14 days, and weekday/weekend
  differences are not modelled (they widen sigma, especially for sleep timing). An optional
  rolling baseline is proposed in `CONTRACT_CHANGE_REQUEST.md` section 3.
- **Unusual days are relative.** The Isolation Forest flags the most unusual ~5% of a person's
  days, so a stable history still gets a few flags. That is acceptable only because the signal is
  informational and off by default.
- **No range validation in `ml`.** Invalid rows (unknown metric, bad date, non-finite value) are
  skipped, but values are not checked against the schema ranges; the backend validates input.
- **Weights evidence is weak for steps and M10.** They come from one cross-sectional cycle measured
  with a wrist actigraph, which is why they are off by default.
- **Overlap with `simulator/`.** `ml.simulate` exists for ml tests and fixtures. Person 2's
  `simulator/` remains the reference simulator for the rest of the system.
- **Dependencies.** Importing `ml` needs numpy, pandas and scikit-learn; `backend/requirements.txt`
  should install `-e ../ml` (Person 3's folder, not changed here).
