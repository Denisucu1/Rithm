import pytest

from ml.config import DEFAULT_CONFIG, IndexConfig


def test_contract_defaults():
    c = DEFAULT_CONFIG
    assert (c.baseline_days, c.z_threshold, c.min_sources_for_alert, c.min_consecutive_days) == (14, -1.5, 2, 21)
    assert (c.min_keystrokes_per_day, c.min_std_fraction) == (200, 0.05)


def test_from_env_overrides():
    c = IndexConfig.from_env({"RITM_Z_THRESHOLD": "-2", "RITM_MIN_CONSECUTIVE_DAYS": "14", "OTHER": "x"})
    assert c.z_threshold == -2.0
    assert c.min_consecutive_days == 14
    assert c.baseline_days == 14


def test_from_env_rejects_garbage():
    with pytest.raises(ValueError, match="RITM_BASELINE_DAYS"):
        IndexConfig.from_env({"RITM_BASELINE_DAYS": "fourteen"})


def test_config_is_immutable():
    with pytest.raises(Exception):
        DEFAULT_CONFIG.z_threshold = 0  # type: ignore[misc]
    assert DEFAULT_CONFIG.with_overrides(z_threshold=-2).z_threshold == -2
