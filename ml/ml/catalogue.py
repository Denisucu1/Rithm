"""Metric catalogue mirroring docs/contract.md section 3 and docs/schema/metric.json.

The contract is the source of truth; tests/test_catalogue.py fails if this module drifts from
docs/schema/metric.json.
"""

from __future__ import annotations

from dataclasses import dataclass
from enum import Enum


class Direction(str, Enum):
    """How a change relates to cognition, relative to the personal baseline."""

    HIGHER_BETTER = "higher_better"  # a decrease is a concerning change
    HIGHER_WORSE = "higher_worse"  # an increase is a concerning change
    DEVIATION = "deviation"  # a change in either direction is a concerning change


SOURCES: tuple[str, ...] = ("keyboard", "gait", "gps", "sleep", "activity", "screen")
DEVICE_TYPES: tuple[str, ...] = ("phone", "desktop", "watch", "watch_virtual")

# Sources where watch data (via Health Connect) takes precedence over phone estimates.
WATCH_PRIORITY_SOURCES: frozenset[str] = frozenset({"sleep", "activity"})
# Lower rank wins (docs/contract.md section 5.1).
DEVICE_PRIORITY: dict[str, int] = {"watch": 0, "watch_virtual": 1, "phone": 2, "desktop": 3}

# Plain-English names used in user-facing `reason` strings.
SOURCE_LABELS: dict[str, str] = {
    "keyboard": "typing rhythm",
    "gait": "walking",
    "gps": "mobility",
    "sleep": "sleep",
    "activity": "daily activity",
    "screen": "phone use",
}


@dataclass(frozen=True)
class MetricSpec:
    name: str
    source: str
    unit: str
    direction: Direction
    windows: tuple[str, ...]


def _m(name: str, source: str, unit: str, direction: Direction, windows: tuple[str, ...] = ("day",)) -> MetricSpec:
    return MetricSpec(name, source, unit, direction, windows)


_HB, _HW, _DV = Direction.HIGHER_BETTER, Direction.HIGHER_WORSE, Direction.DEVIATION
_HD = ("hour", "day")

METRICS: dict[str, MetricSpec] = {
    m.name: m
    for m in (
        _m("hold_time_median_ms", "keyboard", "ms", _HW, _HD),
        _m("flight_time_median_ms", "keyboard", "ms", _HW, _HD),
        _m("flight_time_iqr_ms", "keyboard", "ms", _HW, _HD),
        _m("backspace_rate", "keyboard", "ratio", _HW, _HD),
        _m("keystrokes_count", "keyboard", "count", _HB, _HD),
        _m("cadence_spm", "gait", "steps_per_min", _HB),
        _m("step_interval_cv", "gait", "ratio", _HW),
        _m("walking_minutes", "gait", "min", _HB),
        _m("max_distance_home_km", "gps", "km", _HB),
        _m("unique_places", "gps", "count", _HB),
        _m("time_at_home_ratio", "gps", "ratio", _HW),
        _m("radius_of_gyration_km", "gps", "km", _HB),
        _m("sleep_duration_min", "sleep", "min", _DV),
        _m("sleep_onset_minutes_from_midnight", "sleep", "min", _DV),
        _m("wake_minutes_from_midnight", "sleep", "min", _DV),
        _m("sleep_regularity", "sleep", "index", _HB),
        _m("steps", "activity", "count", _HB),
        _m("active_minutes", "activity", "min", _HB),
        _m("m10_activity", "activity", "steps_per_hour", _HB),
        _m("relative_amplitude", "activity", "ratio", _HB),
        _m("night_screen_minutes", "screen", "min", _HW),
        _m("daily_sessions", "screen", "count", _HB),
    )
}

KEYBOARD_COUNT_METRIC = "keystrokes_count"


def metrics_for_source(source: str) -> list[MetricSpec]:
    return [m for m in METRICS.values() if m.source == source]


def adjust_sign(z: float, direction: Direction) -> float:
    """Sign-adjust a raw z-score so that negative always means a concerning change."""
    if direction is Direction.HIGHER_BETTER:
        return z
    if direction is Direction.HIGHER_WORSE:
        return -z
    return -abs(z)
