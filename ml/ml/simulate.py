"""Synthetic metric histories for development, tests and demos.

    python -m ml.simulate --days 90 --scenario decline --start-decline 45 --out file.json

Produces metrics valid against docs/schema/metric.json for every source, for one synthetic user
with a phone, a desktop computer (keyboard metrics only) and a simulated watch (`watch_virtual`). Values follow
weekday/weekend patterns with personal level offsets and day-to-day noise.

Scenarios (day numbers are 0-based; `--start-decline` is the event day for every scenario):
- healthy:   stable behaviour.
- decline:   from the event day, typing, walking, mobility, activity, sleep and phone-use patterns
             drift gradually (full effect after `--ramp-days`) and stay changed.
- cold:      one bad week from the event day (less movement, more sleep, slightly slower typing),
             then full recovery.
- new_phone: from the event day, phone typing shifts to a new level (new device or keyboard);
             desktop typing and all other signals are unchanged.

Everything is synthetic: no real person, text or location is involved.
"""

from __future__ import annotations

import argparse
import json
import sys
from dataclasses import dataclass
from datetime import date, datetime, time, timedelta, timezone

import numpy as np

from .catalogue import METRICS

SCENARIOS = ("healthy", "decline", "cold", "new_phone")

PHONE = ("sim-phone-01", "phone")
DESKTOP = ("sim-desktop-01", "desktop")
WATCH = ("sim-vwatch-01", "watch_virtual")


@dataclass(frozen=True)
class Profile:
    weekday: float
    weekend: float
    noise: float  # relative sd if mode == "mul", absolute sd if "add"
    mode: str = "mul"
    lo: float = 0.0
    hi: float | None = None


# (device, metric) -> typical values for an older adult. Sleep wake time is derived (see below).
PROFILES: dict[tuple[tuple[str, str], str], Profile] = {
    (PHONE, "hold_time_median_ms"): Profile(95, 96, 0.05),
    (PHONE, "flight_time_median_ms"): Profile(180, 186, 0.07),
    (PHONE, "flight_time_iqr_ms"): Profile(75, 78, 0.09),
    (PHONE, "backspace_rate"): Profile(0.060, 0.062, 0.10, hi=1),
    (PHONE, "keystrokes_count"): Profile(2600, 1900, 0.20),
    (DESKTOP, "hold_time_median_ms"): Profile(88, 88, 0.05),
    (DESKTOP, "flight_time_median_ms"): Profile(150, 152, 0.07),
    (DESKTOP, "flight_time_iqr_ms"): Profile(60, 62, 0.09),
    (DESKTOP, "backspace_rate"): Profile(0.045, 0.046, 0.10, hi=1),
    (DESKTOP, "keystrokes_count"): Profile(6500, 1100, 0.25),
    (PHONE, "cadence_spm"): Profile(106, 104, 0.025, hi=300),
    (PHONE, "step_interval_cv"): Profile(0.032, 0.033, 0.08, hi=1),
    (PHONE, "walking_minutes"): Profile(50, 70, 0.25, hi=1440),
    (PHONE, "max_distance_home_km"): Profile(8, 15, 0.45),
    (PHONE, "unique_places"): Profile(4, 5, 0.30),
    (PHONE, "time_at_home_ratio"): Profile(0.62, 0.52, 0.07, "add", 0.05, 0.98),
    (PHONE, "radius_of_gyration_km"): Profile(2.4, 4.5, 0.40),
    (WATCH, "sleep_duration_min"): Profile(420, 455, 25, "add", 120, 900),
    (WATCH, "sleep_onset_minutes_from_midnight"): Profile(-30, 10, 20, "add", -720, 720),
    (WATCH, "sleep_regularity"): Profile(82, 80, 3, "add", 0, 100),
    (WATCH, "steps"): Profile(7200, 8600, 0.20),
    (WATCH, "active_minutes"): Profile(42, 55, 0.25, hi=1440),
    (WATCH, "m10_activity"): Profile(620, 700, 0.15),
    (WATCH, "relative_amplitude"): Profile(0.90, 0.88, 0.025, "add", 0, 1),
    (PHONE, "night_screen_minutes"): Profile(6, 10, 5, "add", 0, 300),
    (PHONE, "daily_sessions"): Profile(58, 50, 0.12),
}
COUNT_METRICS = {name for name, spec in METRICS.items() if spec.unit == "count"}
KEYBOARD_DEVICES = (PHONE, DESKTOP)

