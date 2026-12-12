import pandas as pd
import pytest

from conftest import EXAMPLES_DIR, load_json, metric
from ml.config import IndexConfig
from ml.daily import load_rows, to_daily

CFG = IndexConfig()


def daily_of(rows, user="test-user", cfg=CFG):
    return to_daily(load_rows(rows, user), cfg)


def value(daily, name, device=None):
    d = daily[daily["metric"] == name]
    if device:
        d = d[d["device_id"] == device]
    assert len(d) == 1, d
    return d["value"].iloc[0]


def test_ignores_other_users_and_invalid_rows():
    rows = [
        metric("steps", 5000, 0),
        metric("steps", 9999, 0, user="someone-else"),
        {**metric("steps", 1, 1), "metric": "typed_text"},
        {**metric("steps", float("nan"), 2)},
        {**metric("steps", 1, 3), "date": "not-a-date"},
        "not a dict",
    ]
    daily = daily_of(rows)
    assert list(daily["value"]) == [5000]


def test_empty_input():
    assert daily_of([]).empty
    assert daily_of(None).empty


def test_last_write_wins_on_identity():
    rows = [
        metric("steps", 100, 0, created_at="2026-01-02T05:00:00Z"),
        metric("steps", 200, 0, created_at="2026-01-02T06:00:00+02:00"),  # 04:00Z, older
    ]
    assert value(daily_of(rows), "steps") == 100


def test_watch_beats_phone_for_activity_and_sleep():
    rows = [
        metric("steps", 4000, 0, device="phone-1", device_type="phone"),
        metric("steps", 6000, 0, device="watch-1", device_type="watch"),
        metric("sleep_duration_min", 300, 0, device="phone-1", device_type="phone"),
        metric("sleep_duration_min", 420, 0, device="vwatch", device_type="watch_virtual"),
        metric("walking_minutes", 30, 0, device="phone-1", device_type="phone"),
    ]
    daily = daily_of(rows)
    assert value(daily, "steps") == 6000
    assert value(daily, "sleep_duration_min") == 420
    assert value(daily, "walking_minutes") == 30  # priority does not apply to gait


def test_watch_beats_watch_virtual():
    rows = [
        metric("steps", 1, 0, device="v", device_type="watch_virtual"),
        metric("steps", 2, 0, device="w", device_type="watch"),
    ]
    assert value(daily_of(rows), "steps") == 2


def test_phone_used_when_no_watch_that_day():
    rows = [
        metric("steps", 6000, 0, device="watch-1", device_type="watch"),
        metric("steps", 4000, 1, device="phone-1", device_type="phone"),
    ]
    daily = daily_of(rows)
    assert sorted(daily["value"]) == [4000, 6000]


def _hour(name, value, h, day=0, device="phone-1"):
    return metric(name, value, day, device=device, window="hour", hour=h)


def test_hourly_keyboard_is_summed_and_weighted():
    rows = [
        _hour("keystrokes_count", 100, 9),
        _hour("keystrokes_count", 300, 10),
        _hour("hold_time_median_ms", 100.0, 9),
        _hour("hold_time_median_ms", 80.0, 10),
    ]
    daily = daily_of(rows)
    assert value(daily, "keystrokes_count") == 400
    assert value(daily, "hold_time_median_ms") == pytest.approx((100 * 100 + 80 * 300) / 400)


def test_day_row_wins_over_hourly_for_same_key():
    rows = [
        _hour("keystrokes_count", 300, 9),
        _hour("hold_time_median_ms", 50.0, 9),
        metric("keystrokes_count", 500, 0),
        metric("hold_time_median_ms", 90.0, 0),
    ]
    daily = daily_of(rows)
    assert value(daily, "keystrokes_count") == 500
    assert value(daily, "hold_time_median_ms") == 90.0


def test_quality_gate_drops_low_keystroke_days_per_device():
    rows = [
        metric("keystrokes_count", 150, 0, device="phone-1"),
        metric("hold_time_median_ms", 90.0, 0, device="phone-1"),
        metric("keystrokes_count", 1500, 0, device="desk-1", device_type="desktop"),
        metric("hold_time_median_ms", 80.0, 0, device="desk-1", device_type="desktop"),
        metric("hold_time_median_ms", 70.0, 1, device="phone-1"),  # no count -> dropped
    ]
    daily = daily_of(rows)
    assert set(daily["device_id"]) == {"desk-1"}


def test_quality_gate_threshold_is_configurable():
    rows = [metric("keystrokes_count", 150, 0), metric("hold_time_median_ms", 90.0, 0)]
    assert len(daily_of(rows, cfg=IndexConfig(min_keystrokes_per_day=100))) == 2


def test_docs_example_fixture_loads():
    rows = load_json(EXAMPLES_DIR / "metrics_sample.json")
    daily = daily_of(rows, user="demo-user-001")
    # Phone hourly keyboard (412 keystrokes) and desktop (1830) both pass the gate.
    assert set(daily[daily["source"] == "keyboard"]["device_id"]) == {"phone-7f3a", "chrome-desk-01"}
    assert set(daily["source"]) == {"keyboard", "gait", "gps", "sleep", "activity", "screen"}
    assert isinstance(daily["date"].iloc[0], pd.Timestamp)
