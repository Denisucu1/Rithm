# Contract change request from feat/ml

**For:** Person 4 (contract owner, edits on `main` only) · **Status:** proposed, not applied

The `ml` branch does not edit `docs/`. Until these changes land on `main`, everything below is
**off by default**, so `compute_index` output stays exactly as `docs/contract.md` section 5 and
`docs/schema/index.json` define it (the backend validates against that schema).

## 1. Optional `unusual_days` in the `compute_index` result

**Why:** the brief for `feat/ml` (M4) asks for a per-user Isolation Forest exposed as an extra
`unusual_days` field. It is informational only and never sets `alert`. The contract currently
allows exactly five keys and `index.json` has `additionalProperties: false`, so the field cannot
be returned by default without breaking schema validation in `backend/`.

**Proposed change**

`docs/schema/index.json`: add an optional property (not in `required`):

```json
"unusual_days": {
  "type": "array",
  "description": "Informational only; never affects alert. Days in the last 30 that looked unusual for this person (Isolation Forest over daily z-score vectors), sorted by date.",
  "items": {
    "type": "object",
    "additionalProperties": false,
    "required": ["date", "anomaly_score"],
    "properties": {
      "date": { "type": "string", "format": "date" },
      "anomaly_score": { "type": "number", "description": "Higher = more unusual." }
    }
  }
}
```

`docs/contract.md` section 5.3: add "`unusual_days` (optional): informational list of days that
looked unusual for this person. It never sets or changes `alert`." Section 5.4: add
`include_unusual_days` (`RITM_INCLUDE_UNUSUAL_DAYS`, default `false`),
`anomaly_contamination` (0.05), `anomaly_min_days` (28), `anomaly_lookback_days` (30).

**After the change:** the backend sets `RITM_INCLUDE_UNUSUAL_DAYS=1` (or passes
`IndexConfig(include_unusual_days=True)`), and the dashboard may show the days as "unusual days"
without alert styling. No other `ml` change is needed.

**Available today without a contract change:** `ml.anomaly.unusual_days(metrics, user_id)`.

## 2. Optional per-metric weights inside a source

**Why:** the brief for `feat/ml` (M5) asks for NHANES-derived weights for the activity signal,
written to `ml/config/activity_weights.json` "so the index can optionally use them". Contract
section 5.2 defines source z as the plain mean of its metrics' z-scores.

**Proposed change**

`docs/contract.md` section 5.2, after "Source z": "Optionally, source z is a weighted mean, with
per-metric weights from a weights file (metrics not listed weigh 1; if a day's weights sum to 0,
the plain mean is used). Off by default." Section 5.4: add `metric_weights`
(`RITM_ACTIVITY_WEIGHTS`: `default` for `ml/config/activity_weights.json`, or a path; default off).

**Current suggested weights** (NHANES 2011-2012, n = 1153, see
`ml/notebooks/nhanes_activity_cognition.ipynb`): `relative_amplitude` 1.99, `m10_activity` 0.70,
`steps` 0.31, `active_minutes` 1 (no NHANES counterpart). These come from a cross-sectional
wrist-actigraph study, so I suggest keeping them **off** for the demo and showing them as
evidence, unless the team decides otherwise.

**Available today without a contract change:** `IndexConfig().with_activity_weights()`.
