"""Optional activity weights: off by default, validated, and applied as a weighted mean."""

import json
import runpy
import sys

import pytest

from conftest import ML_DIR, metric
from ml import IndexConfig, compute_index
from ml.index import analyse
from ml.weights import DEFAULT_ACTIVITY_WEIGHTS, load_metric_weights

USER = "test-user"


def activity_history(days=20):
    """Stable baseline, then on the last day steps drops a lot and relative_amplitude does not."""
    rows = []
    for d in range(days):
        last = d == days - 1
        for name, base in (("steps", 7000.0), ("relative_amplitude", 0.9), ("active_minutes", 40.0), ("m10_activity", 600.0)):
            v = base * (1.05 if d % 2 else 0.95)
            if last and name == "steps":
                v = base * 0.5
            rows.append(metric(name, v, d, device="watch-1", device_type="watch"))
        rows.append(metric("unique_places", 4 + d % 2, d))
    return rows


def test_committed_weights_file_is_valid():
    w = load_metric_weights()
    assert set(w) == {"steps", "m10_activity", "relative_amplitude"}
    assert sum(w.values()) / len(w) == pytest.approx(1.0, abs=0.01)
    meta = json.loads(DEFAULT_ACTIVITY_WEIGHTS.read_text())
    assert meta["evidence"]["n_participants"] > 0


@pytest.mark.parametrize(
    "weights,match",
    [({"typed_text": 1}, "unknown metric"), ({"steps": -1}, ">= 0"), ({"steps": True}, ">= 0"), ({}, "non-empty")],
)
def test_loader_rejects_bad_files(tmp_path, weights, match):
    p = tmp_path / "w.json"
    p.write_text(json.dumps({"weights": weights}))
    with pytest.raises(ValueError, match=match):
        load_metric_weights(p)


def test_off_by_default():
    assert IndexConfig().metric_weights is None
    assert IndexConfig.from_env({}).metric_weights is None
    assert IndexConfig.from_env({"RITM_ACTIVITY_WEIGHTS": "0"}).metric_weights is None


def test_env_enables_default_or_path(tmp_path):
    assert IndexConfig.from_env({"RITM_ACTIVITY_WEIGHTS": "default"}).metric_weights == load_metric_weights()
    p = tmp_path / "w.json"
    p.write_text(json.dumps({"weights": {"steps": 3}}))
    assert IndexConfig.from_env({"RITM_ACTIVITY_WEIGHTS": str(p)}).metric_weights == {"steps": 3.0}


def test_weighted_mean_changes_activity_z_only():
    rows = activity_history()
    plain = analyse(rows, USER, IndexConfig())
    heavy = analyse(rows, USER, IndexConfig(metric_weights={"steps": 5.0}))
    last = lambda a, src: a.source_daily[a.source_daily["source"] == src].sort_values("date")["z"].iloc[-1]
    s = plain.scored[(plain.scored["date"] == plain.as_of) & (plain.scored["source"] == "activity")].set_index("metric")["z_adj"]
    assert last(plain, "activity") == pytest.approx(s.mean())
    assert last(heavy, "activity") == pytest.approx((5 * s["steps"] + s.drop("steps").sum()) / 8)
    assert last(heavy, "activity") < last(plain, "activity")
    assert last(heavy, "gps") == pytest.approx(last(plain, "gps"))


def test_zero_weights_fall_back_to_plain_mean():
    rows = activity_history()
    zero = {m: 0.0 for m in ("steps", "relative_amplitude", "active_minutes", "m10_activity")}
    assert compute_index(rows, USER, config=IndexConfig(metric_weights=zero)) == compute_index(rows, USER, config=IndexConfig())


def test_with_activity_weights_output_still_matches_contract(index_validator):
    out = compute_index(activity_history(), USER, config=IndexConfig().with_activity_weights())
    index_validator.validate(out)


def test_script_writes_weights(tmp_path, monkeypatch):
    results = {
        "cycles": ["G"], "n_participants": 10, "suggested_weights": {"steps": 1.5, "m10_activity": 0.5},
        "cv": {"scheme": "x", "covariates_only_r2": 0.3, "all_activity_r2": 0.31},
        "feature_to_metric": {"total_mims_day": "steps"}, "single_feature_delta_r2": {}, "permutation_r2_drop": {},
    }
    src, out = tmp_path / "r.json", tmp_path / "w.json"
    src.write_text(json.dumps(results))
    monkeypatch.setattr(sys, "argv", ["x", "--results", str(src), "--out", str(out)])
    with pytest.raises(SystemExit) as exit_info:
        runpy.run_path(str(ML_DIR / "scripts" / "write_activity_weights.py"), run_name="__main__")
    assert exit_info.value.code == 0
    assert load_metric_weights(out) == {"steps": 1.5, "m10_activity": 0.5}


def test_script_fails_cleanly_without_results(tmp_path, monkeypatch, capsys):
    monkeypatch.setattr(sys, "argv", ["x", "--results", str(tmp_path / "missing.json"), "--out", str(tmp_path / "w.json")])
    with pytest.raises(SystemExit) as exit_info:
        runpy.run_path(str(ML_DIR / "scripts" / "write_activity_weights.py"), run_name="__main__")
    assert exit_info.value.code == 1
    assert "run notebooks/nhanes_activity_cognition.ipynb first" in capsys.readouterr().err
