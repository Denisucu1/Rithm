"""FastAPI application — M1: health and atomic POST /metrics ingestion."""

from __future__ import annotations

import json
from contextlib import asynccontextmanager
from typing import Any

from fastapi import FastAPI, Header, Request
from sqlmodel import Session, select

from app.config import CONTRACT_VERSION, Settings, load_settings
from app.db import create_db_engine, init_db, lookup_api_key, sync_api_keys
from app.errors import ApiError, register_exception_handlers
from app.models import MetricRow
from app.validation import validate_metrics_batch

MAX_BATCH_SIZE = 1000


def _require_auth(session: Session, x_api_key: str | None) -> str:
    if not x_api_key:
        raise ApiError(401, "unauthorized", "Missing X-API-Key header.")
    auth_user_id = lookup_api_key(session, x_api_key)
    if auth_user_id is None:
        raise ApiError(401, "unauthorized", "Unknown X-API-Key.")
    return auth_user_id


def _upsert_metrics(session: Session, metrics: list[dict[str, Any]]) -> None:
    """Atomically upsert a validated batch of metrics."""
    for item in metrics:
        hour_val = item.get("hour")
        hour_key = int(hour_val) if hour_val is not None else -1
        stmt = select(MetricRow).where(
            MetricRow.user_id == item["user_id"],
            MetricRow.device_id == item["device_id"],
            MetricRow.metric == item["metric"],
            MetricRow.window == item["window"],
            MetricRow.date == item["date"],
            MetricRow.hour_key == hour_key,
        )
        existing = session.exec(stmt).first()
        if existing is not None:
            existing.device_type = item["device_type"]
            existing.source = item["source"]
            existing.value = float(item["value"])
            existing.unit = item["unit"]
            existing.created_at = item["created_at"]
            session.add(existing)
        else:
            session.add(
                MetricRow(
                    user_id=item["user_id"],
                    device_id=item["device_id"],
                    device_type=item["device_type"],
                    source=item["source"],
                    metric=item["metric"],
                    value=float(item["value"]),
                    unit=item["unit"],
                    window=item["window"],
                    date=item["date"],
                    hour=hour_val,
                    hour_key=hour_key,
                    created_at=item["created_at"],
                )
            )
    session.commit()


def create_app(settings: Settings | None = None) -> FastAPI:
    cfg = settings or load_settings()
    engine = create_db_engine(cfg.db_url)

    @asynccontextmanager
    async def lifespan(_app: FastAPI):
        init_db(engine)
        sync_api_keys(engine, cfg.api_keys)
        yield

    application = FastAPI(
        title="Ritm Backend API",
        version=CONTRACT_VERSION,
        lifespan=lifespan,
    )
    application.state.settings = cfg
    application.state.engine = engine

    register_exception_handlers(application)

    @application.get("/health")
    def get_health() -> dict[str, str]:
        return {"status": "ok", "contract_version": CONTRACT_VERSION}

    @application.post("/metrics")
    async def post_metrics(
        request: Request,
        x_api_key: str | None = Header(default=None, alias="X-API-Key"),
    ) -> dict[str, int]:
        with Session(engine) as session:
            auth_user_id = _require_auth(session, x_api_key)

            raw_body = await request.body()
            try:
                payload = json.loads(raw_body.decode("utf-8"))
            except Exception as exc:
                raise ApiError(422, "validation_error", "Request body must be valid JSON.") from exc

            if not isinstance(payload, dict) or "metrics" not in payload:
                raise ApiError(
                    422,
                    "validation_error",
                    "Request body must be a JSON object containing a 'metrics' list.",
                )

            metrics = payload["metrics"]
            if not isinstance(metrics, list) or len(metrics) == 0:
                raise ApiError(
                    422,
                    "validation_error",
                    "'metrics' must be a non-empty list of metric objects.",
                )

            if len(metrics) > MAX_BATCH_SIZE:
                raise ApiError(
                    413,
                    "batch_too_large",
                    f"Batch contains {len(metrics)} metrics; maximum allowed is {MAX_BATCH_SIZE}.",
                )

            validation_details = validate_metrics_batch(metrics)
            if validation_details:
                first = validation_details[0]
                msg = f"metrics[{first['index']}]: {first['field']} — {first['problem']}"
                raise ApiError(422, "validation_error", msg, details=validation_details)

            for idx, item in enumerate(metrics):
                if item["user_id"] != auth_user_id:
                    raise ApiError(
                        403,
                        "forbidden",
                        f"metrics[{idx}].user_id '{item['user_id']}' does not match API key owner.",
                    )

            _upsert_metrics(session, metrics)
            return {"accepted": len(metrics)}

    return application


app = create_app()
