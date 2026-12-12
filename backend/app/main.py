"""FastAPI application implementing docs/contract.md section 4."""

from __future__ import annotations

import json
import uuid
from contextlib import asynccontextmanager
from datetime import date, datetime, timedelta, timezone
from typing import Any

from fastapi import FastAPI, Header, Query, Request
from fastapi.middleware.cors import CORSMiddleware
from sqlmodel import Session, select

from app.config import CONTRACT_VERSION, Settings, load_settings
from app.db import create_db_engine, init_db, lookup_api_key, sync_api_keys, user_exists
from app.errors import ApiError, register_exception_handlers
from app.ml_adapter import compute_user_index
from app.models import AlertRow, MetricRow, User, utc_now_iso
from app.notifier import send_alert_email
from app.validation import validate_metrics_batch

VALID_SOURCES = {"keyboard", "gait", "gps", "sleep", "activity", "screen"}
MAX_BATCH_SIZE = 1000
MAX_RANGE_DAYS = 366
INDEX_LOOKBACK_DAYS = 120


def _parse_iso_date(value: str, param_name: str) -> date:
    try:
        parsed = date.fromisoformat(value)
    except ValueError as exc:
        raise ApiError(400, "invalid_query", f"Query parameter '{param_name}' must be YYYY-MM-DD.") from exc
    if parsed.isoformat() != value:
        raise ApiError(400, "invalid_query", f"Query parameter '{param_name}' must be YYYY-MM-DD.")
    return parsed


def _require_auth(session: Session, x_api_key: str | None) -> str:
    if not x_api_key:
        raise ApiError(401, "unauthorized", "Missing X-API-Key header.")
    auth_user_id = lookup_api_key(session, x_api_key)
    if auth_user_id is None:
        raise ApiError(401, "unauthorized", "Unknown X-API-Key.")
    return auth_user_id


def _require_user_access(session: Session, x_api_key: str | None, path_user_id: str) -> str:
    auth_user_id = _require_auth(session, x_api_key)
    if not user_exists(session, path_user_id):
        raise ApiError(404, "not_found", f"Unknown user_id '{path_user_id}'.")
    if auth_user_id != path_user_id:
        raise ApiError(403, "forbidden", "API key does not belong to the requested user.")
    return auth_user_id


def _load_metrics_for_index(session: Session, user_id: str) -> tuple[list[dict[str, Any]], str | None]:
    latest_date_stmt = (
        select(MetricRow.date)
        .where(MetricRow.user_id == user_id)
        .order_by(MetricRow.date.desc())
        .limit(1)
    )
    latest_date_str = session.exec(latest_date_stmt).first()
    if latest_date_str is None:
        return [], None

    cutoff = (date.fromisoformat(latest_date_str) - timedelta(days=INDEX_LOOKBACK_DAYS)).isoformat()
    rows_stmt = (
        select(MetricRow)
        .where(MetricRow.user_id == user_id, MetricRow.date >= cutoff)
        .order_by(MetricRow.date, MetricRow.hour_key, MetricRow.source, MetricRow.metric)
    )
    rows = session.exec(rows_stmt).all()
    return [row.to_contract_dict() for row in rows], latest_date_str


