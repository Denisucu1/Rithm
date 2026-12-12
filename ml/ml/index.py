"""Change index and multi-signal alert rule: docs/contract.md sections 5.2-5.3.

Ritm flags changes and recommends a consultation. Nothing here names a condition.
"""

from __future__ import annotations

from collections.abc import Iterable, Mapping
from dataclasses import dataclass

import numpy as np
import pandas as pd

from .baseline import compute_baselines, score_daily
from .catalogue import SOURCE_LABELS, SOURCES
from .config import IndexConfig
from .daily import load_rows, to_daily


@dataclass(frozen=True)
class Analysis:
    """Intermediate results, shared by compute_index, the anomaly signal and the simulator tests."""

    config: IndexConfig
    as_of: pd.Timestamp | None
    daily: pd.DataFrame  # one value per (device, metric, date)
    baselines: pd.DataFrame  # one row per (device, metric)
    scored: pd.DataFrame  # daily + z / z_adj / scored
    source_daily: pd.DataFrame  # columns: source, date, z (scored days only)
    timeline: pd.DataFrame  # one row per calendar date: z_<src>, streak_<src>, alert


def analyse(metrics: Iterable[Mapping], user_id: str, config: IndexConfig) -> Analysis:
    rows = load_rows(metrics, user_id)
    as_of = rows["date"].max() if not rows.empty else None
    daily = to_daily(rows, config)
    baselines = compute_baselines(daily, config)
    scored = score_daily(daily, config, baselines)
    source_daily = source_z_by_day(scored, config.metric_weights)
    timeline = alert_timeline(source_daily, as_of, config)
    return Analysis(config, as_of, daily, baselines, scored, source_daily, timeline)


def source_z_by_day(scored: pd.DataFrame, metric_weights: Mapping[str, float] | None = None) -> pd.DataFrame:
    """Source z for a day = mean of z_adj over that source's scored metrics and devices.

    With `metric_weights` (opt-in, not in the contract yet) it is a weighted mean; unlisted metrics
    weigh 1, and a day whose weights sum to 0 falls back to the plain mean.
    """
    s = scored[scored["scored"]] if not scored.empty else scored
    if s.empty:
        return pd.DataFrame(columns=["source", "date", "z"])
    if not metric_weights:
        out = s.groupby(["source", "date"], as_index=False)["z_adj"].mean()
        return out.rename(columns={"z_adj": "z"})
    w = s["metric"].map(dict(metric_weights)).fillna(1.0).astype(float)
    g = s.assign(w=w, wz=w * s["z_adj"]).groupby(["source", "date"], as_index=False).agg(
        wz=("wz", "sum"), w=("w", "sum"), mean=("z_adj", "mean")
    )
    g["z"] = np.where(g["w"] > 0, g["wz"] / g["w"].where(g["w"] > 0, 1.0), g["mean"])
    return g[["source", "date", "z"]]


def alert_timeline(source_daily: pd.DataFrame, as_of: pd.Timestamp | None, config: IndexConfig) -> pd.DataFrame:
    """Per calendar day: each source's z and run length of consecutive days with z <= threshold.

    A day with no z for a source resets that source's run (contract 5.3). `alert` on day D is what
    compute_index returns for data ending on D.
    """
    if as_of is None or source_daily.empty:
        return pd.DataFrame(columns=["date", "n_low_sources", "alert"])
    dates = pd.date_range(source_daily["date"].min(), as_of, freq="D")
    wide = source_daily.pivot(index="date", columns="source", values="z").reindex(dates)
    out = pd.DataFrame(index=dates)
    low_runs = []
    for src in SOURCES:
        if src not in wide:
            continue
        z = wide[src].to_numpy(dtype=float)
        low = np.nan_to_num(z, nan=np.inf) <= config.z_threshold
        streak = np.zeros(len(z), dtype=int)
        run = 0
        for i, is_low in enumerate(low):
            run = run + 1 if is_low else 0
            streak[i] = run
        out[f"z_{src}"] = z
        out[f"streak_{src}"] = streak
        low_runs.append(streak >= config.min_consecutive_days)
    out["n_low_sources"] = np.sum(low_runs, axis=0) if low_runs else 0
    out["alert"] = out["n_low_sources"] >= config.min_sources_for_alert
    return out.rename_axis("date").reset_index()


