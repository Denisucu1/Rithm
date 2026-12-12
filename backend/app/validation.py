"""JSON Schema validation directly backed by docs/schema/metric.json and index.json."""

from __future__ import annotations

import json
from functools import lru_cache
from typing import Any

from jsonschema import Draft202012Validator, FormatChecker

from app.config import INDEX_SCHEMA_PATH, METRIC_SCHEMA_PATH


@lru_cache(maxsize=1)
def get_metric_validator() -> Draft202012Validator:
    with METRIC_SCHEMA_PATH.open("r", encoding="utf-8") as fh:
        schema = json.load(fh)
    return Draft202012Validator(schema, format_checker=FormatChecker())


@lru_cache(maxsize=1)
def get_index_validator() -> Draft202012Validator:
    with INDEX_SCHEMA_PATH.open("r", encoding="utf-8") as fh:
        schema = json.load(fh)
    return Draft202012Validator(schema, format_checker=FormatChecker())


def _format_error_field(error: Any) -> str:
    if error.path:
        return ".".join(str(p) for p in error.path)
    if error.validator == "required" and isinstance(error.message, str):
        # Extract property name from "'hour' is a required property"
        parts = error.message.split("'")
        if len(parts) >= 2:
            return parts[1]
    if error.validator == "additionalProperties":
        return "additionalProperties"
    return "metric"


def validate_metrics_batch(items: list[Any]) -> list[dict[str, Any]]:
    """Validate every item against docs/schema/metric.json.

    Returns a list of error detail dicts; empty list means the entire batch is valid.
    """
    validator = get_metric_validator()
    details: list[dict[str, Any]] = []
    for idx, item in enumerate(items):
        errors = sorted(validator.iter_errors(item), key=lambda e: list(e.path))
        for err in errors:
            field = _format_error_field(err)
            details.append(
                {
                    "index": idx,
                    "field": field,
                    "problem": err.message,
                }
            )
    return details


def validate_index_result(result: dict[str, Any]) -> None:
    """Validate compute_index output against docs/schema/index.json."""
    validator = get_index_validator()
    validator.validate(result)
