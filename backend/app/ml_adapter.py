"""Single adapter wrapping ml.compute_index with a fixture stub fallback.

Until feat/ml merges, ml.compute_index raises NotImplementedError. This adapter
catches that (when ml_mode='auto') or serves docs/examples/index_sample.json
directly (when ml_mode='stub'). Swapping to real ML once feat/ml merges is
automatic (or a single env switch).
"""

from __future__ import annotations

import json
from typing import Any

from app.config import INDEX_SAMPLE_PATH
from app.validation import validate_index_result


def _load_stub_index() -> dict[str, Any]:
    with INDEX_SAMPLE_PATH.open("r", encoding="utf-8") as fh:
        data: dict[str, Any] = json.load(fh)
    return data


def compute_user_index(
    metrics: list[dict[str, Any]],
    user_id: str,
    *,
    ml_mode: str = "auto",
) -> dict[str, Any]:
    """Call ml.compute_index(metrics, user_id), falling back to stub if unimplemented."""
    if ml_mode == "stub":
        result = _load_stub_index()
        validate_index_result(result)
        return result

    try:
        from ml import compute_index  # type: ignore[import-untyped]

        result = compute_index(metrics, user_id)
    except (NotImplementedError, ImportError):
        if ml_mode == "ml":
            raise
        result = _load_stub_index()

    validate_index_result(result)
    return result
