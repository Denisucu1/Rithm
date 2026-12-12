"""Secondary anomaly signal: opt-in, informational, never changes the alert."""

import math
from datetime import date

import pandas as pd
import pytest

from ml import IndexConfig, compute_index
from ml.anomaly import unusual_days
from ml.simulate import simulate

START = date(2026, 9, 1)
USER = "sim-user-001"
ON = IndexConfig(include_unusual_days=True)


def test_off_by_default_and_contract_output_unchanged(index_validator):
    out = compute_index(simulate(60, "healthy", start_date=START), USER)
    assert "unusual_days" not in out
    index_validator.validate(out)


def test_opt_in_adds_list_of_dates_and_scores():
    out = compute_index(simulate(60, "healthy", start_date=START), USER, config=ON)
    assert isinstance(out["unusual_days"], list)
    for item in out["unusual_days"]:
        assert set(item) == {"date", "anomaly_score"}
        date.fromisoformat(item["date"])
        assert item["anomaly_score"] > 0


def test_env_var_enables_it(monkeypatch):
    monkeypatch.setenv("RITM_INCLUDE_UNUSUAL_DAYS", "1")
    assert "unusual_days" in compute_index(simulate(40, "healthy", start_date=START), USER)


@pytest.mark.parametrize("scenario", ["healthy", "decline", "cold", "new_phone"])
def test_never_changes_the_alert_or_other_fields(scenario):
    rows = simulate(90, scenario, 45, start_date=START)
    off = compute_index(rows, USER, config=IndexConfig())
    on = compute_index(rows, USER, config=ON)
    on.pop("unusual_days")
    assert on == off


def test_too_little_history_returns_empty():
    assert unusual_days(simulate(27, "healthy", start_date=START), USER) == []
    assert unusual_days([], USER) == []


def test_flags_at_most_the_contamination_share_within_lookback():
    cfg = IndexConfig(anomaly_lookback_days=90)
    days = unusual_days(simulate(90, "healthy", start_date=START), USER, cfg)
    assert len(days) <= math.ceil(0.05 * 90)
    assert [d["date"] for d in days] == sorted(d["date"] for d in days)


def test_lookback_limits_reported_days():
    cfg = IndexConfig(anomaly_lookback_days=10)
    days = unusual_days(simulate(90, "healthy", start_date=START), USER, cfg)
    assert all(d["date"] >= "2026-11-20" for d in days)  # as_of 2026-11-29


@pytest.mark.parametrize("seed", range(5))
def test_cold_week_stands_out(seed):
    rows = simulate(90, "cold", 60, start_date=START, seed=seed)  # cold days 60-66
    days = unusual_days(rows, USER)
    in_cold = [d for d in days if "2026-10-31" <= d["date"] <= "2026-11-06"]
    assert len(in_cold) >= 3


def test_deterministic():
    rows = simulate(60, "cold", 40, start_date=START)
    assert unusual_days(rows, USER) == unusual_days(rows, USER)
