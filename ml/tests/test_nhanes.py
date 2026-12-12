"""NHANES helpers on tiny synthetic frames (the real files are git-ignored and not needed here)."""

import numpy as np
import pandas as pd
import pytest

from ml.nhanes import (
    ValidDayRule,
    assign_clock_hour,
    check_clock_alignment,
    clean,
    PROFILE_OUTCOMES,
    cohort_funnel,
    daily_values,
    discover_cycles,
    m10_l5_ra,
    ols,
    participant_features,
    profile_frame,
    profile_spread,
    self_reported_activity_level,
    suggested_weights,
)


def test_m10_l5_ra_on_a_square_wave():
    profile = np.array([1.0] * 8 + [10.0] * 12 + [1.0] * 4)  # active 08:00-20:00
    m10, l5, ra = m10_l5_ra(profile)
    assert m10 == 10.0 and l5 == 1.0
    assert ra == pytest.approx(9 / 11)


def test_m10_window_wraps_around_midnight():
    profile = np.zeros(24)
    profile[[20, 21, 22, 23, 0, 1, 2, 3, 4, 5]] = 5.0
    assert m10_l5_ra(profile)[0] == 5.0


def test_m10_rejects_bad_profiles():
    with pytest.raises(ValueError):
        m10_l5_ra(np.ones(23))


def test_clean_fixes_sas_zeros_and_bytes():
    df = clean(pd.DataFrame({"a": [5.397605e-79, 2.0], "b": [b"12:30:00", b" 0:00:00"]}))
    assert df["a"].tolist() == [0.0, 2.0]
    assert df["b"].tolist() == ["12:30:00", "0:00:00"]


def test_discover_cycles(tmp_path):
    for name in ("DEMO", "CFQ", "PAXHD", "PAXDAY", "PAXHR"):
        (tmp_path / f"{name}_G.xpt").touch()
    (tmp_path / "DEMO_H.XPT").touch()  # incomplete cycle
    assert discover_cycles(tmp_path) == ["G"]


def _synthetic(n_people=3, days=9):
    demo = pd.DataFrame({"SEQN": [1.0, 2.0, 3.0, 4.0], "cycle": "G", "RIDAGEYR": [70, 65, 50, 80],
                         "RIAGENDR": [1, 2, 1, 2], "DMDEDUC2": [3, 9, 4, 5]})
    cfq = pd.DataFrame({"SEQN": [1.0, 2.0, 4.0], **{c: [50.0, 40.0, 30.0] for c in ("CFDDS", "CFDCST1", "CFDCST2", "CFDCST3", "CFDCSR", "CFDAST")}})
    header = pd.DataFrame({"SEQN": [1.0, 2.0, 4.0], "PAXSTS": [1, 1, 1], "PAXFTIME": ["12:30:00"] * 3})
    rows = []
    for seqn in (1.0, 2.0, 4.0):
        for d in range(1, days + 1):
            full = 1 < d < days
            rows.append({"SEQN": seqn, "PAXDAYD": d, "PAXTMD": 1440 if full else 690,
                         "PAXWWMD": 900 if (seqn != 4.0 or d < 4) else 100, "PAXSWMD": 450,
                         "PAXQFD": 0, "PAXMTSD": 10000.0 + d})
    return demo, cfq, header, pd.DataFrame(rows)


def test_funnel_counts_each_step():
    demo, cfq, header, days = _synthetic()
    people, valid, funnel = cohort_funnel(demo, cfq, header, days)
    assert funnel["participants"].tolist() == [4, 3, 3, 3, 2, 2, 1]
    assert funnel["excluded"].tolist() == [0, 1, 0, 0, 1, 0, 1]
    assert people["SEQN"].tolist() == [1.0]  # 2 has education 9; 4 has only 2 valid days
    assert sorted(valid["PAXDAYD"]) == [2, 3, 4, 5, 6, 7, 8]


def test_valid_day_rule_is_configurable():
    demo, cfq, header, days = _synthetic()
    people, _, _ = cohort_funnel(demo, cfq, header, days, ValidDayRule(min_valid_days=2))
    assert people["SEQN"].tolist() == [1.0, 4.0]


def _hours(seqn=1.0, start="12:30:00"):
    """Hourly records like NHANES: day 1 starts at 12:30 with a 30-min first hour."""
    rows, sample = [], 0
    first = [(30, 12)] + [(60, h) for h in range(13, 24)]
    for d in range(1, 4):
        hours = first if d == 1 else [(60, h) for h in range(24)]
        for minutes, h in hours:
            rows.append({"SEQN": seqn, "PAXDAYH": d, "PAXSSNHP": float(sample), "PAXTMH": minutes,
                         "PAXMTSH": 100.0 if 8 <= h < 20 else 10.0})
            sample += minutes * 60 * 80
    return pd.DataFrame(rows), pd.DataFrame({"SEQN": [seqn], "PAXFTIME": [start]})


def test_clock_hour_from_position_matches_timestamps():
    hourly, header = _hours()
    h = assign_clock_hour(hourly)
    assert set(h["PAXDAYH"]) == {2, 3}  # day 1 is partial
    assert check_clock_alignment(h, header) == 1.0


