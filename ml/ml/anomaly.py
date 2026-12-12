"""Secondary anomaly signal: days that look unusual for this person.

A per-user Isolation Forest over daily feature vectors. Each feature is one (device, metric)
z-score against that person's own baseline (baseline days included), so the model learns what a
normal day looks like for this person, whichever direction a value moves.

Informational only: it never sets or changes `alert`. It can help a family member or clinician
see that, for example, one bad week stood out, without that week counting as a sustained change.
"""

from __future__ import annotations

from collections.abc import Iterable, Mapping

import numpy as np
import pandas as pd
from sklearn.ensemble import IsolationForest

from .config import IndexConfig
from .index import Analysis, analyse

Z_CLIP = 10.0
RANDOM_STATE = 0


def unusual_days(metrics: Iterable[Mapping], user_id: str, config: IndexConfig | None = None) -> list[dict]:
    """[{"date": "YYYY-MM-DD", "anomaly_score": float}, ...] sorted by date; higher = more unusual."""
    cfg = config if config is not None else IndexConfig.from_env()
    return unusual_days_from_analysis(analyse(metrics, user_id, cfg))


def daily_features(a: Analysis) -> pd.DataFrame:
    """Rows = dates, columns = "<device>/<metric>" raw z-scores; missing values = 0 (at baseline)."""
    s = a.scored
    if s.empty:
        return pd.DataFrame()
    s = s[s["z"].notna()]
    if s.empty:
        return pd.DataFrame()
    key = s["device_id"].astype(str) + "/" + s["metric"].astype(str)
    wide = s.assign(key=key).pivot_table(index="date", columns="key", values="z", aggfunc="mean")
    return wide.clip(-Z_CLIP, Z_CLIP).fillna(0.0).sort_index()


def unusual_days_from_analysis(a: Analysis) -> list[dict]:
    cfg = a.config
    x = daily_features(a)
    if len(x) < cfg.anomaly_min_days or x.shape[1] == 0:
        return []
    model = IsolationForest(
        n_estimators=200,
        contamination=cfg.anomaly_contamination,
        random_state=RANDOM_STATE,
    )
    flags = model.fit_predict(x.to_numpy())
    scores = -model.score_samples(x.to_numpy())  # higher = more unusual
    out = pd.DataFrame({"date": x.index, "flag": flags == -1, "score": scores})
    since = a.as_of - pd.Timedelta(days=cfg.anomaly_lookback_days - 1)
    out = out[out["flag"] & (out["date"] >= since)]
    return [
        {"date": d.date().isoformat(), "anomaly_score": round(float(sc), 3)}
        for d, sc in zip(out["date"], out["score"])
    ]