# Effects at full intensity: relative change for "mul" profiles, absolute change for "add" ones.
_KEYBOARD_DECLINE = {
    "hold_time_median_ms": 0.22,
    "flight_time_median_ms": 0.35,
    "flight_time_iqr_ms": 0.45,
    "backspace_rate": 0.60,
    "keystrokes_count": -0.35,
}
DECLINE = {
    **{(dev, m): v for dev in KEYBOARD_DEVICES for m, v in _KEYBOARD_DECLINE.items()},
    (PHONE, "cadence_spm"): -0.07,
    (PHONE, "step_interval_cv"): 0.45,
    (PHONE, "walking_minutes"): -0.45,
    (PHONE, "max_distance_home_km"): -0.70,
    (PHONE, "unique_places"): -0.55,
    (PHONE, "time_at_home_ratio"): 0.25,
    (PHONE, "radius_of_gyration_km"): -0.70,
    (WATCH, "steps"): -0.50,
    (WATCH, "active_minutes"): -0.55,
    (WATCH, "m10_activity"): -0.40,
    (WATCH, "relative_amplitude"): -0.08,
    (WATCH, "sleep_duration_min"): 45,
    (WATCH, "sleep_onset_minutes_from_midnight"): -40,
    (WATCH, "sleep_regularity"): -12,
    (PHONE, "night_screen_minutes"): 15,
    (PHONE, "daily_sessions"): -0.30,
}
COLD = {
    **{(dev, "flight_time_median_ms"): 0.08 for dev in KEYBOARD_DEVICES},
    **{(dev, "keystrokes_count"): -0.30 for dev in KEYBOARD_DEVICES},
    (PHONE, "cadence_spm"): -0.05,
    (PHONE, "walking_minutes"): -0.60,
    (PHONE, "max_distance_home_km"): -0.80,
    (PHONE, "unique_places"): -0.70,
    (PHONE, "time_at_home_ratio"): 0.33,
    (PHONE, "radius_of_gyration_km"): -0.80,
    (WATCH, "steps"): -0.60,
    (WATCH, "active_minutes"): -0.70,
    (WATCH, "m10_activity"): -0.50,
    (WATCH, "relative_amplitude"): -0.10,
    (WATCH, "sleep_duration_min"): 80,
    (WATCH, "sleep_onset_minutes_from_midnight"): -30,
    (WATCH, "sleep_regularity"): -15,
    (PHONE, "night_screen_minutes"): 10,
}
NEW_PHONE = {
    (PHONE, "hold_time_median_ms"): 0.25,
    (PHONE, "flight_time_median_ms"): 0.30,
    (PHONE, "flight_time_iqr_ms"): 0.20,
    (PHONE, "backspace_rate"): 0.50,
}
COLD_DAYS = 7


def simulate(
    days: int = 90,
    scenario: str = "healthy",
    start_decline: int | None = None,
    *,
    start_date: date | None = None,
    user_id: str = "sim-user-001",
    seed: int = 0,
    ramp_days: int = 14,
    keyboard_window: str = "day",
) -> list[dict]:
    """Return a list of schema-valid metric dicts covering `days` consecutive days."""
    if scenario not in SCENARIOS:
        raise ValueError(f"unknown scenario {scenario!r}; choose from {', '.join(SCENARIOS)}")
    if days < 1:
        raise ValueError("days must be >= 1")
    if keyboard_window not in ("day", "hour"):
        raise ValueError("keyboard_window must be 'day' or 'hour'")
    event = days // 2 if start_decline is None else start_decline
    start = start_date or (date.today() - timedelta(days=days))
    rng = np.random.default_rng(seed)
    # Personal level: everyone's baseline is a little different.
    level = {key: 1 + rng.normal(0, 0.06) for key in PROFILES}

    rows: list[dict] = []
    for t in range(days):
        day = start + timedelta(days=t)
        weekend = day.weekday() >= 5
        effects = _effects(scenario, t, event, ramp_days)
        values: dict[tuple, float] = {}
        for key, p in PROFILES.items():
            mean = (p.weekend if weekend else p.weekday) * (level[key] if p.mode == "mul" else 1)
            if p.mode == "add" and key[1] in ("sleep_duration_min", "sleep_regularity"):
                mean *= level[key]
            effect = effects.get(key, 0.0)
            if p.mode == "mul":
                v = mean * (1 + effect) * (1 + rng.normal(0, p.noise))
            else:
                v = mean + effect + rng.normal(0, p.noise)
            values[key] = float(np.clip(v, p.lo, p.hi if p.hi is not None else np.inf))
        # Wake time is consistent with onset + duration + time awake in bed.
        wake = values[(WATCH, "sleep_onset_minutes_from_midnight")] + values[(WATCH, "sleep_duration_min")] + rng.normal(25, 8)
        values[(WATCH, "wake_minutes_from_midnight")] = float(np.clip(wake, 0, 1440))

        for (device, name), v in values.items():
            if name in COUNT_METRICS:
                v = float(round(v))
            if METRICS[name].source == "keyboard" and keyboard_window == "hour":
                rows.extend(_hourly_keyboard(user_id, device, name, v, day, rng))
            else:
                rows.append(_row(user_id, device, name, round(v, 4), day))
    if keyboard_window == "hour":
        rows = _fix_hourly_counts(rows)
    rows.sort(key=lambda r: (r["date"], r["device_id"], r["source"], r["metric"], r.get("hour", -1)))
    return rows


