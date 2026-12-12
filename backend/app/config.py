"""Application configuration loaded from environment variables and backend/.env."""

from __future__ import annotations

import os
from dataclasses import dataclass, field
from pathlib import Path

from dotenv import load_dotenv

BACKEND_DIR = Path(__file__).resolve().parent.parent
REPO_ROOT = BACKEND_DIR.parent
DOCS_DIR = REPO_ROOT / "docs"
METRIC_SCHEMA_PATH = DOCS_DIR / "schema" / "metric.json"
INDEX_SCHEMA_PATH = DOCS_DIR / "schema" / "index.json"
INDEX_SAMPLE_PATH = DOCS_DIR / "examples" / "index_sample.json"
METRICS_SAMPLE_PATH = DOCS_DIR / "examples" / "metrics_sample.json"

CONTRACT_VERSION = "1.0.0"

# Load backend/.env if present without overriding explicit process env vars.
load_dotenv(BACKEND_DIR / ".env", override=False)


def parse_api_keys(raw: str) -> dict[str, str]:
    """Parse RITM_API_KEYS formatted as 'user_id:key,user_id:key' -> {key: user_id}."""
    mapping: dict[str, str] = {}
    if not raw:
        return mapping
    for entry in raw.split(","):
        entry = entry.strip()
        if not entry or ":" not in entry:
            continue
        user_id, api_key = entry.split(":", 1)
        user_id = user_id.strip()
        api_key = api_key.strip()
        if user_id and api_key:
            mapping[api_key] = user_id
    return mapping


def _parse_bool(value: str | None, default: bool = False) -> bool:
    if value is None:
        return default
    return value.strip().lower() in {"1", "true", "yes", "on"}


@dataclass
class Settings:
    db_url: str = field(
        default_factory=lambda: os.getenv("RITM_DB_URL", f"sqlite:///{(BACKEND_DIR / 'ritm.db').as_posix()}")
    )
    raw_api_keys: str = field(
        default_factory=lambda: os.getenv("RITM_API_KEYS", "")
    )
    cors_origins: list[str] = field(
        default_factory=lambda: [
            origin.strip()
            for origin in os.getenv(
                "RITM_CORS_ORIGINS",
                "http://localhost:5173,http://127.0.0.1:5173,http://localhost:4173",
            ).split(",")
            if origin.strip()
        ]
    )
    ml_mode: str = field(default_factory=lambda: os.getenv("RITM_ML_MODE", "auto").strip().lower())
    email_alerts_enabled: bool = field(
        default_factory=lambda: _parse_bool(os.getenv("RITM_EMAIL_ALERTS_ENABLED"), default=False)
    )
    smtp_host: str = field(default_factory=lambda: os.getenv("RITM_SMTP_HOST", ""))
    smtp_port: int = field(default_factory=lambda: int(os.getenv("RITM_SMTP_PORT", "587")))
    smtp_user: str = field(default_factory=lambda: os.getenv("RITM_SMTP_USER", ""))
    smtp_password: str = field(default_factory=lambda: os.getenv("RITM_SMTP_PASSWORD", ""))
    alert_from_email: str = field(
        default_factory=lambda: os.getenv("RITM_ALERT_FROM_EMAIL", "noreply@ritm.local")
    )
    alert_to_email: str = field(default_factory=lambda: os.getenv("RITM_ALERT_TO_EMAIL", ""))

    @property
    def api_keys(self) -> dict[str, str]:
        """Return {api_key: user_id}."""
        return parse_api_keys(self.raw_api_keys)

    @property
    def user_ids(self) -> set[str]:
        return set(self.api_keys.values())


def load_settings() -> Settings:
    return Settings()
