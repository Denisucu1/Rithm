"""Optional per-metric weights inside a source (default: none, i.e. the contract's plain mean).

The committed `ml/config/activity_weights.json` holds weights for activity metrics suggested by
notebooks/nhanes_activity_cognition.ipynb. Enable with `IndexConfig().with_activity_weights()` or
`RITM_ACTIVITY_WEIGHTS=default` (or a path to another weights file).
"""

from __future__ import annotations

import json
import math
from pathlib import Path

from .catalogue import METRICS

ML_DIR = Path(__file__).resolve().parents[1]
DEFAULT_ACTIVITY_WEIGHTS = ML_DIR / "config" / "activity_weights.json"


def load_metric_weights(path: str | Path | None = None) -> dict[str, float]:
    """Read {"weights": {metric: weight}} from a weights file and check it against the catalogue."""
    p = Path(path) if path else DEFAULT_ACTIVITY_WEIGHTS
    with open(p, encoding="utf-8") as f:
        data = json.load(f)
    weights = data.get("weights")
    if not isinstance(weights, dict) or not weights:
        raise ValueError(f"{p}: 'weights' must be a non-empty object")
    out = {}
    for metric, w in weights.items():
        if metric not in METRICS:
            raise ValueError(f"{p}: unknown metric {metric!r}")
        if isinstance(w, bool) or not isinstance(w, (int, float)) or not math.isfinite(w) or w < 0:
            raise ValueError(f"{p}: weight for {metric!r} must be a finite number >= 0")
        out[metric] = float(w)
    return out
