"""Personal baselines and direction-adjusted z-scores: docs/contract.md section 5.2.

Baseline = the first `baseline_days` days with data for each (user, device, metric): mean `mu`
and sample standard deviation `sigma`, floored at max(min_std_fraction * |mu|, 1e-6).
z = (x - mu) / sigma, then sign-adjusted so that negative always means a concerning change.
Days inside the baseline window are not scored; a key with fewer than `baseline_days` days has no
baseline and is not scored.
"""

from __future__ import annotations

import numpy as np
import pandas as pd

from .catalogue import METRICS, Direction
from .config import IndexConfig

_KEY = ["device_id", "metric"]
SIGMA_EPS = 1e-6

BASELINE_COLUMNS = ["device_id", "metric", "source", "mu", "sigma", "n_days", "ready"]


def compute_baselines(daily: pd.DataFrame, config: IndexConfig) -> pd.DataFrame:
    """One row per (device_id, metric) with mu, sigma, n_days (days with data so far) and ready."""
    if daily.empty:
        return pd.DataFrame(columns=BASELINE_COLUMNS)
    d = _with_day_index(daily)
    n_days = d.groupby(_KEY)["day_index"].size().rename("n_days")
    window = d[d["day_index"] < config.baseline_days]
    stats = window.groupby(_KEY).agg(source=("source", "first"), mu=("value", "mean"), sigma=("value", "std"))
    out = stats.join(n_days).reset_index()
    out["ready"] = out["n_days"] >= config.baseline_days
    out["sigma"] = _floored_sigma(out["mu"], out["sigma"], config)
    out.loc[~out["ready"], ["mu", "sigma"]] = np.nan
    return out[BASELINE_COLUMNS]


def score_daily(daily: pd.DataFrame, config: IndexConfig, baselines: pd.DataFrame | None = None) -> pd.DataFrame:
    """Daily rows plus `z`, `z_adj`, `in_baseline` and `scored` columns.

    `z`/`z_adj` are also filled for baseline days of ready keys (useful for anomaly features);
    only rows with `scored == True` count for the change index.
    """
    if daily.empty:
        return daily.assign(day_index=[], z=[], z_adj=[], in_baseline=[], scored=[])
    if baselines is None:
        baselines = compute_baselines(daily, config)
    d = _with_day_index(daily).merge(baselines[_KEY + ["mu", "sigma", "ready"]], on=_KEY, how="left")
    d["ready"] = d["ready"].fillna(False).astype(bool)
    d["z"] = (d["value"] - d["mu"]) / d["sigma"]
    d["z_adj"] = adjust_sign_series(d["z"], d["metric"])
    d["in_baseline"] = d["day_index"] < config.baseline_days
    d["scored"] = d["ready"] & ~d["in_baseline"] & d["z_adj"].notna()
    return d.drop(columns=["mu", "sigma", "ready"])


def adjust_sign_series(z: pd.Series, metric: pd.Series) -> pd.Series:
    # Compare plain strings: pandas may store str-Enum members as strings.
    direction = metric.map({name: spec.direction.value for name, spec in METRICS.items()})
    worse = (direction == Direction.HIGHER_WORSE.value).to_numpy()
    dev = (direction == Direction.DEVIATION.value).to_numpy()
    zz = z.to_numpy(dtype=float)
    return pd.Series(np.where(worse, -zz, np.where(dev, -np.abs(zz), zz)), index=z.index)


def _with_day_index(daily: pd.DataFrame) -> pd.DataFrame:
    d = daily.sort_values(_KEY + ["date"]).reset_index(drop=True)
    d["day_index"] = d.groupby(_KEY).cumcount()
    return d


def _floored_sigma(mu: pd.Series, sigma: pd.Series, config: IndexConfig) -> pd.Series:
    floor = np.maximum(config.min_std_fraction * mu.abs(), SIGMA_EPS)
    return np.maximum(sigma.fillna(0.0), floor)