def _effects(scenario: str, t: int, event: int, ramp_days: int) -> dict:
    if scenario == "decline" and t >= event:
        f = min(1.0, (t - event + 1) / max(ramp_days, 1))
        return {k: v * f for k, v in DECLINE.items()}
    if scenario == "cold" and event <= t < event + COLD_DAYS:
        return COLD
    if scenario == "new_phone" and t >= event:
        return NEW_PHONE
    return {}


def _row(user_id, device, name, value, day, hour=None):
    spec = METRICS[name]
    if hour is not None:
        created = datetime.combine(day, time(hour)) + timedelta(hours=1, seconds=5)
    elif spec.source == "sleep":
        created = datetime.combine(day, time(7, 30))
    else:
        created = datetime.combine(day + timedelta(days=1), time(2, 0))
    row = {
        "user_id": user_id,
        "device_id": device[0],
        "device_type": device[1],
        "source": spec.source,
        "metric": name,
        "value": value,
        "unit": spec.unit,
        "window": "hour" if hour is not None else "day",
        "date": day.isoformat(),
    }
    if hour is not None:
        row["hour"] = hour
    row["created_at"] = created.replace(tzinfo=timezone.utc).isoformat().replace("+00:00", "Z")
    return row


_TYPING_HOURS = np.arange(8, 23)
_TYPING_WEIGHTS = np.exp(-0.5 * ((_TYPING_HOURS - 14) / 4.0) ** 2)


def _hourly_keyboard(user_id, device, name, daily_value, day, rng):
    """Split one day's keyboard value into hourly rows (counts later made consistent)."""
    out = []
    share = _TYPING_WEIGHTS / _TYPING_WEIGHTS.sum()
    for h, w in zip(_TYPING_HOURS, share):
        if name == "keystrokes_count":
            v = float(round(daily_value * w))
            if v <= 0:
                continue
        else:
            v = daily_value * (1 + rng.normal(0, 0.04))
            if METRICS[name].unit == "ratio":
                v = min(max(v, 0.0), 1.0)
            v = round(v, 4)
        out.append(_row(user_id, device, name, v, day, int(h)))
    return out


def _fix_hourly_counts(rows):
    """Drop timing rows for hours where no keystrokes were generated."""
    hours_with_keys = {(r["device_id"], r["date"], r["hour"]) for r in rows if r["metric"] == "keystrokes_count" and r.get("hour") is not None}
    return [
        r
        for r in rows
        if r.get("hour") is None or r["metric"] == "keystrokes_count" or (r["device_id"], r["date"], r["hour"]) in hours_with_keys
    ]


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(prog="python -m ml.simulate", description=__doc__.split("\n\n")[0])
    ap.add_argument("--days", type=int, default=90)
    ap.add_argument("--scenario", choices=SCENARIOS, default="healthy")
    ap.add_argument("--start-decline", "--event-day", dest="start_decline", type=int, default=None,
                    help="0-based day the scenario's event starts (default: days // 2)")
    ap.add_argument("--start-date", type=date.fromisoformat, default=None,
                    help="first date YYYY-MM-DD (default: today minus --days)")
    ap.add_argument("--user-id", default="sim-user-001")
    ap.add_argument("--seed", type=int, default=0)
    ap.add_argument("--ramp-days", type=int, default=14, help="days until a decline reaches full effect")
    ap.add_argument("--keyboard-window", choices=("day", "hour"), default="day",
                    help="'hour' mimics real keyboard producers; 'day' keeps files small")
    ap.add_argument("--out", default="-", help="output file (default: stdout)")
    args = ap.parse_args(argv)

    rows = simulate(
        args.days, args.scenario, args.start_decline, start_date=args.start_date, user_id=args.user_id,
        seed=args.seed, ramp_days=args.ramp_days, keyboard_window=args.keyboard_window,
    )
    text = dump(rows)
    if args.out == "-":
        sys.stdout.write(text)
    else:
        with open(args.out, "w", encoding="utf-8", newline="\n") as f:
            f.write(text)
        print(f"wrote {len(rows)} metrics to {args.out}", file=sys.stderr)
    return 0


def dump(rows: list[dict]) -> str:
    """JSON array with one metric per line (compact but diff-friendly)."""
    return "[\n" + ",\n".join(json.dumps(r, separators=(", ", ": ")) for r in rows) + "\n]\n"


if __name__ == "__main__":
    raise SystemExit(main())
