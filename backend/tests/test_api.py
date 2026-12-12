"""Pytest suite covering M1-M3 and every contract error code in docs/contract.md."""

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
    # Missing key
    resp = client.post("/metrics", json={"metrics": [_make_metric()]})
    assert resp.status_code == 401
    assert resp.json()["error"]["code"] == "unauthorized"

    # Unknown key
    resp2 = client.get(
        "/users/demo-user-001/index",
        headers={"X-API-Key": "rk_wrong"},
    )
    assert resp2.status_code == 401
    assert resp2.json()["error"]["code"] == "unauthorized"


def test_forbidden_403_and_not_found_404(client: TestClient) -> None:
    # Path user_id belongs to another configured user -> 403
    resp = client.get(
        "/users/sim-user-002/metrics",
        headers={"X-API-Key": "rk_demo_001"},
    )
    assert resp.status_code == 403
    assert resp.json()["error"]["code"] == "forbidden"

    # Unknown path user_id -> 404
    resp_unknown = client.get(
        "/users/nonexistent-user/metrics",
        headers={"X-API-Key": "rk_demo_001"},
    )
    assert resp_unknown.status_code == 404
    assert resp_unknown.json()["error"]["code"] == "not_found"

    # Metric user_id mismatch in POST /metrics -> 403
    resp_post = client.post(
        "/metrics",
        json={"metrics": [_make_metric(user_id="sim-user-002")]},
        headers={"X-API-Key": "rk_demo_001"},
    )
    assert resp_post.status_code == 403
    assert resp_post.json()["error"]["code"] == "forbidden"

    # Unknown route -> 404 in unified error format
    resp_route = client.get("/does-not-exist")
    assert resp_route.status_code == 404
    assert resp_route.json()["error"]["code"] == "not_found"


def test_validation_errors_422_and_atomicity(client: TestClient) -> None:
    headers = {"X-API-Key": "rk_demo_001"}

    # Invalid JSON body
    r_bad_json = client.post(
        "/metrics",
        content=b"{not-json",
        headers={**headers, "Content-Type": "application/json"},
    )
    assert r_bad_json.status_code == 422
    assert r_bad_json.json()["error"]["code"] == "validation_error"

    # Empty metrics list
    r_empty = client.post("/metrics", json={"metrics": []}, headers=headers)
    assert r_empty.status_code == 422
    assert r_empty.json()["error"]["code"] == "validation_error"

    # Mixed batch: item 0 valid, item 1 has wrong unit -> entire batch rejected
    bad_metric = _make_metric(
        source="keyboard",
        metric="hold_time_median_ms",
        value=95.0,
        unit="min",  # should be ms
        window="hour",
        hour=9,
    )
    r_invalid = client.post(
        "/metrics",
        json={"metrics": [_make_metric(), bad_metric]},
        headers=headers,
    )
    assert r_invalid.status_code == 422
    body = r_invalid.json()
    assert body["error"]["code"] == "validation_error"
    assert body["error"]["details"][0]["index"] == 1

    # Verify atomicity: item 0 was NOT stored
    r_get = client.get(
        "/users/demo-user-001/metrics?from=2026-12-01&to=2026-12-15",
        headers=headers,
    )
    assert r_get.status_code == 200
    assert r_get.json()["metrics"] == []

    # Cross-field schema rule: desktop device sending non-keyboard metric -> 422
    r_desktop = client.post(
        "/metrics",
        json={"metrics": [_make_metric(device_type="desktop")]},
        headers=headers,
    )
    assert r_desktop.status_code == 422
    assert r_desktop.json()["error"]["code"] == "validation_error"

    # Cross-field schema rule: day window with hour field present -> 422
    r_hour = client.post(
        "/metrics",
        json={"metrics": [_make_metric(hour=10)]},
        headers=headers,
    )
    assert r_hour.status_code == 422
    assert r_hour.json()["error"]["code"] == "validation_error"


def test_batch_too_large_413(client: TestClient) -> None:
    headers = {"X-API-Key": "rk_demo_001"}
    too_many = [_make_metric() for _ in range(1001)]
    resp = client.post("/metrics", json={"metrics": too_many}, headers=headers)
    assert resp.status_code == 413
    assert resp.json()["error"]["code"] == "batch_too_large"


def test_ingest_sample_fixture_upsert_and_read(client: TestClient) -> None:
    sample_all = json.loads(METRICS_SAMPLE_PATH.read_text(encoding="utf-8"))
    demo_metrics = [m for m in sample_all if m["user_id"] == "demo-user-001"]
    headers = {"X-API-Key": "rk_demo_001"}

    # Upload full demo fixture
    resp = client.post("/metrics", json={"metrics": demo_metrics}, headers=headers)
    assert resp.status_code == 200
    assert resp.json() == {"accepted": len(demo_metrics)}

    # Upsert same identity with updated value -> replaces earlier value, count stays equal
    updated = _make_metric(value=9.5, created_at="2026-12-11T04:00:00+02:00")
    resp_up = client.post("/metrics", json={"metrics": [updated]}, headers=headers)
    assert resp_up.status_code == 200

    # Read metrics filtered by source=gps
    resp_gps = client.get(
        "/users/demo-user-001/metrics?from=2026-12-09&to=2026-12-10&source=gps",
        headers=headers,
    )
    assert resp_gps.status_code == 200
    gps_items = resp_gps.json()["metrics"]
    max_dist = [m for m in gps_items if m["metric"] == "max_distance_home_km"]
    assert len(max_dist) == 1
    assert max_dist[0]["value"] == 9.5
    assert "hour" not in max_dist[0]

    # Read hourly keyboard metrics -> hour is preserved
    resp_kb = client.get(
        "/users/demo-user-001/metrics?from=2026-12-10&to=2026-12-10&source=keyboard",
        headers=headers,
    )
    assert resp_kb.status_code == 200
    kb_items = resp_kb.json()["metrics"]
    assert len(kb_items) == 10
    assert all("hour" in m for m in kb_items)


