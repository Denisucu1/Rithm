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

## 3. Optional rolling baseline

**Why:** contract section 5.2 fixes each `(user, device, metric)` baseline to its first 14 days
with data, and that baseline never changes. Over months, ordinary drift (seasons, a new routine,
a new job, normal ageing) moves a person away from those 14 days. A drift of about 1.5 sigma in
the concerning direction would then raise an alert on its own, and an unusual start-up fortnight
(for example, recovering from flu when the app was installed) keeps distorting every later score.

The risk on the other side is the reason Ritm exists: a slow decline is exactly what a naive
rolling baseline learns as "normal" and never flags. The proposal therefore lets the baseline
follow the person, with three safeguards against absorbing a decline.

**Proposed rule** (per `(user, device, metric)`; nothing changes in the first 14 days)

1. **Start-up is unchanged.** The first `baseline_days` (14) days with data form the *initial
   baseline* (`mu0`, `sigma0`), exactly as today. Those days are not scored.
2. **Gap.** To score day `d`, the baseline is recomputed from the days with data in the window
   `[d - baseline_gap_days - baseline_window_days, d - baseline_gap_days)`, by default the 90 days
   that end 28 days before `d`. Recent days never enter the baseline, so a change has at least
   28 days to reach the 21-day alert rule before it starts to be learned.
3. **Quarantine.** Days on which that metric's `z_adj` was `<= z_threshold` as part of a run of at
   least `quarantine_min_run` (3) consecutive such days are left out of the window. A single bad
   night stays in; a sustained low period never becomes "normal". The window only uses days that
   were already scored, so the computation is sequential and has no circular dependency.
4. **Drift and spread limits.** The rolling mean may move from `mu0` in the concerning direction
   by at most `max_drift_sigma` (1.0) times `sigma0`: down for `higher_better`, up for
   `higher_worse`, either way for `deviation`. It may move freely in the other direction. The
   rolling sigma is floored exactly as today and also capped at `max_sigma_ratio` (1.5) times
   `sigma0`, so growing day-to-day variability cannot hide a change.
5. **Fallback.** If the window holds fewer than `baseline_days` usable days (early on, after long
   gaps, or when most days are quarantined), the initial baseline is used.

A new device still starts its own 14-day initial baseline, as today (contract section 7).

**Proposed change**

`docs/contract.md` section 5.2: keep the current text as the default (`baseline_mode = fixed`) and
add: "Optionally (`baseline_mode = rolling`), after the initial 14-day baseline, each day is scored
against the mean and sigma of the days with data in the window `[d - gap - window, d - gap)`,
excluding days in a low run of at least `quarantine_min_run` days. The mean may move from the
initial mean by at most `max_drift_sigma` initial sigmas in the concerning direction, and the sigma
is capped at `max_sigma_ratio` times the initial sigma. If the window has fewer than
`baseline_days` usable days, the initial baseline is used."

Section 5.4: add these rows.

| Name | Env var | Default |
|---|---|---|
| `baseline_mode` | `RITM_BASELINE_MODE` | `fixed` (`rolling` to enable) |
| `baseline_window_days` | `RITM_BASELINE_WINDOW_DAYS` | 90 |
| `baseline_gap_days` | `RITM_BASELINE_GAP_DAYS` | 28 |
| `quarantine_min_run` | `RITM_QUARANTINE_MIN_RUN` | 3 |
| `max_drift_sigma` | `RITM_MAX_DRIFT_SIGMA` | 1.0 |
| `max_sigma_ratio` | `RITM_MAX_SIGMA_RATIO` | 1.5 |

`docs/schema/index.json` does not change: the output keys, the alert rule and the `reason` texts
stay the same.

**Trade-offs** (to be measured with the simulator before switching it on)

- *Gains:* drift of up to `max_drift_sigma` in the concerning direction, and any drift in the good
  direction, is absorbed instead of raising alerts. An unusual start-up period stops mattering
  after about 4 months (gap plus window).
- *Cost:* a decline faster than about 1.5 sigma over 73 days (the gap plus half the window) is still
  flagged. A slower decline is first partly absorbed, then stopped by the drift limit, so
  in the worst case it is flagged after about 2.5 sigma of total change instead of 1.5 sigma (up to
  about 3.25 sigma if the sigma cap is also reached). The limits are configurable; lowering
  `max_drift_sigma` moves the behaviour back towards today's fixed baseline.
- The first 5 weeks are unchanged: 14 days of collection, then at least 21 days before an alert.

**How `ml` would test it** (simulator scenarios, 30 seeds each, as for the current scenarios)