def _upsert_metrics_and_evaluate(
    session: Session,
    settings: Settings,
    user_id: str,
    metrics: list[dict[str, Any]],
) -> None:
    """Atomically upsert a validated batch and update alert state."""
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

    # Recompute index and store an alert on false -> true episode transition.
    stored_metrics, as_of_date = _load_metrics_for_index(session, user_id)
    if not stored_metrics or as_of_date is None:
        return

    index_result = compute_user_index(stored_metrics, user_id, ml_mode=settings.ml_mode)
    user = session.get(User, user_id)
    if user is None:
        user = User(user_id=user_id)
        session.add(user)
        session.flush()

    is_alert = bool(index_result["alert"])
    if is_alert and not user.last_alert_active:
        alert_row = AlertRow(
            alert_id=f"alr_{uuid.uuid4().hex[:8].upper()}",
            user_id=user_id,
            created_at=utc_now_iso(),
            as_of_date=as_of_date,
            score=float(index_result["score"]),
            signals_json=json.dumps(index_result["signals"]),
            reason=str(index_result["reason"]),
        )
        user.last_alert_active = True
        session.add(alert_row)
        session.add(user)
        session.commit()
        send_alert_email(settings, alert_row.to_contract_dict())
    elif not is_alert and user.last_alert_active:
        user.last_alert_active = False
        session.add(user)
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

    application.add_middleware(
        CORSMiddleware,
        allow_origins=cfg.cors_origins,
        allow_origin_regex=r"^chrome-extension://.*$",
        allow_credentials=True,
        allow_methods=["*"],
        allow_headers=["*"],
    )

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

            _upsert_metrics_and_evaluate(session, cfg, auth_user_id, metrics)
            return {"accepted": len(metrics)}

    @application.get("/users/{user_id}/metrics")
    def get_user_metrics(
        user_id: str,
        from_date: str | None = Query(default=None, alias="from"),
        to_date: str | None = Query(default=None, alias="to"),
        source: str | None = Query(default=None),
        x_api_key: str | None = Header(default=None, alias="X-API-Key"),
    ) -> dict[str, Any]:
        with Session(engine) as session:
            _require_user_access(session, x_api_key, user_id)

            today_utc = datetime.now(timezone.utc).date()
            resolved_to = _parse_iso_date(to_date, "to") if to_date is not None else today_utc
            resolved_from = (
                _parse_iso_date(from_date, "from")
                if from_date is not None
                else resolved_to - timedelta(days=30)
            )

            if resolved_from > resolved_to:
                raise ApiError(400, "invalid_query", "'from' date cannot be after 'to' date.")
            if (resolved_to - resolved_from).days > MAX_RANGE_DAYS:
                raise ApiError(
                    400,
                    "invalid_query",
                    f"Date range cannot exceed {MAX_RANGE_DAYS} days.",
                )
            if source is not None and source not in VALID_SOURCES:
                raise ApiError(
                    400,
                    "invalid_query",
                    f"Unknown source '{source}'. Must be one of: {', '.join(sorted(VALID_SOURCES))}.",
                )

            from_str = resolved_from.isoformat()
            to_str = resolved_to.isoformat()

            stmt = select(MetricRow).where(
                MetricRow.user_id == user_id,
                MetricRow.date >= from_str,
                MetricRow.date <= to_str,
            )
            if source is not None:
                stmt = stmt.where(MetricRow.source == source)

            stmt = stmt.order_by(
                MetricRow.date,
                MetricRow.hour_key,
                MetricRow.source,
                MetricRow.metric,
            )
            rows = session.exec(stmt).all()

            return {
                "user_id": user_id,
                "from": from_str,
                "to": to_str,
                "metrics": [row.to_contract_dict() for row in rows],
            }

    @application.get("/users/{user_id}/index")
    def get_user_index(
        user_id: str,
        x_api_key: str | None = Header(default=None, alias="X-API-Key"),
    ) -> dict[str, Any]:
        with Session(engine) as session:
            _require_user_access(session, x_api_key, user_id)

            stored_metrics, as_of_date = _load_metrics_for_index(session, user_id)
            computed_at = utc_now_iso()

            if not stored_metrics or as_of_date is None:
                return {
                    "user_id": user_id,
                    "as_of_date": None,
                    "computed_at": computed_at,
                    "score": 0.0,
                    "signals": {},
                    "alert": False,
                    "reason": "Building a personal baseline: 0 of 14 days collected.",
                    "baseline_ready": False,
                }

            result = compute_user_index(stored_metrics, user_id, ml_mode=cfg.ml_mode)
            return {
                "user_id": user_id,
                "as_of_date": as_of_date,
                "computed_at": computed_at,
                "score": result["score"],
                "signals": result["signals"],
                "alert": result["alert"],
                "reason": result["reason"],
                "baseline_ready": result["baseline_ready"],
            }

    @application.get("/users/{user_id}/alerts")
    def get_user_alerts(
        user_id: str,
        since: str | None = Query(default=None),
        x_api_key: str | None = Header(default=None, alias="X-API-Key"),
    ) -> dict[str, Any]:
        with Session(engine) as session:
            _require_user_access(session, x_api_key, user_id)

            stmt = select(AlertRow).where(AlertRow.user_id == user_id)
            if since is not None:
                since_date = _parse_iso_date(since, "since").isoformat()
                stmt = stmt.where(AlertRow.as_of_date >= since_date)

            stmt = stmt.order_by(AlertRow.created_at.desc(), AlertRow.as_of_date.desc())
            rows = session.exec(stmt).all()

            return {
                "user_id": user_id,
                "alerts": [row.to_contract_dict() for row in rows],
            }

    return application


app = create_app()
