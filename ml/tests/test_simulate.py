"""Synthetic generator: schema validity, realism and scenario behaviour under the alert rule."""

import json
from datetime import date

import pandas as pd
import pytest

from conftest import ML_DIR, load_json
from ml import IndexConfig, compute_index
from ml.catalogue import METRICS, SOURCES
from ml.index import analyse
from ml.simulate import SCENARIOS, main, simulate

START = date(2026, 9, 1)
USER = "sim-user-001"
CFG = IndexConfig()
SEEDS = range(8)


def first_alert_day(rows):
    """0-based day of the first alert, or None, from one pass over the history."""
    tl = analyse(rows, USER, CFG).timeline
    hits = tl.loc[tl["alert"], "date"]
    return None if hits.empty else (hits.min() - pd.Timestamp(START)).days


@pytest.mark.parametrize("scenario", SCENARIOS)
@pytest.mark.parametrize("window", ["day", "hour"])
def test_all_rows_are_schema_valid(metric_validator, scenario, window):
    rows = simulate(30, scenario, 10, start_date=START, keyboard_window=window)
    for r in rows:
        metric_validator.validate(r)


def test_covers_every_metric_every_day():
    rows = simulate(20, "healthy", start_date=START)
    df = pd.DataFrame(rows)
    assert set(df["metric"]) == set(METRICS)
    assert set(df["source"]) == set(SOURCES)
    assert df["date"].nunique() == 20
    assert set(df["device_type"]) == {"phone", "desktop", "watch_virtual"}


def test_deterministic_for_a_seed():
    assert simulate(15, "decline", 5, start_date=START, seed=3) == simulate(15, "decline", 5, start_date=START, seed=3)
    assert simulate(15, "healthy", start_date=START, seed=3) != simulate(15, "healthy", start_date=START, seed=4)


def test_weekday_weekend_patterns():
    df = pd.DataFrame(simulate(84, "healthy", start_date=START, seed=1))
    df["weekend"] = pd.to_datetime(df["date"]).dt.day_of_week >= 5

    def mean(metric, device=None):
        d = df[df["metric"] == metric]
        if device:
            d = d[d["device_id"] == device]
        return d.groupby("weekend")["value"].mean()

    assert mean("steps")[True] > mean("steps")[False]
    assert mean("keystrokes_count", "sim-desktop-01")[True] < 0.3 * mean("keystrokes_count", "sim-desktop-01")[False]
    assert mean("wake_minutes_from_midnight")[True] > mean("wake_minutes_from_midnight")[False] + 30
    assert mean("time_at_home_ratio")[True] < mean("time_at_home_ratio")[False]


def test_sleep_times_are_consistent():
    df = pd.DataFrame(simulate(30, "healthy", start_date=START)).pivot_table(index="date", columns="metric", values="value")
    awake_in_bed = df["wake_minutes_from_midnight"] - df["sleep_onset_minutes_from_midnight"] - df["sleep_duration_min"]
    assert awake_in_bed.between(-10, 70).all()


def test_hourly_keyboard_aggregates_back_to_daily_scale():
    hourly = analyse(simulate(20, "healthy", start_date=START, keyboard_window="hour"), USER, CFG).daily
    daily = analyse(simulate(20, "healthy", start_date=START, keyboard_window="day"), USER, CFG).daily
    pick = lambda d: d[(d["metric"] == "hold_time_median_ms") & (d["device_id"] == "sim-phone-01")]["value"]
    assert pick(hourly).mean() == pytest.approx(pick(daily).mean(), rel=0.05)


@pytest.mark.parametrize("seed", SEEDS)
def test_decline_alerts_within_expected_window(seed):
    start = 45
    day = first_alert_day(simulate(90, "decline", start, start_date=START, seed=seed))
    # Earliest possible: 21 days after the change starts; the ramp and noise add up to ~2 weeks.
    assert day is not None
    assert start + 21 <= day <= start + 40


def test_decline_result_names_sources():
    out = compute_index(simulate(90, "decline", 45, start_date=START), USER)
    assert out["alert"] is True and out["baseline_ready"] is True
    assert "consecutive days" in out["reason"] and "consultation" in out["reason"]
    assert out["score"] < -1.5


@pytest.mark.parametrize("scenario", ["healthy", "cold", "new_phone"])
@pytest.mark.parametrize("seed", SEEDS)
def test_other_scenarios_never_alert(scenario, seed):
    assert first_alert_day(simulate(90, scenario, 45, start_date=START, seed=seed)) is None


def test_cold_shows_a_short_multi_source_dip_then_recovers():
    a = analyse(simulate(90, "cold", 45, start_date=START), USER, CFG)
    tl = a.timeline.set_index("date")
    week = tl.loc[pd.Timestamp("2026-10-16"):pd.Timestamp("2026-10-22")]  # days 45-51
    assert (week[["z_gps", "z_activity"]] <= -1.5).all().all()
    assert tl.filter(like="streak_").max().max() <= 7


def test_new_phone_only_moves_phone_typing():
    a = analyse(simulate(90, "new_phone", 45, start_date=START), USER, CFG)
    late = a.scored[a.scored["date"] >= pd.Timestamp("2026-11-01")]
    by_device = late[late["source"] == "keyboard"].groupby("device_id")["z_adj"].mean()
    assert by_device["sim-phone-01"] < -2
    assert abs(by_device["sim-desktop-01"]) < 1
    others = late[late["source"] != "keyboard"]["z_adj"].mean()
    assert abs(others) < 0.5


def test_cli_writes_schema_valid_file(tmp_path, metric_validator, capsys):
    out = tmp_path / "decline.json"
    assert main(["--days", "20", "--scenario", "decline", "--start-decline", "5", "--start-date", "2026-09-01", "--out", str(out)]) == 0
    rows = json.loads(out.read_text())
    assert len(rows) == 20 * 27  # 27 daily metrics per day across 3 devices
    for r in rows[:60]:
        metric_validator.validate(r)
    assert "wrote 540 metrics" in capsys.readouterr().err


def test_cli_rejects_unknown_scenario():
    with pytest.raises(SystemExit):
        main(["--scenario", "unknown"])


def test_committed_fixture_is_valid_and_alerts(metric_validator):
    path = ML_DIR / "fixtures" / "sim_decline_90d.json"
    if not path.exists():
        pytest.skip("fixture not generated yet")
    rows = load_json(path)
    for r in rows:
        metric_validator.validate(r)
    out = compute_index(rows, rows[0]["user_id"])
    assert out["alert"] is True
