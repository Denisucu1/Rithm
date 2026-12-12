import numpy as np
import pytest

from conftest import metric
from ml.baseline import compute_baselines, score_daily
from ml.config import IndexConfig
from ml.daily import load_rows, to_daily

CFG = IndexConfig()


def scored(rows, cfg=CFG):
    return score_daily(to_daily(load_rows(rows, "test-user"), cfg), cfg)


def series(name, values, start=0, **kw):
    return [metric(name, v, start + i, **kw) for i, v in enumerate(values)]


def test_baseline_uses_first_14_days_with_data():
    # Gaps in the calendar do not matter: "days with data".
    vals = [100 + (i % 2) * 20 for i in range(14)] + [500]
    rows = [metric("steps", v, i * 2) for i, v in enumerate(vals)]
    b = compute_baselines(to_daily(load_rows(rows, "test-user"), CFG), CFG).iloc[0]
    assert b["ready"]
    assert b["n_days"] == 15
    assert b["mu"] == pytest.approx(110.0)
    assert b["sigma"] == pytest.approx(np.std(vals[:14], ddof=1))


def test_not_ready_before_14_days():
    s = scored(series("steps", [100] * 13))
    assert not s["scored"].any()


def test_baseline_days_are_not_scored():
    s = scored(series("steps", list(range(100, 120))))
    assert s["scored"].sum() == 6
    assert not s[s["in_baseline"]]["scored"].any()


def test_baselines_are_per_device():
    phone = series("hold_time_median_ms", [100.0] * 15, device="p", device_type="phone")
    desk = series("hold_time_median_ms", [50.0] * 15, device="d", device_type="desktop")
    counts = series("keystrokes_count", [1000] * 15, device="p") + series(
        "keystrokes_count", [1000] * 15, device="d", device_type="desktop"
    )
    s = scored(phone + desk + counts)
    hold = s[(s["metric"] == "hold_time_median_ms") & s["scored"]]
    assert len(hold) == 2
    assert hold["z"].abs().max() < 1e-9  # each device compared with its own baseline


@pytest.mark.parametrize(
    "name,last,sign",
    [
        ("steps", 50, -1),  # higher_better, dropped -> negative
        ("steps", 150, 1),
        ("flight_time_median_ms", 150.0, -1),  # higher_worse, rose -> negative
        ("flight_time_median_ms", 50.0, 1),
        ("sleep_duration_min", 150.0, -1),  # deviation: either way negative
        ("sleep_duration_min", 50.0, -1),
    ],
)
def test_sign_adjustment_negative_means_worse(name, last, sign):
    base = [100.0 + (1 if i % 2 else -1) for i in range(14)]
    rows = series(name, base + [last])
    if name == "flight_time_median_ms":
        rows += series("keystrokes_count", [1000] * 15)
    s = scored(rows)
    z = s[(s["metric"] == name) & s["scored"]]["z_adj"].iloc[0]
    assert np.sign(z) == sign


def test_sigma_floor_prevents_division_by_zero():
    s = scored(series("steps", [100] * 14 + [90]))
    z = s[s["scored"]]["z_adj"].iloc[0]
    # sigma floored at 5% of mu = 5 -> z = -2
    assert z == pytest.approx(-2.0)


def test_sigma_floor_is_configurable():
    cfg = IndexConfig(min_std_fraction=0.10)
    s = scored(series("steps", [100] * 14 + [90]), cfg)
    assert s[s["scored"]]["z_adj"].iloc[0] == pytest.approx(-1.0)


def test_baseline_days_configurable():
    cfg = IndexConfig(baseline_days=7)
    s = scored(series("steps", [100] * 10), cfg)
    assert s["scored"].sum() == 3
