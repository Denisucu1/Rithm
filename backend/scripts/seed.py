"""Seed demo users, API keys, and docs/examples/metrics_sample.json into SQLite.

Usage (from backend/):
    python -m scripts.seed
"""

from __future__ import annotations

import json
import sys
from collections import defaultdict
from pathlib import Path

from sqlmodel import Session

# Ensure backend/ is on sys.path when invoked directly.
BACKEND_DIR = Path(__file__).resolve().parent.parent
if str(BACKEND_DIR) not in sys.path:
    sys.path.insert(0, str(BACKEND_DIR))

from app.config import METRICS_SAMPLE_PATH, load_settings  # noqa: E402
from app.db import create_db_engine, init_db, sync_api_keys  # noqa: E402
from app.main import _upsert_metrics_and_evaluate  # noqa: E402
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
        print(f"Created {env_path} from .env.example")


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

    by_user: dict[str, list[dict]] = defaultdict(list)
    for item in sample_metrics:
        by_user[item["user_id"]].append(item)

    with Session(engine) as session:
        for user_id, user_metrics in by_user.items():
            _upsert_metrics_and_evaluate(session, settings, user_id, user_metrics)
            print(f"Seeded {len(user_metrics)} metrics for user '{user_id}'.")

    print("Seed complete. Demo API keys:")
    for key, user_id in api_keys.items():
        print(f"  {user_id} -> {key}")


if __name__ == "__main__":
    main()