def test_invalid_query_400(client: TestClient) -> None:
    headers = {"X-API-Key": "rk_demo_001"}

    # Unparseable date
    r1 = client.get("/users/demo-user-001/metrics?from=not-a-date", headers=headers)
    assert r1.status_code == 400
    assert r1.json()["error"]["code"] == "invalid_query"

    # from after to
    r2 = client.get(
        "/users/demo-user-001/metrics?from=2026-12-15&to=2026-12-10",
        headers=headers,
    )
    assert r2.status_code == 400
    assert r2.json()["error"]["code"] == "invalid_query"

    # Range > 366 days
    r3 = client.get(
        "/users/demo-user-001/metrics?from=2025-01-01&to=2026-12-10",
        headers=headers,
    )
    assert r3.status_code == 400
    assert r3.json()["error"]["code"] == "invalid_query"

    # Unknown source
    r4 = client.get(
        "/users/demo-user-001/metrics?from=2026-12-01&to=2026-12-10&source=invalid",
        headers=headers,
    )
    assert r4.status_code == 400
    assert r4.json()["error"]["code"] == "invalid_query"

    # Invalid since on alerts
    r5 = client.get("/users/demo-user-001/alerts?since=2026-99-99", headers=headers)
    assert r5.status_code == 400
    assert r5.json()["error"]["code"] == "invalid_query"


def test_index_empty_user_and_populated_user(client: TestClient) -> None:
    headers = {"X-API-Key": "rk_demo_001"}

    # Known user with no metrics yet
    r_empty = client.get("/users/demo-user-001/index", headers=headers)
    assert r_empty.status_code == 200
    body_empty = r_empty.json()
    assert body_empty["user_id"] == "demo-user-001"
    assert body_empty["as_of_date"] is None
    assert body_empty["score"] == 0.0
    assert body_empty["signals"] == {}
    assert body_empty["alert"] is False
    assert body_empty["baseline_ready"] is False

    # After inserting metrics, stub index is returned with envelope fields
    client.post("/metrics", json={"metrics": [_make_metric()]}, headers=headers)
    r_idx = client.get("/users/demo-user-001/index", headers=headers)
    assert r_idx.status_code == 200
    body = r_idx.json()
    assert body["user_id"] == "demo-user-001"
    assert body["as_of_date"] == "2026-12-10"
    assert body["alert"] is True
    assert body["baseline_ready"] is True
    assert body["score"] == -0.83


def test_alert_deduplication_and_new_episode(client: TestClient, monkeypatch: pytest.MonkeyPatch) -> None:
    headers = {"X-API-Key": "rk_demo_001"}

    alert_on = {
        "score": -1.75,
        "signals": {"keyboard": -1.8, "gps": -1.7},
        "alert": True,
        "reason": "Typing rhythm and mobility have both stayed below usual range. We recommend a consultation with a doctor.",
        "baseline_ready": True,
    }
    alert_off = {
        "score": -0.2,
        "signals": {"keyboard": -0.2, "gps": -0.2},
        "alert": False,
        "reason": "No sustained change across signals.",
        "baseline_ready": True,
    }

    state = {"result": alert_on}
    monkeypatch.setattr("app.main.compute_user_index", lambda metrics, uid, ml_mode="auto": state["result"])

    # First upload with alert=true -> 1 alert stored
    assert client.post("/metrics", json={"metrics": [_make_metric(date="2026-12-10")]}, headers=headers).status_code == 200
    # Second upload while still alert=true -> deduplicated, still 1 alert
    assert client.post("/metrics", json={"metrics": [_make_metric(date="2026-12-11")]}, headers=headers).status_code == 200

    alerts_1 = client.get("/users/demo-user-001/alerts", headers=headers).json()["alerts"]
    assert len(alerts_1) == 1
    assert alerts_1[0]["as_of_date"] == "2026-12-10"

    # Drop back to alert=false -> episode ends
    state["result"] = alert_off
    assert client.post("/metrics", json={"metrics": [_make_metric(date="2026-12-12")]}, headers=headers).status_code == 200

    # New sustained decline episode -> 2nd alert created
    state["result"] = alert_on
    assert client.post("/metrics", json={"metrics": [_make_metric(date="2026-12-20")]}, headers=headers).status_code == 200

    alerts_2 = client.get("/users/demo-user-001/alerts", headers=headers).json()["alerts"]
    assert len(alerts_2) == 2

    # Filter with since=2026-12-15 -> only the 2nd alert
    alerts_since = client.get("/users/demo-user-001/alerts?since=2026-12-15", headers=headers).json()["alerts"]
    assert len(alerts_since) == 1
    assert alerts_since[0]["as_of_date"] == "2026-12-20"


def test_internal_error_500_when_ml_raises(client: TestClient, monkeypatch: pytest.MonkeyPatch) -> None:
    headers = {"X-API-Key": "rk_demo_001"}
    client.post("/metrics", json={"metrics": [_make_metric()]}, headers=headers)

    def _boom(*_args: Any, **_kwargs: Any) -> dict[str, Any]:
        raise RuntimeError("simulated ML failure")

    monkeypatch.setattr("app.main.compute_user_index", _boom)
    resp = client.get("/users/demo-user-001/index", headers=headers)
    assert resp.status_code == 500
    assert resp.json()["error"]["code"] == "internal_error"
