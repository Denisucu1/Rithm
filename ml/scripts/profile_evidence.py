"""How much do onboarding inputs explain about usual activity and sleep? (NHANES, aged 60+)

Usage (from ml/):
    python scripts/profile_evidence.py [--cycle G] [--out data/processed/nhanes_profile_results.json]

Needs DEMO, CFQ, PAXHD, PAXDAY, PAXHR, BMX and PAQ files for the cycle in data/raw/ (same cohort
as notebooks/nhanes_activity_cognition.ipynb; reuses data/processed/paxhr_cohort_<cycle>.pkl when
the notebook has written it). Prints and writes aggregate numbers only. Backs
CONTRACT_CHANGE_REQUEST.md section 4.
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

ML_DIR = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ML_DIR))

import pandas as pd  # noqa: E402

from ml.nhanes import (  # noqa: E402
    PROCESSED_DIR,
    RAW_DIR,
    cohort_funnel,
    daily_values,
    profile_frame,
    profile_spread,
    read_hourly,
    read_xpt,
    self_reported_activity_level,
)

NEEDED = ("DEMO", "CFQ", "PAXHD", "PAXDAY", "PAXHR", "BMX", "PAQ")


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    ap.add_argument("--cycle", default="G")
    ap.add_argument("--out", type=Path, default=PROCESSED_DIR / "nhanes_profile_results.json")
    args = ap.parse_args(argv)
    c = args.cycle
    missing = [n for n in NEEDED if not (RAW_DIR / f"{n}_{c}.xpt").exists()]
    if missing:
        print(f"missing in {RAW_DIR}: " + ", ".join(f"{n}_{c}.xpt" for n in missing), file=sys.stderr)
        return 1

    people, valid, _ = cohort_funnel(read_xpt(RAW_DIR, "DEMO", c), read_xpt(RAW_DIR, "CFQ", c),
                                     read_xpt(RAW_DIR, "PAXHD", c), read_xpt(RAW_DIR, "PAXDAY", c))
    cached = PROCESSED_DIR / f"paxhr_cohort_{c}.pkl"
    hourly = pd.read_pickle(cached) if cached.exists() else read_hourly(RAW_DIR, c, set(people["SEQN"]))
    daily = daily_values(valid, hourly)
    df = profile_frame(people, read_xpt(RAW_DIR, "BMX", c),
                       self_reported_activity_level(read_xpt(RAW_DIR, "PAQ", c)), daily)
    table = profile_spread(df, daily)

    pd.set_option("display.width", 200)
    print(f"cohort (aged 60+, >= 4 valid days): {len(people)}; with every profile input: {len(df)}")
    print(table.round(3).to_string(index=False))
    payload = {
        "cycle": c,
        "n_cohort": int(len(people)),
        "n_with_profile": int(len(df)),
        "activity_level_shares": {str(int(k)): round(float(v), 3) for k, v in
                                  (df["activity_high"] * 2 + df["activity_moderate"]).value_counts(normalize=True).sort_index().items()},
        "results": table.round(4).to_dict(orient="records"),
    }
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(json.dumps(payload, indent=2) + "\n", encoding="utf-8", newline="\n")
    print(f"wrote {args.out}", file=sys.stderr)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
