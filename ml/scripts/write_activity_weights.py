"""Write ml/config/activity_weights.json from the NHANES notebook's results.

Usage (from ml/):
    python scripts/write_activity_weights.py [--results data/processed/nhanes_activity_results.json]
                                             [--out config/activity_weights.json]

Run notebooks/nhanes_activity_cognition.ipynb first; it writes the results file. Only aggregate
numbers are copied (no participant data).
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

ML_DIR = Path(__file__).resolve().parents[1]
DEFAULT_RESULTS = ML_DIR / "data" / "processed" / "nhanes_activity_results.json"
DEFAULT_OUT = ML_DIR / "config" / "activity_weights.json"


def build(results: dict) -> dict:
    return {
        "description": (
            "Suggested relative weights for activity metrics inside the activity source z-score. "
            "Optional: the change index uses them only when enabled (IndexConfig.with_activity_weights() "
            "or RITM_ACTIVITY_WEIGHTS=default). Metrics not listed weigh 1."
        ),
        "source": "activity",
        "weights": results["suggested_weights"],
        "method": (
            "Each NHANES feature's own out-of-fold R2 gain over covariates (age, sex, education) for the "
            f"DSST score ({results['cv']['scheme']}), clipped at 0 and scaled to a mean of 1. "
            "Feature mapping: " + ", ".join(f"{k} -> {v}" for k, v in results["feature_to_metric"].items()) + "."
        ),
        "evidence": {
            "nhanes_cycles": results["cycles"],
            "n_participants": results["n_participants"],
            "single_feature_delta_r2": results["single_feature_delta_r2"],
            "permutation_r2_drop": results["permutation_r2_drop"],
            "covariates_only_cv_r2": round(results["cv"]["covariates_only_r2"], 4),
            "all_activity_cv_r2": round(results["cv"]["all_activity_r2"], 4),
        },
        "caveats": (
            "Wrist research actigraph (MIMS), not a phone; cross-sectional; association, not causation; "
            "test scores are not clinical assessments; unweighted analysis. See the notebook's caveats section."
        ),
        "generated_by": "ml/scripts/write_activity_weights.py from notebooks/nhanes_activity_cognition.ipynb",
    }


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    ap.add_argument("--results", type=Path, default=DEFAULT_RESULTS)
    ap.add_argument("--out", type=Path, default=DEFAULT_OUT)
    args = ap.parse_args(argv)
    if not args.results.exists():
        print(f"{args.results} not found: run notebooks/nhanes_activity_cognition.ipynb first.", file=sys.stderr)
        return 1
    payload = build(json.loads(args.results.read_text(encoding="utf-8")))
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(json.dumps(payload, indent=2) + "\n", encoding="utf-8", newline="\n")
    print(f"wrote {args.out}: {payload['weights']}", file=sys.stderr)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
