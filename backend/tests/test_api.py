"""Pytest suite — M1 + M2: ingestion, read metrics, index endpoint and error codes."""

from __future__ import annotations

import json
from pathlib import Path
from typing import Any

import pytest
from fastapi.testclient import TestClient

from app.config import METRICS_SAMPLE_PATH, Settings
from app.main import create_app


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

    resp2 = client.get("/users/demo-user-001/index", headers={"X-API-Key": "rk_wrong"})
    assert resp2.status_code == 401
    assert resp2.json()["error"]["code"] == "unauthorized"


def test_forbidden_403_and_not_found_404(client: TestClient) -> None:
    resp = client.get("/users/sim-user-002/metrics", headers={"X-API-Key": "rk_demo_001"})
    assert resp.status_code == 403
    assert resp.json()["error"]["code"] == "forbidden"

    resp_unknown = client.get("/users/nonexistent-user/metrics", headers={"X-API-Key": "rk_demo_001"})
    assert resp_unknown.status_code == 404
    assert resp_unknown.json()["error"]["code"] == "not_found"

    resp_post = client.post(
        "/metrics",
        json={"metrics": [_make_metric(user_id="sim-user-002")]},
        headers={"X-API-Key": "rk_demo_001"},
    )
    assert resp_post.status_code == 403

    resp_route = client.get("/does-not-exist")
    assert resp_route.status_code == 404
    assert resp_route.json()["error"]["code"] == "not_found"


def test_validation_errors_422_and_atomicity(client: TestClient) -> None:
    headers = {"X-API-Key": "rk_demo_001"}

    assert (
        client.post("/metrics", content=b"{not-json", headers={**headers, "Content-Type": "application/json"}).status_code
        == 422
    )
    assert client.post("/metrics", json={"metrics": []}, headers=headers).status_code == 422

    bad_metric = _make_metric(
        source="keyboard",
        metric="hold_time_median_ms",
        value=95.0,
        unit="min",
        window="hour",
        hour=9,
    )
    r_invalid = client.post("/metrics", json={"metrics": [_make_metric(), bad_metric]}, headers=headers)
    assert r_invalid.status_code == 422
    assert r_invalid.json()["error"]["details"][0]["index"] == 1

    r_get = client.get("/users/demo-user-001/metrics?from=2026-12-01&to=2026-12-15", headers=headers)
    assert r_get.status_code == 200
    assert r_get.json()["metrics"] == []


def test_batch_too_large_413(client: TestClient) -> None:
    headers = {"X-API-Key": "rk_demo_001"}
    resp = client.post("/metrics", json={"metrics": [_make_metric() for _ in range(1001)]}, headers=headers)
    assert resp.status_code == 413
    assert resp.json()["error"]["code"] == "batch_too_large"


def test_ingest_sample_fixture_upsert_and_read(client: TestClient) -> None:
    sample_all = json.loads(METRICS_SAMPLE_PATH.read_text(encoding="utf-8"))
    demo_metrics = [m for m in sample_all if m["user_id"] == "demo-user-001"]
    headers = {"X-API-Key": "rk_demo_001"}

    resp = client.post("/metrics", json={"metrics": demo_metrics}, headers=headers)
    assert resp.status_code == 200
    assert resp.json() == {"accepted": len(demo_metrics)}

    updated = _make_metric(value=9.5, created_at="2026-12-11T04:00:00+02:00")
    assert client.post("/metrics", json={"metrics": [updated]}, headers=headers).status_code == 200

    resp_gps = client.get("/users/demo-user-001/metrics?from=2026-12-09&to=2026-12-10&source=gps", headers=headers)
    assert resp_gps.status_code == 200
    max_dist = [m for m in resp_gps.json()["metrics"] if m["metric"] == "max_distance_home_km"]
    assert len(max_dist) == 1
    assert max_dist[0]["value"] == 9.5
    assert "hour" not in max_dist[0]


def test_invalid_query_400(client: TestClient) -> None:
    headers = {"X-API-Key": "rk_demo_001"}
    assert client.get("/users/demo-user-001/metrics?from=bad", headers=headers).status_code == 400
    assert client.get("/users/demo-user-001/metrics?from=2026-12-15&to=2026-12-10", headers=headers).status_code == 400
    assert client.get("/users/demo-user-001/metrics?from=2025-01-01&to=2026-12-10", headers=headers).status_code == 400
    assert client.get("/users/demo-user-001/metrics?source=invalid", headers=headers).status_code == 400


def test_index_empty_user_and_populated_user(client: TestClient) -> None:
    headers = {"X-API-Key": "rk_demo_001"}

    r_empty = client.get("/users/demo-user-001/index", headers=headers)
    assert r_empty.status_code == 200
    assert r_empty.json()["as_of_date"] is None
    assert r_empty.json()["baseline_ready"] is False

    client.post("/metrics", json={"metrics": [_make_metric()]}, headers=headers)
    r_idx = client.get("/users/demo-user-001/index", headers=headers)
    assert r_idx.status_code == 200
    assert r_idx.json()["as_of_date"] == "2026-12-10"
    assert r_idx.json()["score"] == -0.83


def test_internal_error_500_when_ml_raises(client: TestClient, monkeypatch: pytest.MonkeyPatch) -> None:
    headers = {"X-API-Key": "rk_demo_001"}
    client.post("/metrics", json={"metrics": [_make_metric()]}, headers=headers)
    monkeypatch.setattr("app.main.compute_user_index", lambda *_a, **_kw: (_ for _ in ()).throw(RuntimeError("boom")))
    resp = client.get("/users/demo-user-001/index", headers=headers)
    assert resp.status_code == 500
    assert resp.json()["error"]["code"] == "internal_error"
