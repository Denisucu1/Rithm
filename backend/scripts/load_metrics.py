"""Load a metrics JSON file (e.g. from simulator/ or ml/ synthetic generator) for a demo user.

Supports both a JSON array ([{...}, ...]) and an envelope ({"metrics": [{...}, ...]}).
Can upload via HTTP POST /metrics (default, chunked in batches of 1000) or write directly to SQLite.

Usage (from backend/):
    python -m scripts.load_metrics --file ../docs/examples/metrics_sample.json --user-id demo-user-001 --api-key rk_demo_001
    python -m scripts.load_metrics --file ../docs/examples/metrics_sample.json --user-id demo-user-001 --direct
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path
from typing import Any

import httpx
from sqlmodel import Session

BACKEND_DIR = Path(__file__).resolve().parent.parent
if str(BACKEND_DIR) not in sys.path:
    sys.path.insert(0, str(BACKEND_DIR))

from app.config import load_settings  # noqa: E402
from app.db import create_db_engine, init_db, sync_api_keys  # noqa: E402
from app.main import MAX_BATCH_SIZE, _upsert_metrics_and_evaluate  # noqa: E402
from app.validation import validate_metrics_batch  # noqa: E402


def read_metrics_file(file_path: Path) -> list[dict[str, Any]]:
    with file_path.open("r", encoding="utf-8") as fh:
        raw = json.load(fh)
    if isinstance(raw, list):
        return raw
    if isinstance(raw, dict) and isinstance(raw.get("metrics"), list):
        return raw["metrics"]
    raise ValueError("Input JSON must be a list of metrics or an object with a 'metrics' list.")


def main() -> None:
    parser = argparse.ArgumentParser(description="Load a Ritm metrics JSON file for a demo user.")
    parser.add_argument("--file", required=True, type=Path, help="Path to metrics JSON file.")
    parser.add_argument("--user-id", required=True, help="Target user_id to load metrics for.")
    parser.add_argument(
        "--rewrite-user-id",
        action="store_true",
        help="Rewrite every metric's user_id to --user-id instead of filtering.",
    )
    parser.add_argument(
        "--api-url",
        default="http://localhost:8000",
        help="Backend base URL when uploading via HTTP (default: http://localhost:8000).",
    )
    parser.add_argument(
        "--api-key",
        default=None,
        help="X-API-Key header value. If omitted, looks up --user-id in RITM_API_KEYS.",
    )
    parser.add_argument(
        "--direct",
        action="store_true",
        help="Write directly into SQLite instead of calling HTTP POST /metrics.",
    )
    args = parser.parse_args()

    metrics = read_metrics_file(args.file)
    if args.rewrite_user_id:
        metrics = [{**m, "user_id": args.user_id} for m in metrics]
    else:
        metrics = [m for m in metrics if m.get("user_id") == args.user_id]

    if not metrics:
        print(f"No metrics found for user_id '{args.user_id}' in {args.file}.")
        sys.exit(1)

    errors = validate_metrics_batch(metrics)
    if errors:
        print(f"Validation failed ({len(errors)} error(s)). First error: {errors[0]}")
        sys.exit(1)

    settings = load_settings()

    if args.direct:
        engine = create_db_engine(settings.db_url)
        init_db(engine)
        if settings.api_keys:
            sync_api_keys(engine, settings.api_keys)
        with Session(engine) as session:
            _upsert_metrics_and_evaluate(session, settings, args.user_id, metrics)
        print(f"Loaded {len(metrics)} metrics directly into DB for '{args.user_id}'.")
        return

    api_key = args.api_key
    if not api_key:
        for key, uid in settings.api_keys.items():
            if uid == args.user_id:
                api_key = key
                break
    if not api_key:
        print(f"No API key supplied and none found for '{args.user_id}' in RITM_API_KEYS.")
        sys.exit(1)

    url = f"{args.api_url.rstrip('/')}/metrics"
    total_accepted = 0
    with httpx.Client(timeout=30.0) as client:
        for start in range(0, len(metrics), MAX_BATCH_SIZE):
            chunk = metrics[start : start + MAX_BATCH_SIZE]
            resp = client.post(url, json={"metrics": chunk}, headers={"X-API-Key": api_key})
            if resp.status_code != 200:
                print(f"Upload failed at offset {start}: HTTP {resp.status_code} — {resp.text}")
                sys.exit(1)
            total_accepted += resp.json().get("accepted", 0)

    print(f"Uploaded {total_accepted} metrics to {url} for '{args.user_id}'.")


if __name__ == "__main__":
    main()