- `decline` (existing): alerts in the same window as with the fixed baseline.
- New `seasonal`: a healthy person whose activity and sleep drift by 1.5 sigma over 6 months and
  back. It must not alert in rolling mode, and the fixed baseline is expected to alert.
- New `slow_decline`: 3 sigma over 12 months on keyboard and gps. It must alert in both modes;
  the report would state how many days later rolling mode alerts.
- New `bad_start`: a flu-like dip during the first 14 days, then healthy. Rolling mode must not
  carry the distorted baseline past the fallback period.

**Not in this request:** scoring during the first 5 weeks (for example, against population norms
before a personal baseline exists). That would need new data and a separate proposal.

**Available today without a contract change:** nothing yet. If approved, or if the team wants to
try it first, `ml` can implement it behind `baseline_mode`, off by default, like sections 1 and 2.

## 4. Optional onboarding profile (age and sex)

**Why:** the team considered a generic baseline from onboarding inputs (age, sex, height, weight,
activity level) so Ritm could do something during the first 14 days. I measured how much those
inputs explain, on NHANES 2011-2012 (1130 people aged 60+ with every input and at least 4 valid
monitor days; `python scripts/profile_evidence.py`, needs the local NHANES files).

| Usual level of | age + sex | + height | + weight | + activity level | spread left, in personal day-to-day SDs | prior worth, in days of own data |
|---|---|---|---|---|---|---|
| total daily activity (MIMS) | 18% | 19% | 23% | 25% | 1.7 | 0.3 |
| most active 10 hours (M10) | 17% | 18% | 23% | 26% | 1.6 | 0.4 |
| relative amplitude | 1% | 1% | 4% | 8% | 1.4 | 0.5 |
| time asleep (sleep-wear minutes) | 10% | 10% | 10% | 11% | 1.2 | 0.7 |

Percentages are out-of-fold R2 of a linear model (each column adds to the previous one). The last
two columns use all inputs. "Spread left" compares people with the same inputs to one person's own
day-to-day variation; "prior worth" is that ratio's inverse square, the number of the person's own
days the profile is worth as a starting estimate.

**What this shows**

- Even with every input, at least three quarters of the difference between people stays
  unexplained. A norm for "people like you" is about 1.2 to 1.7 times wider than a person's own
  range, so a real change must be that much larger to show, and 4-8% of people sit at or below
  -1.5 of their profile norm from day one with nothing having changed.
- As a starting estimate the profile is worth less than one day of the person's own data, so it
  cannot meaningfully shorten the 14-day start-up.
- Height and weight add 0-5 points; a self-reported activity level adds 1-3 points, is known to be
  unreliable, and would hide a decline (a person who is already slowing down answers "low").
- Height has no use in scoring today: the gait metrics are cadence, step interval variability
  and walking minutes (no step length or speed), and a fixed per-person factor does not change a
  personal z-score anyway.
- NHANES measures wrist MIMS, not phone or watch steps, and has nothing for typing, mobility or
  phone use, so it cannot supply norms in Ritm's units.

**Proposal**

1. Alerts stay tied to the personal baseline. No profile-based score ever sets `alert`.
2. Collect an **optional** profile of two fields: `age_years` (whole years, never a birth date)
   and `sex` (`female`, `male` or `unspecified`). Do not collect height, weight or activity level
   until a metric uses them (data minimisation). Height can be added later with a step-length or
   walking-speed metric.
3. Uses: (a) context on the dashboard; (b) the grouping for norms built later from Ritm's own
   users, on its own sensors, with consent; (c) once such norms exist, an informational "typical
   range for this age and sex" during the 14-day start-up, which never sets `alert`.

**Proposed change**

- New `docs/schema/profile.json`: object with optional `age_years` (integer, 18 to 120) and `sex`
  (enum above), `additionalProperties: false`.
- `docs/contract.md`: a profile section (entered once during onboarding in the app or by family in
  the dashboard; stored on the backend with the user's other data; editable and deletable) and a
  backend endpoint pair `PUT` / `GET /users/{user_id}/profile` (owners: Person 1 for the app screen,
  Person 3 for the endpoint and dashboard).
- Section 8 (privacy): "The profile holds only optional age in whole years and sex. It is never
  logged, never sent outside the backend, and never used to set `alert`."
- `compute_index(metrics, user_id)` does not change; `ml` needs nothing until norms exist.

**Caveats of the evidence:** research wrist monitor, not a phone; people aged 60+ with cognitive
test data; about a week per person; one cycle; cross-sectional. A person's mean over a week still
contains some day-to-day noise, so the true spread between people is slightly smaller than shown
and the prior worth slightly larger (by about 5-12% with 6.3 valid days on average), which does
not change the conclusion.