def test_participant_features():
    hourly, _ = _hours()
    valid = pd.DataFrame({"SEQN": [1.0, 1.0], "PAXDAYD": [2, 3], "PAXMTSD": [1300.0, 1300.0]})
    f = participant_features(valid, hourly).iloc[0]
    assert f["n_valid_days"] == 2
    assert f["total_mims_day"] == 1300.0
    assert f["total_mims_from_hours"] == 12 * 100 + 12 * 10
    assert f["m10"] == 100.0 and f["l5"] == 10.0
    assert f["ra"] == pytest.approx(90 / 110)


def test_ols_recovers_known_coefficients():
    rng = np.random.default_rng(0)
    X = pd.DataFrame({"a": rng.normal(size=500), "b": rng.normal(size=500)})
    y = 2 + 3 * X["a"] - 1 * X["b"] + rng.normal(0, 0.1, 500)
    res = ols(X, y)
    assert res.loc["a", "coef"] == pytest.approx(3, abs=0.05)
    assert res.loc["b", "p"] < 1e-10


def test_suggested_weights_scale_and_clip():
    w = suggested_weights({"total_mims_day": 0.02, "m10": 0.01, "ra": -0.005})
    assert w == {"steps": 2.0, "m10_activity": 1.0, "relative_amplitude": 0.0}
    assert suggested_weights({"total_mims_day": -1, "m10": 0, "ra": 0}) == {
        "steps": 1.0, "m10_activity": 1.0, "relative_amplitude": 1.0}


def test_self_reported_activity_level():
    paq = pd.DataFrame({
        "SEQN": [1.0, 2.0, 3.0, 4.0, 5.0],
        "PAQ605": [2, 2, 2, 2, 1],
        "PAQ650": [1, 2, 2, 9, 2],
        "PAQ620": [2, 2, 2, 2, 2],
        "PAQ635": [2, 1, 2, 2, 2],
        "PAQ665": [2, 2, 2, 2, 2],
    })
    levels = self_reported_activity_level(paq)["activity_level"].tolist()
    assert levels[:3] == [2.0, 1.0, 0.0]
    assert np.isnan(levels[3])  # "don't know" -> missing
    assert levels[4] == 2.0  # vigorous work counts as vigorous


def test_daily_values_per_day_rhythm_and_sleep():
    hourly, _ = _hours()
    valid = pd.DataFrame({"SEQN": [1.0, 1.0], "PAXDAYD": ["2", "3"], "PAXMTSD": [1320.0, 1320.0],
                          "PAXSWMD": [480.0, 420.0]})
    d = daily_values(valid, hourly).sort_values("day")
    assert d["day"].tolist() == [2, 3]
    assert d["sleep_minutes"].tolist() == [480.0, 420.0]
    assert d["m10"].tolist() == [100.0, 100.0]
    assert d["ra"].iloc[0] == pytest.approx(90 / 110)


def _profile_data(n=400, days=7, seed=0):
    """Usual level = 50 + 2 * (age - 70) + person effect (SD 10); daily noise SD 5."""
    rng = np.random.default_rng(seed)
    seqn = np.arange(n, dtype=float)
    age = rng.uniform(60, 80, n)
    usual = 50 + 2 * (age - 70) + rng.normal(0, 10, n)
    daily = pd.DataFrame({"SEQN": np.repeat(seqn, days), "day": np.tile(np.arange(days), n)})
    for y in PROFILE_OUTCOMES:
        daily[y] = np.repeat(usual, days) + rng.normal(0, 5, n * days)
    people = pd.DataFrame({"SEQN": seqn, "RIDAGEYR": age, "RIAGENDR": rng.integers(1, 3, n)})
    bmx = pd.DataFrame({"SEQN": seqn, "BMXHT": rng.normal(165, 9, n), "BMXWT": rng.normal(75, 12, n)})
    level = pd.DataFrame({"SEQN": seqn, "activity_level": rng.integers(0, 3, n).astype(float)})
    return people, bmx, level, daily


def test_profile_frame_drops_incomplete_people():
    people, bmx, level, daily = _profile_data(n=10)
    level.loc[0, "activity_level"] = np.nan
    df = profile_frame(people, bmx, level, daily)
    assert len(df) == 9 and 0.0 not in set(df["SEQN"])
    assert set(df["female"]) <= {0.0, 1.0}


def test_profile_spread_separates_explained_and_personal_spread():
    people, bmx, level, daily = _profile_data()
    df = profile_frame(people, bmx, level, daily)
    res = profile_spread(df, daily, sets={"age + sex": ["age", "female"]}, n_repeats=2)
    row = res[res["metric"] == PROFILE_OUTCOMES[0]]
    none, prof = row.iloc[0], row.iloc[1]
    assert none["profile"] == "(no profile)" and none["cv_r2"] == pytest.approx(0.0, abs=1e-12)
    # Age explains 2*SD(age)=~11.5 of a total ~15.6 between-person SD: R2 ~ 0.55.
    assert 0.45 < prof["cv_r2"] < 0.65
    assert prof["personal_day_sd"] == pytest.approx(5, rel=0.1)
    # Left: person effect 10 plus the mean of 7 noisy days (5 / sqrt 7) -> ~10.2.
    assert prof["between_sd_left"] == pytest.approx(10.2, rel=0.1)
    assert prof["ratio"] == pytest.approx(prof["between_sd_left"] / prof["personal_day_sd"])
    assert prof["prior_worth_days"] == pytest.approx(1 / prof["ratio"] ** 2)
