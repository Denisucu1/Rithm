"""Shared helpers. Fixtures are synthetic; docs/ is read-only for this branch."""

from __future__ import annotations

import json
from datetime import date, timedelta
from pathlib import Path

import pytest

from ml.catalogue import METRICS

ML_DIR = Path(__file__).resolve().parents[1]
REPO_ROOT = ML_DIR.parent
SCHEMA_DIR = REPO_ROOT / "docs" / "schema"
EXAMPLES_DIR = REPO_ROOT / "docs" / "examples"

USER = "test-user"
START = date(2026, 1, 1)


def metric(name, value, day, *, user=USER, device="phone-1", device_type="phone", window="day", hour=None, created_at=None):
    """Build one schema-shaped metric dict."""
    spec = METRICS[name]
    d = day if isinstance(day, date) else START + timedelta(days=day)
    row = {
        "user_id": user,
        "device_id": device,
        "device_type": device_type,
        "source": spec.source,
        "metric": name,
        "value": value,
        "unit": spec.unit,
        "window": window,
        "date": d.isoformat(),
    }
    if window == "hour":
        row["hour"] = hour
    row["created_at"] = created_at or f"{(d + timedelta(days=1)).isoformat()}T01:00:00Z"
    return row


def load_json(path: Path):
    with open(path, encoding="utf-8") as f:
        return json.load(f)


@pytest.fixture(scope="session")
def metric_schema():
    return load_json(SCHEMA_DIR / "metric.json")


@pytest.fixture(scope="session")
def index_validator():
    from jsonschema import Draft202012Validator, FormatChecker

    return Draft202012Validator(load_json(SCHEMA_DIR / "index.json"), format_checker=FormatChecker())


@pytest.fixture(scope="session")
def metric_validator(metric_schema):
    from jsonschema import Draft202012Validator, FormatChecker

    return Draft202012Validator(metric_schema, format_checker=FormatChecker())
