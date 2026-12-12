"""compute_index: contract section 5 and the alert rule's edge cases.

Histories are built so every z-score is known exactly: baseline values alternate around 1000 by
+/-100 (sigma ~ 103.8), so normal scored days have |z| ~ 0.96 and a "decline" day is placed at an
exact adjusted z.
"""

import re

import pytest

from conftest import EXAMPLES_DIR, load_json, metric
from ml import IndexConfig, compute_index
from ml.catalogue import METRICS, Direction, metrics_for_source
from ml.index import analyse

BASE, SPREAD = 1000.0, 100.0
SIGMA = SPREAD * (14 / 13) ** 0.5  # sample std of 14 alternating +/-SPREAD values
DEVICE_FOR = {"keyboard": "phone-1", "sleep": "watch-1", "activity": "watch-1"}
TYPE_FOR = {"watch-1": "watch"}
CFG = IndexConfig()


def history(days, sources=("keyboard", "gps", "activity"), declines=None, missing=None, user="test-user"):
    """`declines`: {source: (first_day, last_day_inclusive, z)} or a callable (source, day) -> z | None.
    `missing`: {source: {day, ...}}."""
    declines = declines or {}
    missing = missing or {}
    rows = []
    for src in sources:
        device = DEVICE_FOR.get(src, "phone-1")
        for spec in metrics_for_source(src):
            for day in range(days):
                if day in missing.get(src, ()):
                    continue
                value = BASE + (SPREAD if day % 2 else -SPREAD)
                if callable(declines):
                    z = declines(src, day)
                else:
                    first, last, z = declines.get(src, (None, None, None))
                    z = z if first is not None and first <= day <= last else None
                if z is not None:
                    value = _value_at(spec.direction, z)
                rows.append(metric(spec.name, value, day, user=user, device=device, device_type=TYPE_FOR.get(device, "phone")))
    return rows


def _value_at(direction, z_adj):
    if direction is Direction.HIGHER_WORSE:
        return BASE - z_adj * SIGMA
    return BASE + z_adj * SIGMA  # higher_better; deviation -> -|z| either way


def run(rows, cfg=CFG, user="test-user"):
    return compute_index(rows, user, config=cfg)


# ---------- shape and contract ----------


def test_empty_input_is_valid(index_validator):
    out = run([])
    index_validator.validate(out)
    assert out == {
        "score": 0.0,
        "signals": {},
        "alert": False,
        "reason": "Building a personal baseline: 0 of 14 days collected.",
        "baseline_ready": False,
    }


def test_result_has_exactly_contract_keys(index_validator):
    out = run(history(40, declines={"keyboard": (10, 39, -3), "gps": (10, 39, -3)}))
    index_validator.validate(out)
    assert set(out) == {"score", "signals", "alert", "reason", "baseline_ready"}


def test_docs_example_fixture(index_validator):
    out = compute_index(load_json(EXAMPLES_DIR / "metrics_sample.json"), "demo-user-001")
    index_validator.validate(out)
    assert out["baseline_ready"] is False and out["alert"] is False


def test_positional_signature_and_env_defaults(monkeypatch):
    monkeypatch.setenv("RITM_MIN_CONSECUTIVE_DAYS", "5")
    rows = history(40, declines={"keyboard": (30, 39, -3), "gps": (30, 39, -3)})
    assert compute_index(rows, "test-user")["alert"] is True  # 10 days >= 5 from env


def test_other_users_rows_are_ignored():
    rows = history(40, declines={"keyboard": (10, 39, -3), "gps": (10, 39, -3)}, user="other")
    assert run(rows)["baseline_ready"] is False


def test_signals_and_score():
    rows = history(30, declines={"keyboard": (14, 29, -2.0), "gps": (14, 29, -3.0)})
    out = run(rows)
    assert out["signals"]["keyboard"] == pytest.approx(-2.0, abs=0.01)
    assert out["signals"]["gps"] == pytest.approx(-3.0, abs=0.01)
    # day 29 is odd -> +SPREAD -> activity z ~ +0.96 (higher_better, all its metrics)
    assert out["signals"]["activity"] == pytest.approx(0.96, abs=0.01)
    assert out["score"] == pytest.approx(round((-2.0 - 3.0 + 0.96) / 3, 2), abs=0.01)
    assert list(out["signals"]) == ["keyboard", "gps", "activity"]  # catalogue order


def test_source_z_averages_devices_with_separate_baselines():
    # Desktop typing is stable, phone typing declines: keyboard z is the mean of both devices.
    rows = history(30, sources=("keyboard", "gps"), declines={"keyboard": (14, 29, -3.0)})
    for spec in metrics_for_source("keyboard"):
        for day in range(30):
            v = 500 + (50 if day % 2 else -50)
            rows.append(metric(spec.name, v, day, device="desk-1", device_type="desktop"))
    out = run(rows)
    # phone: -3.0, desktop: day 29 odd -> +50 on base 500 -> |z| ~0.96, sign by direction per metric
    a = analyse(rows, "test-user", CFG)
    last = a.scored[(a.scored["source"] == "keyboard") & (a.scored["date"] == a.as_of)]
    assert set(last["device_id"]) == {"phone-1", "desk-1"}
    assert out["signals"]["keyboard"] == pytest.approx(last["z_adj"].mean(), abs=0.01)


# ---------- baseline readiness ----------


def test_no_alert_during_baseline_even_with_extreme_values():
    rows = history(13)
    rows += [metric("steps", 1, d, device="watch-1", device_type="watch") for d in range(13)]
    out = run(rows)
    assert out["baseline_ready"] is False
    assert out["alert"] is False
    assert out["signals"] == {}
    assert out["reason"] == "Building a personal baseline: 13 of 14 days collected."


