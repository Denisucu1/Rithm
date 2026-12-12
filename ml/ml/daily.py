"""From raw metric dicts to one value per (device, metric, date): docs/contract.md section 5.1.

Steps, in order:
1. Keep valid rows of the requested user; collapse duplicate identities (last write wins).
2. Source priority for sleep/activity: watch > watch_virtual > phone, per (metric, date).
3. Keyboard hourly -> daily: a day row wins; otherwise keystrokes are summed and every other
   keyboard metric is the keystroke-weighted mean of its hourly values.
4. Quality gate: keyboard days under `min_keystrokes_per_day` (or without a keystroke count)
   are dropped for all keyboard metrics of that device.
"""

from __future__ import annotations

import math
from collections.abc import Iterable, Mapping
from datetime import date as Date

import numpy as np
import pandas as pd

from .catalogue import DEVICE_PRIORITY, KEYBOARD_COUNT_METRIC, METRICS, WATCH_PRIORITY_SOURCES
from .config import IndexConfig

RAW_COLUMNS = ["device_id", "device_type", "source", "metric", "window", "date", "hour", "value", "created_at"]
DAILY_COLUMNS = ["device_id", "device_type", "source", "metric", "date", "value"]


def load_rows(metrics: Iterable[Mapping], user_id: str) -> pd.DataFrame:
    """Valid rows for `user_id`, one per metric identity. Invalid rows are skipped, never raised."""
    rows = []
    for m in metrics or ():
        if not isinstance(m, Mapping) or m.get("user_id") != user_id:
            continue
        spec = METRICS.get(m.get("metric"))
        if spec is None:
            continue
        value = m.get("value")
        if isinstance(value, bool) or not isinstance(value, (int, float)) or not math.isfinite(value):
            continue
        window = m.get("window")
        if window not in spec.windows:
            continue
        try:
            day = Date.fromisoformat(str(m.get("date")))
        except ValueError:
            continue
        hour = -1
        if window == "hour":
            hour = m.get("hour")
            if isinstance(hour, bool) or not isinstance(hour, int) or not 0 <= hour <= 23:
                continue
        rows.append(
            {
                "device_id": str(m.get("device_id", "")),
                "device_type": str(m.get("device_type", "phone")),
                "source": spec.source,
                "metric": spec.name,
                "window": window,
                "date": pd.Timestamp(day),
                "hour": hour,
                "value": float(value),
                "created_at": pd.to_datetime(m.get("created_at"), utc=True, errors="coerce"),
            }
        )
    df = pd.DataFrame(rows, columns=RAW_COLUMNS)
    if df.empty:
        return df
    # Upsert semantics: last write wins per identity (by created_at, then input order).
    df["_order"] = np.arange(len(df))
    df = df.sort_values(["created_at", "_order"], na_position="first", kind="stable")
    df = df.drop_duplicates(["device_id", "metric", "window", "date", "hour"], keep="last")
    return df.drop(columns="_order").sort_values(["date", "device_id", "metric", "hour"]).reset_index(drop=True)


def to_daily(rows: pd.DataFrame, config: IndexConfig) -> pd.DataFrame:
    """One value per (device_id, metric, date) after priority, aggregation and quality gate."""
    if rows.empty:
        return pd.DataFrame(columns=DAILY_COLUMNS)
    keyboard = _keyboard_daily(rows[rows["source"] == "keyboard"], config)
    other = _apply_priority(rows[(rows["source"] != "keyboard") & (rows["window"] == "day")])
    daily = pd.concat([keyboard, other[DAILY_COLUMNS]], ignore_index=True)
    return daily.sort_values(["date", "source", "metric", "device_id"]).reset_index(drop=True)


def _apply_priority(day_rows: pd.DataFrame) -> pd.DataFrame:
    if day_rows.empty:
        return day_rows
    rank = day_rows["device_type"].map(DEVICE_PRIORITY).fillna(len(DEVICE_PRIORITY))
    applies = day_rows["source"].isin(WATCH_PRIORITY_SOURCES)
    best = rank.groupby([day_rows["metric"], day_rows["date"]]).transform("min")
    return day_rows[~applies | (rank == best)]


def _keyboard_daily(kb: pd.DataFrame, config: IndexConfig) -> pd.DataFrame:
    if kb.empty:
        return pd.DataFrame(columns=DAILY_COLUMNS)
    day = kb[kb["window"] == "day"]
    hourly = kb[kb["window"] == "hour"]

    # A day row for (device, metric, date) wins over that key's hourly rows.
    day_keys = pd.MultiIndex.from_frame(day[["device_id", "metric", "date"]])
    hourly = hourly[~pd.MultiIndex.from_frame(hourly[["device_id", "metric", "date"]]).isin(day_keys)]

    parts = [day[DAILY_COLUMNS]]
    if not hourly.empty:
        parts.append(_combine_hourly(hourly))
    daily = pd.concat(parts, ignore_index=True)

    # Quality gate on the day's keystroke count per device.
    counts = daily[daily["metric"] == KEYBOARD_COUNT_METRIC].set_index(["device_id", "date"])["value"]
    valid = counts[counts >= config.min_keystrokes_per_day].index
    keep = pd.MultiIndex.from_frame(daily[["device_id", "date"]]).isin(valid)
    return daily[keep]


def _combine_hourly(hourly: pd.DataFrame) -> pd.DataFrame:
    keys = ["device_id", "date", "hour"]
    weights = (
        hourly[hourly["metric"] == KEYBOARD_COUNT_METRIC]
        .set_index(keys)["value"]
        .rename("weight")
    )
    h = hourly.join(weights, on=keys)
    is_count = h["metric"] == KEYBOARD_COUNT_METRIC

    group = ["device_id", "device_type", "source", "metric", "date"]
    summed = h[is_count].groupby(group, as_index=False)["value"].sum()

    rest = h[~is_count].copy()
    # Hours without a usable count get weight 1; a group whose weights are all zero falls back to
    # the plain mean.
    rest["weight"] = rest["weight"].fillna(1.0).clip(lower=0.0)
    rest["wv"] = rest["value"] * rest["weight"]
    agg = rest.groupby(group, as_index=False).agg(wv=("wv", "sum"), w=("weight", "sum"), mean=("value", "mean"))
    agg["value"] = np.where(agg["w"] > 0, agg["wv"] / agg["w"].where(agg["w"] > 0, 1.0), agg["mean"])
    return pd.concat([summed[DAILY_COLUMNS], agg[DAILY_COLUMNS]], ignore_index=True)