def compute_index(metrics: list[dict], user_id: str, *, config: IndexConfig | None = None) -> dict:
    """Change index for one user (docs/contract.md section 5).

    Returns exactly {"score", "signals", "alert", "reason", "baseline_ready"}, valid against
    docs/schema/index.json. With `config.include_unusual_days` an informational "unusual_days"
    list is added; it never affects `alert`. Pure apart from reading RITM_* environment defaults when `config`
    is None. Never raises on valid input, including an empty list.
    """
    cfg = config if config is not None else IndexConfig.from_env()
    a = analyse(metrics, user_id, cfg)
    result = build_result(a)
    if cfg.include_unusual_days:
        # Opt-in extra key, informational only (see ml/CONTRACT_CHANGE_REQUEST.md).
        from .anomaly import unusual_days_from_analysis

        result["unusual_days"] = unusual_days_from_analysis(a)
    return result


def build_result(a: Analysis) -> dict:
    cfg = a.config
    signals = latest_signals(a.source_daily)
    score = _round(float(np.mean(list(signals.values())))) if signals else 0.0
    ready_sources = set(a.baselines.loc[a.baselines["ready"].astype(bool), "source"]) if not a.baselines.empty else set()
    baseline_ready = len(ready_sources) >= cfg.min_sources_for_alert

    streaks = current_streaks(a.timeline)
    alert = bool(a.timeline["alert"].iloc[-1]) if not a.timeline.empty else False
    alert = alert and baseline_ready

    if not baseline_ready:
        reason = _baseline_reason(a.baselines, cfg)
    elif alert:
        reason = _alert_reason(streaks, cfg)
    else:
        reason = _no_alert_reason(streaks)
    return {
        "score": score,
        "signals": signals,
        "alert": alert,
        "reason": reason,
        "baseline_ready": baseline_ready,
    }


def latest_signals(source_daily: pd.DataFrame) -> dict[str, float]:
    """Each source's z on its latest scored day, in catalogue order."""
    if source_daily.empty:
        return {}
    last = source_daily.sort_values("date").groupby("source")["z"].last()
    return {src: _round(float(last[src])) for src in SOURCES if src in last.index}


def current_streaks(timeline: pd.DataFrame) -> dict[str, int]:
    if timeline.empty:
        return {}
    last = timeline.iloc[-1]
    return {src: int(last[f"streak_{src}"]) for src in SOURCES if f"streak_{src}" in timeline}


def _round(x: float) -> float:
    r = round(x, 2)
    return 0.0 if r == 0 else r  # no "-0.0" in JSON


def _label(src: str) -> str:
    return f"{SOURCE_LABELS[src]} ({src})"


def _join(items: list[str]) -> str:
    return items[0] if len(items) == 1 else ", ".join(items[:-1]) + " and " + items[-1]


def _cap(text: str) -> str:
    return text[:1].upper() + text[1:]


def _baseline_reason(baselines: pd.DataFrame, cfg: IndexConfig) -> str:
    need = cfg.min_sources_for_alert
    if baselines.empty:
        return f"Building a personal baseline: 0 of {cfg.baseline_days} days collected."
    days_per_source = (
        baselines.groupby("source")["n_days"].max().sort_values(ascending=False) if not baselines.empty else pd.Series(dtype=int)
    )
    if len(days_per_source) < need:
        return (
            f"Building a personal baseline: waiting for at least {need} kind{'s' if need > 1 else ''} of signal "
            f"(have {len(days_per_source)})."
        )
    days = int(min(cfg.baseline_days, days_per_source.iloc[need - 1]))
    return f"Building a personal baseline: {days} of {cfg.baseline_days} days collected."


def _alert_reason(streaks: dict[str, int], cfg: IndexConfig) -> str:
    low = sorted(
        (s for s, n in streaks.items() if n >= cfg.min_consecutive_days),
        key=lambda s: (-streaks[s], SOURCES.index(s)),
    )
    # The multi-signal run has lasted as long as the shortest of the top `min_sources` runs.
    days = streaks[low[cfg.min_sources_for_alert - 1]]
    together = "both" if len(low) == 2 else "all"
    return (
        f"{_cap(_join([_label(s) for s in low]))} have {together} stayed well below this person's usual "
        f"range for {days} consecutive days. We recommend a consultation with a doctor."
    )


def _no_alert_reason(streaks: dict[str, int]) -> str:
    base = "No sustained change across signals."
    longest = max(streaks.items(), key=lambda kv: kv[1], default=(None, 0))
    if longest[1] >= 3:
        src, n = longest
        return f"{base} {_cap(_label(src))} has been below the usual range for {n} days."
    return base
