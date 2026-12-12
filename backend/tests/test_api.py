"""Pytest suite — M1: health, auth, POST /metrics validation, atomicity and upserts."""

from __future__ import annotations

import json
from pathlib import Path
from typing import Any

import pytest
from fastapi.testclient import TestClient
from sqlmodel import Session, select

from app.config import METRICS_SAMPLE_PATH, Settings
from app.main import create_app
from app.models import MetricRow


def _make_metric(**overrides: Any) -> dict[str, Any]:
    base: dict[str, Any] = {
        "user_id": "demo-user-001",
        "device_id": "phone-7f3a",
        "device_type": "phone",
        "source": "gps",
        "metric": "max_distance_home_km",
        "value": 6.8,
        "unit": "km",
        "window": "day",
        "date": "2026-12-10",
        "created_at": "2026-12-11T03:10:00+02:00",
    }
    base.update(overrides)
    return base


@pytest.fixture()
def client(tmp_path: Path):
    db_file = tmp_path / "test_ritm.db"
    settings = Settings(
        db_url=f"sqlite:///{db_file.as_posix()}",
        raw_api_keys="demo-user-001:rk_demo_001,sim-user-002:rk_sim_002",
        ml_mode="stub",
        email_alerts_enabled=False,
    )
    app = create_app(settings)
    with TestClient(app, raise_server_exceptions=False) as test_client:
        yield test_client


def test_health_no_auth(client: TestClient) -> None:
    resp = client.get("/health")
    assert resp.status_code == 200
    assert resp.json() == {"status": "ok", "contract_version": "1.0.0"}


def test_auth_errors_401(client: TestClient) -> None:
    resp = client.post("/metrics", json={"metrics": [_make_metric()]})
    assert resp.status_code == 401
    assert resp.json()["error"]["code"] == "unauthorized"

    resp2 = client.post(
        "/metrics",
        json={"metrics": [_make_metric()]},
        headers={"X-API-Key": "rk_wrong"},
    )
    assert resp2.status_code == 401
    assert resp2.json()["error"]["code"] == "unauthorized"


def test_post_metrics_forbidden_403(client: TestClient) -> None:
    resp = client.post(
        "/metrics",
        json={"metrics": [_make_metric(user_id="sim-user-002")]},
        headers={"X-API-Key": "rk_demo_001"},
    )
    assert resp.status_code == 403
    assert resp.json()["error"]["code"] == "forbidden"


def test_validation_errors_422_and_atomicity(client: TestClient) -> None:
    headers = {"X-API-Key": "rk_demo_001"}

    r_bad_json = client.post(
        "/metrics",
        content=b"{not-json",
        headers={**headers, "Content-Type": "application/json"},
    )
    assert r_bad_json.status_code == 422
    assert r_bad_json.json()["error"]["code"] == "validation_error"

    r_empty = client.post("/metrics", json={"metrics": []}, headers=headers)
    assert r_empty.status_code == 422

    bad_metric = _make_metric(
        source="keyboard",
        metric="hold_time_median_ms",
        value=95.0,
        unit="min",
        window="hour",
        hour=9,
    )
    r_invalid = client.post(
        "/metrics",
        json={"metrics": [_make_metric(), bad_metric]},
        headers=headers,
    )
    assert r_invalid.status_code == 422
    assert r_invalid.json()["error"]["details"][0]["index"] == 1

    with Session(client.app.state.engine) as session:
        assert session.exec(select(MetricRow)).all() == []


def test_batch_too_large_413(client: TestClient) -> None:
    headers = {"X-API-Key": "rk_demo_001"}
    resp = client.post("/metrics", json={"metrics": [_make_metric() for _ in range(1001)]}, headers=headers)
    assert resp.status_code == 413
    assert resp.json()["error"]["code"] == "batch_too_large"


def test_ingest_sample_fixture_and_upsert(client: TestClient) -> None:
    sample_all = json.loads(METRICS_SAMPLE_PATH.read_text(encoding="utf-8"))
    demo_metrics = [m for m in sample_all if m["user_id"] == "demo-user-001"]
    headers = {"X-API-Key": "rk_demo_001"}

    resp = client.post("/metrics", json={"metrics": demo_metrics}, headers=headers)
    assert resp.status_code == 200
    assert resp.json() == {"accepted": len(demo_metrics)}

    updated = _make_metric(value=9.5, created_at="2026-12-11T04:00:00+02:00")
    resp_up = client.post("/metrics", json={"metrics": [updated]}, headers=headers)
    assert resp_up.status_code == 200

    with Session(client.app.state.engine) as session:
        rows = session.exec(select(MetricRow).where(MetricRow.metric == "max_distance_home_km")).all()
        assert len(rows) == 1
        assert rows[0].value == 9.5
