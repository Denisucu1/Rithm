# ml/fixtures

Synthetic data only: no real person, text or location.

| File | Content |
|---|---|
| `sim_decline_90d.json` | 90 days (2026-09-13 to 2026-12-11) of daily metrics for user `sim-decline-001` across every source: phone `sim-phone-01`, desktop `sim-desktop-01`, simulated watch `sim-vwatch-01` (`watch_virtual`). A gradual multi-signal decline starts on day 45 (2026-10-28). `compute_index` first alerts on 2026-11-27 and still alerts at the end. |

Every row validates against `docs/schema/metric.json` (checked in `tests/test_simulate.py`).
Keyboard metrics use `window = day` to keep the file small; real producers send hourly rows.

Regenerate:

```bash
python -m ml.simulate --days 90 --scenario decline --start-decline 45 \
  --start-date 2026-09-13 --user-id sim-decline-001 --seed 0 --out fixtures/sim_decline_90d.json
```

Backend: `POST /metrics` accepts at most 1000 metrics per batch, so send this file (2430 rows) in
3 batches with an API key for `sim-decline-001`.
