"""Ritm change index (contract: docs/contract.md section 5, result schema: docs/schema/index.json).

    from ml import compute_index
    result = compute_index(metrics, user_id)

Ritm flags changes and recommends a consultation.
"""

from __future__ import annotations

from .config import DEFAULT_CONFIG, IndexConfig
from .index import compute_index

__all__ = ["compute_index", "IndexConfig", "DEFAULT_CONFIG"]