def test_baseline_ready_after_14_days():
    assert run(history(13))["baseline_ready"] is False
    assert run(history(14))["baseline_ready"] is True


def test_baseline_needs_two_sources():
    out = run(history(60, sources=("gps",)))
    assert out["baseline_ready"] is False
    assert "waiting for at least 2 kinds of signal (have 1)" in out["reason"]


# ---------- alert rule ----------


def test_no_alert_with_single_declining_source():
    out = run(history(80, declines={"keyboard": (14, 79, -4.0)}))
    assert out["alert"] is False
    assert out["signals"]["keyboard"] <= -1.5
    assert "Typing rhythm (keyboard) has been below the usual range for 66 days" in out["reason"]


def test_no_alert_on_short_dip():
    out = run(history(60, declines={"keyboard": (40, 59, -3), "gps": (40, 59, -3)}))  # 20 days
    assert out["alert"] is False


def test_alert_at_exactly_21_days():
    out = run(history(61, declines={"keyboard": (40, 60, -3), "gps": (40, 60, -3)}))
    assert out["alert"] is True
    assert "21 consecutive days" in out["reason"]


def test_alert_on_sustained_multi_source_decline():
    out = run(history(80, declines={"keyboard": (50, 79, -2.5), "gps": (57, 79, -2.0)}))
    assert out["alert"] is True
    assert out["baseline_ready"] is True
    # Duration is the joint run: gps has been low for 23 days, keyboard for 30.
    assert out["reason"] == (
        "Typing rhythm (keyboard) and mobility (gps) have both stayed well below this person's "
        "usual range for 23 consecutive days. We recommend a consultation with a doctor."
    )


def test_alert_names_all_low_sources():
    out = run(history(70, declines={s: (30, 69, -3) for s in ("keyboard", "gps", "activity")}))
    assert out["alert"] is True
    assert out["reason"].startswith(
        "Typing rhythm (keyboard), mobility (gps) and daily activity (activity) have all stayed"
    )


def test_threshold_is_inclusive():
    out = run(history(61, declines={"keyboard": (40, 60, -1.5), "gps": (40, 60, -1.5)}))
    assert out["alert"] is True
    out = run(history(61, declines={"keyboard": (40, 60, -1.45), "gps": (40, 60, -1.45)}))
    assert out["alert"] is False


def test_no_alert_after_recovery():
    rows = history(70, declines={"keyboard": (20, 64, -3), "gps": (20, 64, -3)})
    assert run(rows)["alert"] is False  # last 5 days back to normal


def test_missing_day_breaks_the_run():
    rows = history(70, declines={"keyboard": (30, 69, -3), "gps": (30, 69, -3)}, missing={"gps": {60}})
    out = run(rows)
    assert out["alert"] is False  # gps run restarted on day 61: 9 days


def test_two_sources_low_every_day_but_rotating_do_not_alert():
    # Every day two sources are low, but the pair rotates, so no source has a 21-day run.
    pairs = [("keyboard", "gps"), ("gps", "activity"), ("activity", "keyboard")]

    def rotating(src, day):
        return -3.0 if day >= 30 and src in pairs[day % 3] else None

    a = analyse(history(80, declines=rotating), "test-user", CFG)
    assert (a.timeline.filter(like="z_").iloc[-30:] <= -1.5).sum(axis=1).min() == 2
    assert run(history(80, declines=rotating))["alert"] is False


def test_thresholds_are_configurable():
    rows = history(40, declines={"keyboard": (28, 39, -2), "gps": (28, 39, -2)})  # 12 days
    assert run(rows)["alert"] is False
    assert run(rows, IndexConfig(min_consecutive_days=10))["alert"] is True
    assert run(rows, IndexConfig(min_consecutive_days=10, z_threshold=-2.5))["alert"] is False
    one = history(40, declines={"keyboard": (28, 39, -2)})
    assert run(one, IndexConfig(min_consecutive_days=10, min_sources_for_alert=1))["alert"] is True


def test_deviation_metrics_alert_in_both_directions():
    up = history(61, sources=("sleep", "gps"), declines={"sleep": (40, 60, 3), "gps": (40, 60, -3)})
    assert run(up)["alert"] is True  # sleep moved "up" but deviation counts either way


def test_timeline_matches_prefix_computation():
    rows = history(75, declines={"keyboard": (35, 74, -3), "gps": (38, 74, -3)})
    a = analyse(rows, "test-user", CFG)
    first = a.timeline.loc[a.timeline["alert"], "date"].min()
    assert (first - a.timeline["date"].min()).days + 14 == 38 + 20  # gps day 38 + 21 days - 1
    for cut in (57, 58):
        prefix = [r for r in rows if r["date"] <= metric("steps", 0, cut)["date"]]
        assert run(prefix)["alert"] is (cut >= 58)


# ---------- wording ----------

# Split so the repo-wide wording grep in AGENTS.md stays clean.
FORBIDDEN_STEM = "dia" + "gnos"


@pytest.mark.parametrize(
    "rows",
    [
        [],
        history(10),
        history(60, sources=("gps",)),
        history(80, declines={"keyboard": (14, 79, -4.0)}),
        history(80, declines={"keyboard": (50, 79, -2.5), "gps": (57, 79, -2.0)}),
    ],
)
def test_reason_wording(rows):
    reason = run(rows)["reason"]
    assert not re.search(FORBIDDEN_STEM, reason, re.I)
    assert reason.endswith(".")
