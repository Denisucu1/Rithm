"""SQLModel database tables for users, API keys, metrics and alerts."""

from __future__ import annotations

import json
from datetime import datetime, timezone
from typing import Any

from sqlalchemy import UniqueConstraint
from sqlmodel import Field, SQLModel


def utc_now_iso() -> str:
    return datetime.now(timezone.utc).replace(microsecond=0).isoformat().replace("+00:00", "Z")


class User(SQLModel, table=True):
    __tablename__ = "users"

    user_id: str = Field(primary_key=True, max_length=64)
    created_at: str = Field(default_factory=utc_now_iso)
    last_alert_active: bool = Field(default=False)


class ApiKey(SQLModel, table=True):
    __tablename__ = "api_keys"

    key: str = Field(primary_key=True, max_length=256)
    user_id: str = Field(foreign_key="users.user_id", index=True, max_length=64)
    created_at: str = Field(default_factory=utc_now_iso)


class MetricRow(SQLModel, table=True):
    """Aggregated hourly or daily metric.

    Identity per docs/contract.md section 2:
    (user_id, device_id, metric, window, date, hour).
    SQLite treats NULL values as distinct in UNIQUE constraints, so we store
    hour_key = hour when window='hour' and -1 when window='day'.
    """

    __tablename__ = "metrics"
    __table_args__ = (
        UniqueConstraint(
            "user_id",
            "device_id",
            "metric",
            "window",
            "date",
            "hour_key",
            name="uq_metric_identity",
        ),
    )

    id: int | None = Field(default=None, primary_key=True)
    user_id: str = Field(foreign_key="users.user_id", index=True, max_length=64)
    device_id: str = Field(index=True, max_length=64)
    device_type: str = Field(max_length=32)
    source: str = Field(index=True, max_length=32)
    metric: str = Field(index=True, max_length=64)
    value: float
    unit: str = Field(max_length=32)
    window: str = Field(max_length=16)
    date: str = Field(index=True, max_length=10)
    hour: int | None = Field(default=None)
    hour_key: int = Field(default=-1, index=True)
    created_at: str = Field(max_length=64)

    def to_contract_dict(self) -> dict[str, Any]:
        """Serialize back into a docs/schema/metric.json-valid dict."""
        val: int | float = int(self.value) if self.unit == "count" and float(self.value).is_integer() else self.value
        item: dict[str, Any] = {
            "user_id": self.user_id,
            "device_id": self.device_id,
            "device_type": self.device_type,
            "source": self.source,
            "metric": self.metric,
            "value": val,
            "unit": self.unit,
            "window": self.window,
            "date": self.date,
            "created_at": self.created_at,
        }
        if self.window == "hour" and self.hour is not None:
            item["hour"] = self.hour
        return item


class AlertRow(SQLModel, table=True):
    __tablename__ = "alerts"

    alert_id: str = Field(primary_key=True, max_length=32)
    user_id: str = Field(foreign_key="users.user_id", index=True, max_length=64)
    created_at: str = Field(default_factory=utc_now_iso, index=True)
    as_of_date: str = Field(index=True, max_length=10)
    score: float
    signals_json: str = Field(default="{}")
    reason: str

    def to_contract_dict(self) -> dict[str, Any]:
        return {
            "alert_id": self.alert_id,
            "user_id": self.user_id,
            "created_at": self.created_at,
            "as_of_date": self.as_of_date,
            "score": self.score,
            "signals": json.loads(self.signals_json),
            "reason": self.reason,
        }
