"""Configurable thresholds (docs/contract.md section 5.4).

Defaults follow the contract. Override with environment variables via `IndexConfig.from_env()`
or by constructing an `IndexConfig` and passing it as `compute_index(..., config=...)`.
"""

from __future__ import annotations

import os
from dataclasses import dataclass, fields, replace
from pathlib import Path
from typing import Mapping

_ENV_PREFIX = "RITM_"


@dataclass(frozen=True)
class IndexConfig:
    # Contract section 5.4
    baseline_days: int = 14
    z_threshold: float = -1.5
    min_sources_for_alert: int = 2
    min_consecutive_days: int = 21
    min_keystrokes_per_day: int = 200
    min_std_fraction: float = 0.05

    # Secondary anomaly signal (ml/anomaly.py). Informational only: never affects `alert`.
    # Off by default because docs/schema/index.json does not allow extra keys yet
    # (see ml/CONTRACT_CHANGE_REQUEST.md).
    include_unusual_days: bool = False
    anomaly_contamination: float = 0.05
    anomaly_min_days: int = 28
    anomaly_lookback_days: int = 30

    # Optional weights for metrics within a source (metric -> weight; unlisted metrics weigh 1).
    # None = the contract's plain mean. See ml/weights.py and ml/CONTRACT_CHANGE_REQUEST.md.
    metric_weights: Mapping[str, float] | None = None

    def with_activity_weights(self, path: str | Path | None = None) -> "IndexConfig":
        """Copy of this config using the NHANES-derived activity weights (or another file)."""
        from .weights import load_metric_weights

        return replace(self, metric_weights=load_metric_weights(path))

    def with_overrides(self, **changes) -> "IndexConfig":
        return replace(self, **changes)

    @classmethod
    def from_env(cls, environ: Mapping[str, str] | None = None) -> "IndexConfig":
        """Read RITM_<NAME> variables (e.g. RITM_Z_THRESHOLD=-2) on top of the defaults."""
        env = os.environ if environ is None else environ
        changes = {}
        for f in fields(cls):
            raw = env.get(_ENV_PREFIX + f.name.upper())
            caster = _CASTERS.get(f.type)
            if raw is None or raw == "" or caster is None:  # non-scalar fields are not env-configurable
                continue
            try:
                changes[f.name] = caster(raw)
            except ValueError as exc:
                raise ValueError(f"{_ENV_PREFIX}{f.name.upper()}={raw!r} is not a valid {f.type}") from exc
        config = replace(cls(), **changes)
        weights = (env.get(_ENV_PREFIX + "ACTIVITY_WEIGHTS") or "").strip()
        if weights and weights.lower() not in {"0", "false", "no", "off"}:
            use_default = weights.lower() in {"1", "true", "yes", "on", "default"}
            config = config.with_activity_weights(None if use_default else weights)
        return config


def _to_bool(raw: str) -> bool:
    v = raw.strip().lower()
    if v in {"1", "true", "yes", "on"}:
        return True
    if v in {"0", "false", "no", "off"}:
        return False
    raise ValueError(raw)


_CASTERS = {"int": int, "float": float, "bool": _to_bool, int: int, float: float, bool: _to_bool}

DEFAULT_CONFIG = IndexConfig()
