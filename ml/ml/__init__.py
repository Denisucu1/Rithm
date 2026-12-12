"""Ritm change index (contract: docs/contract.md section 5, result schema: docs/schema/index.json).

Scaffold only: Person 4 implements this on feat/ml. The import path and the signature below
are part of the contract and must not change.
"""

from __future__ import annotations

__all__ = ["compute_index"]


def compute_index(metrics: list[dict], user_id: str) -> dict:
    """Compute the change index for one user.

    Args:
        metrics: metric dicts valid against docs/schema/metric.json, any order.
        user_id: rows for other users are ignored.

    Returns:
        {"score": float, "signals": {source: z_score}, "alert": bool,
         "reason": str, "baseline_ready": bool}
    """
    raise NotImplementedError("compute_index is implemented on feat/ml")
