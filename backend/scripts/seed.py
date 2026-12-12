"""Seed demo users, API keys, and docs/examples/metrics_sample.json into SQLite."""

from __future__ import annotations

import json
import sys
from pathlib import Path

from sqlmodel import Session

BACKEND_DIR = Path(__file__).resolve().parent.parent
if str(BACKEND_DIR) not in sys.path:
    sys.path.insert(0, str(BACKEND_DIR))

from app.config import METRICS_SAMPLE_PATH, load_settings  # noqa: E402
from app.db import create_db_engine, init_db, sync_api_keys  # noqa: E402
from app.main import _upsert_metrics  # noqa: E402
from app.validation import validate_metrics_batch  # noqa: E402

DEFAULT_DEMO_KEYS = {
    "rk_demo_001": "demo-user-001",
    "rk_sim_002": "sim-user-002",
}


def ensure_env_file() -> None:
    env_path = BACKEND_DIR / ".env"
    example_path = BACKEND_DIR / ".env.example"
    if not env_path.exists() and example_path.exists():
        env_path.write_text(example_path.read_text(encoding="utf-8"), encoding="utf-8")


def main() -> None:
    ensure_env_file()
    settings = load_settings()
    api_keys = settings.api_keys or DEFAULT_DEMO_KEYS

    engine = create_db_engine(settings.db_url)
    init_db(engine)
    sync_api_keys(engine, api_keys)

    with METRICS_SAMPLE_PATH.open("r", encoding="utf-8") as fh:
        sample_metrics = json.load(fh)

    errors = validate_metrics_batch(sample_metrics)
    if errors:
        print(f"Sample fixture failed schema validation: {errors[:3]}")
        sys.exit(1)

    with Session(engine) as session:
        _upsert_metrics(session, sample_metrics)

    print(f"Seeded {len(sample_metrics)} sample metrics.")


if __name__ == "__main__":
    main()
