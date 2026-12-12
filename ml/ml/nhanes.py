"""NHANES helpers for notebooks/nhanes_activity_cognition.ipynb and scripts/profile_evidence.py.

Reads only from ml/data/raw/ and writes only to ml/data/processed/ (both git-ignored). Supports
every cycle whose five files are present (e.g. _G = 2011-2012, _H = 2013-2014), combined with a
`cycle` column.

Variables used (labels are the official SAS labels stored in the XPT files):
- DEMO:   RIDAGEYR "Age in years at screening", RIAGENDR "Gender",
          DMDEDUC2 "Education level - Adults 20+" (7 = refused, 9 = don't know -> missing).
- CFQ:    CFDDS "Digit Symbol: Score"; complete scores also need CFDCST1-3 "CERAD: Score Trial
          1-3 Recall", CFDCSR "CERAD: Score Delayed Recall", CFDAST "Animal Fluency: Score Total".
- PAXHD:  PAXSTS "Physical activity monitor data status" (1 = data available), PAXFTIME
          "First data timestamp in GT3X (HH:MM:SS)".
- PAXDAY: PAXTMD "Total minutes with data for this day", PAXWWMD "valid wake wear minutes",
          PAXSWMD "valid sleep wear minutes", PAXQFD "data quality flag count",
          PAXMTSD "Day sum: MIMS triaxial value".
- PAXHR:  PAXDAYH, PAXSSNHP "Starting sample number for the hour", PAXMTSH "Hour sum: MIMS
          triaxial value".

Valid day (the NHANES documentation states no rule, so this one is ours): a complete 24-hour day
(PAXTMD == 1440, which excludes the partial first and last days), at least 1200 minutes of wear
(PAXWWMD + PAXSWMD >= 1200, i.e. at most 4 h of non-wear or unknown), and no quality-control
flags (PAXQFD == 0).
"""

from __future__ import annotations

import re
from dataclasses import dataclass
from pathlib import Path

import numpy as np
import pandas as pd

ML_DIR = Path(__file__).resolve().parents[1]
RAW_DIR = ML_DIR / "data" / "raw"
PROCESSED_DIR = ML_DIR / "data" / "processed"

FILES = ("DEMO", "CFQ", "PAXHD", "PAXDAY", "PAXHR")
CYCLE_YEARS = {"G": "2011-2012", "H": "2013-2014"}
COGNITIVE_COLUMNS = ["CFDDS", "CFDCST1", "CFDCST2", "CFDCST3", "CFDCSR", "CFDAST"]
EDUCATION_LABELS = {
    1: "Less than 9th grade",
    2: "9-11th grade",
    3: "High school graduate/GED",
    4: "Some college or AA degree",
    5: "College graduate or above",
}
SAS_ZERO = 1e-9  # read_sas returns SAS zeros as ~5.4e-79


@dataclass(frozen=True)
class ValidDayRule:
    full_day_minutes: int = 1440
    min_wear_minutes: int = 1200
    max_quality_flags: int = 0
    min_valid_days: int = 4


# ---------- files ----------


def discover_cycles(raw_dir: Path = RAW_DIR) -> list[str]:
    """Cycle suffixes (e.g. ["G", "H"]) for which all five files exist in raw_dir."""
    present = {p.name.upper() for p in Path(raw_dir).glob("*.[xX][pP][tT]")}
    suffixes = {m.group(1) for name in present if (m := re.fullmatch(r"DEMO_([A-Z])\.XPT", name))}
    return sorted(s for s in suffixes if all(f"{f}_{s}.XPT" in present for f in FILES))


def _path(raw_dir: Path, name: str, suffix: str) -> Path:
    for p in Path(raw_dir).iterdir():
        if p.name.upper() == f"{name}_{suffix}.XPT":
            return p
    raise FileNotFoundError(f"{name}_{suffix}.xpt not found in {raw_dir}")


def clean(df: pd.DataFrame) -> pd.DataFrame:
    """Turn SAS near-zeros into 0 and decode byte strings."""
    df = df.copy()
    num = df.select_dtypes("number").columns
    df[num] = df[num].mask(df[num].abs() < SAS_ZERO, 0.0)
    for col in df.columns.difference(num):
        if df[col].map(lambda v: isinstance(v, bytes)).any():
            df[col] = df[col].map(lambda v: v.decode("latin-1").strip() if isinstance(v, bytes) else v)
    return df


def read_xpt(raw_dir: Path, name: str, suffix: str, columns: list[str] | None = None) -> pd.DataFrame:
    df = pd.read_sas(_path(raw_dir, name, suffix), format="xport", encoding="latin-1")
    if columns:
        df = df[columns]
    return clean(df).assign(cycle=suffix)


def read_hourly(raw_dir: Path, suffix: str, seqns: set[float], chunksize: int = 500_000) -> pd.DataFrame:
    """PAXHR rows for the given participants only (the file is > 100 MB)."""
    keep = ["SEQN", "PAXDAYH", "PAXSSNHP", "PAXTMH", "PAXMTSH"]
    parts = []
    with pd.read_sas(_path(raw_dir, "PAXHR", suffix), format="xport", encoding="latin-1", chunksize=chunksize) as reader:
        for chunk in reader:
            chunk = chunk[chunk["SEQN"].isin(seqns)]
            if not chunk.empty:
                parts.append(clean(chunk[keep]))
    out = pd.concat(parts, ignore_index=True) if parts else pd.DataFrame(columns=keep)
    out["PAXDAYH"] = pd.to_numeric(out["PAXDAYH"]).astype(int)
    return out.assign(cycle=suffix)


# ---------- participants ----------


def cohort_funnel(demo: pd.DataFrame, cfq: pd.DataFrame, header: pd.DataFrame, days: pd.DataFrame,
                  rule: ValidDayRule = ValidDayRule()) -> tuple[pd.DataFrame, pd.DataFrame, pd.DataFrame]:
    """Apply the inclusion steps in order.

    Returns (participants, valid_days, funnel) where funnel has one row per step with the exact
    number of participants remaining.
    """
    steps = []
    p = demo[["SEQN", "cycle", "RIDAGEYR", "RIAGENDR", "DMDEDUC2"]].copy()
    steps.append(("NHANES participants (DEMO)", p))
    p = p[p["RIDAGEYR"] >= 60]
    steps.append(("Aged 60+", p))
    p = p.merge(cfq[["SEQN"] + COGNITIVE_COLUMNS], on="SEQN")
    steps.append(("With a cognitive functioning record (CFQ)", p))
    p = p.dropna(subset=COGNITIVE_COLUMNS)
    steps.append(("Complete cognitive scores (DSST, CERAD 3 trials + delayed, animal fluency)", p))
    p = p[p["DMDEDUC2"].isin(EDUCATION_LABELS) & p["RIAGENDR"].isin([1, 2])]
    steps.append(("Known sex and education", p))
    with_pam = set(header.loc[header["PAXSTS"] == 1, "SEQN"])
    p = p[p["SEQN"].isin(with_pam)]
    steps.append(("Physical activity monitor data available (PAXSTS = 1)", p))

    d = days[days["SEQN"].isin(set(p["SEQN"]))]
    valid = d[
        (d["PAXTMD"] >= rule.full_day_minutes)
        & ((d["PAXWWMD"] + d["PAXSWMD"]) >= rule.min_wear_minutes)
        & (d["PAXQFD"] <= rule.max_quality_flags)
    ]
    n_valid = valid.groupby("SEQN").size()
    p = p[p["SEQN"].isin(n_valid[n_valid >= rule.min_valid_days].index)]
    steps.append((f"At least {rule.min_valid_days} valid days", p))
    valid = valid[valid["SEQN"].isin(set(p["SEQN"]))]

    funnel = pd.DataFrame(
        {"step": [s for s, _ in steps], "participants": [len(df) for _, df in steps]}
    )
    funnel["excluded"] = (-funnel["participants"].diff()).fillna(0).astype(int)
    return p.reset_index(drop=True), valid.reset_index(drop=True), funnel


# ---------- hourly features ----------


def assign_clock_hour(hourly: pd.DataFrame) -> pd.DataFrame:
    """Clock hour 0-23 for hours of complete days.

    Complete days (days 2..8) start at 00:00 and hour records are aligned to clock hours (the first
    hour of day 1 is partial), so the clock hour is the record's position within its day. Days
    without exactly 24 records are dropped. `check_clock_alignment` cross-checks this against
    PAXFTIME + PAXSSNHP / 80 Hz.
    """
    h = hourly.sort_values(["SEQN", "PAXDAYH", "PAXSSNHP"]).copy()
    h["hour"] = h.groupby(["SEQN", "PAXDAYH"]).cumcount()
    n = h.groupby(["SEQN", "PAXDAYH"])["hour"].transform("size")
    return h[n == 24]


def check_clock_alignment(hourly_with_hour: pd.DataFrame, header: pd.DataFrame) -> float:
    """Share of records whose position-based hour matches PAXFTIME + PAXSSNHP / 80 Hz."""
    ft = header.set_index("SEQN")["PAXFTIME"].map(_hms_to_seconds)
    h = hourly_with_hour.join(ft.rename("ftime"), on="SEQN").dropna(subset=["ftime"])
    seconds = h["ftime"] + h["PAXSSNHP"] / 80.0
    # Round to the nearest hour: about 18 s per day of samples are missing (documented), so the
    # computed start of an hour can land a few seconds before it.
    hour = np.round(seconds / 3600.0).astype(int) % 24
    return float((hour == h["hour"]).mean())


def _hms_to_seconds(text) -> float:
    parts = str(text).strip().split(":")
    if len(parts) != 3 or not all(x.isdigit() for x in parts):
        return float("nan")  # blank for participants without monitor data
    hh, mm, ss = (int(x) for x in parts)
    return hh * 3600 + mm * 60 + ss


def m10_l5_ra(profile: np.ndarray) -> tuple[float, float, float]:
    """M10, L5 and relative amplitude of a 24-value hourly profile (circular windows)."""
    p = np.asarray(profile, dtype=float)
    if p.shape != (24,) or np.isnan(p).any():
        raise ValueError("profile must be 24 finite hourly values")
    doubled = np.concatenate([p, p])
    m10 = max(doubled[i:i + 10].mean() for i in range(24))
    l5 = min(doubled[i:i + 5].mean() for i in range(24))
    ra = (m10 - l5) / (m10 + l5) if (m10 + l5) > 0 else 0.0
    return float(m10), float(l5), float(ra)


def participant_features(valid_days: pd.DataFrame, hourly: pd.DataFrame) -> pd.DataFrame:
    """Per participant, over valid days only.

    - total_mims_day: mean of PAXMTSD (day file)
    - total_mims_from_hours: mean over days of the summed PAXMTSH (hour file; cross-check)
    - m10, l5, ra: from the mean 24-hour profile of PAXMTSH by clock hour
    - n_valid_days
    """
    day_keys = valid_days[["SEQN", "PAXDAYD"]].rename(columns={"PAXDAYD": "PAXDAYH"})
    day_keys["PAXDAYH"] = pd.to_numeric(day_keys["PAXDAYH"]).astype(int)
    h = assign_clock_hour(hourly).merge(day_keys, on=["SEQN", "PAXDAYH"])

    daily = valid_days.groupby("SEQN").agg(total_mims_day=("PAXMTSD", "mean"), n_valid_days=("PAXDAYD", "size"))
    from_hours = h.groupby(["SEQN", "PAXDAYH"])["PAXMTSH"].sum().groupby("SEQN").mean().rename("total_mims_from_hours")
    profiles = h.pivot_table(index="SEQN", columns="hour", values="PAXMTSH", aggfunc="mean")
    profiles = profiles.dropna()
    rhythm = pd.DataFrame(
        [m10_l5_ra(row.to_numpy()) for _, row in profiles.iterrows()],
        index=profiles.index,
        columns=["m10", "l5", "ra"],
    )
    return daily.join(from_hours).join(rhythm, how="inner").reset_index()


# ---------- models ----------

ACTIVITY_FEATURES = ["total_mims_day", "m10", "ra"]
# Closest Ritm catalogue metric for each NHANES feature (wrist MIMS -> phone/watch activity).
FEATURE_TO_METRIC = {"total_mims_day": "steps", "m10": "m10_activity", "ra": "relative_amplitude"}
OUTCOME = "CFDDS"


def design(df: pd.DataFrame, activity: list[str] | None = None) -> pd.DataFrame:
    """Covariates (age, female, education dummies vs. 'less than 9th grade') plus standardized
    activity features (per 1 SD in this sample)."""
    X = pd.DataFrame(index=df.index)
    X["age"] = df["RIDAGEYR"]
    X["female"] = (df["RIAGENDR"] == 2).astype(float)
    for code in (2, 3, 4, 5):
        X[f"educ_{code}"] = (df["DMDEDUC2"] == code).astype(float)
    for f in activity or []:
        X[f] = (df[f] - df[f].mean()) / df[f].std(ddof=0)
    return X


def ols(X: pd.DataFrame, y: pd.Series) -> pd.DataFrame:
    """Ordinary least squares with an intercept: coefficient, SE, 95% CI and two-sided p."""
    from scipy import stats

    A = np.column_stack([np.ones(len(X)), X.to_numpy(dtype=float)])
    yv = y.to_numpy(dtype=float)
    beta, *_ = np.linalg.lstsq(A, yv, rcond=None)
    resid = yv - A @ beta
    dof = len(yv) - A.shape[1]
    sigma2 = resid @ resid / dof
    se = np.sqrt(np.diag(sigma2 * np.linalg.inv(A.T @ A)))
    t = beta / se
    q = stats.t.ppf(0.975, dof)
    return pd.DataFrame(
        {"coef": beta, "se": se, "ci_low": beta - q * se, "ci_high": beta + q * se, "p": 2 * stats.t.sf(np.abs(t), dof)},
        index=["intercept"] + list(X.columns),
    )


def cv_r2(X: pd.DataFrame, y: pd.Series, n_splits: int = 5, n_repeats: int = 20, seed: int = 0) -> np.ndarray:
    """Out-of-fold R2 of a linear model for every fold of a repeated K-fold (same splits for any X
    with the same rows, so models can be compared fold by fold)."""
    from sklearn.linear_model import LinearRegression
    from sklearn.metrics import r2_score
    from sklearn.model_selection import RepeatedKFold

    scores = []
    for train, test in RepeatedKFold(n_splits=n_splits, n_repeats=n_repeats, random_state=seed).split(X):
        model = LinearRegression().fit(X.iloc[train], y.iloc[train])
        scores.append(r2_score(y.iloc[test], model.predict(X.iloc[test])))
    return np.asarray(scores)


def model_comparison(df: pd.DataFrame, **cv) -> pd.DataFrame:
    """CV R2 of covariates only, + each activity feature alone, + all activity features."""
    y = df[OUTCOME]
    base = cv_r2(design(df), y, **cv)
    rows = [("covariates only", base, None)]
    for f in ACTIVITY_FEATURES:
        rows.append((f"covariates + {f}", cv_r2(design(df, [f]), y, **cv), f))
    rows.append(("covariates + all activity", cv_r2(design(df, ACTIVITY_FEATURES), y, **cv), "all"))
    out = []
    for name, scores, feature in rows:
        delta = scores - base
        out.append({
            "model": name,
            "feature": feature,
            "cv_r2_mean": scores.mean(),
            "cv_r2_sd": scores.std(ddof=1),
            "delta_r2_mean": delta.mean(),
            "delta_r2_sd": delta.std(ddof=1),
            "share_of_folds_improved": float((delta > 0).mean()),
        })
    return pd.DataFrame(out)


def permutation_importance_cv(df: pd.DataFrame, n_splits: int = 5, n_repeats: int = 20, seed: int = 0,
                              n_permutations: int = 10) -> pd.DataFrame:
    """Mean drop in held-out R2 when one activity feature is shuffled (full model)."""
    from sklearn.inspection import permutation_importance
    from sklearn.linear_model import LinearRegression
    from sklearn.model_selection import RepeatedKFold

    X, y = design(df, ACTIVITY_FEATURES), df[OUTCOME]
    idx = [X.columns.get_loc(f) for f in ACTIVITY_FEATURES]
    drops = []
    for i, (train, test) in enumerate(RepeatedKFold(n_splits=n_splits, n_repeats=n_repeats, random_state=seed).split(X)):
        model = LinearRegression().fit(X.iloc[train], y.iloc[train])
        r = permutation_importance(model, X.iloc[test], y.iloc[test], scoring="r2", n_repeats=n_permutations, random_state=i)
        drops.append(r.importances_mean[idx])
    drops = np.asarray(drops)
    return pd.DataFrame({"feature": ACTIVITY_FEATURES, "r2_drop_mean": drops.mean(axis=0), "r2_drop_sd": drops.std(axis=0, ddof=1)})


def suggested_weights(importance: dict[str, float]) -> dict[str, float]:
    """Map feature importances to catalogue metrics, clipped at 0 and scaled to a mean of 1.

    Equal weights if no feature has positive importance.
    """
    raw = {FEATURE_TO_METRIC[f]: max(float(v), 0.0) for f, v in importance.items()}
    total = sum(raw.values())
    if total <= 0:
        return {m: 1.0 for m in raw}
    return {m: round(v * len(raw) / total, 3) for m, v in raw.items()}


# ---------- onboarding profile evidence ----------
#
# How much of the difference between people's usual activity and sleep levels can onboarding
# inputs explain? Used for CONTRACT_CHANGE_REQUEST.md section 4. Extra variables:
# - BMX: BMXHT "Standing Height (cm)", BMXWT "Weight (kg)".
# - PAQ: PAQ605 "Vigorous work activity", PAQ620 "Moderate work activity", PAQ635 "Walk or bicycle",
#        PAQ650 "Vigorous recreational activities", PAQ665 "Moderate recreational activities"
#        (1 = yes, 2 = no, 7/9 = refused/don't know).

PROFILE_OUTCOMES = ["total_mims", "m10", "ra", "sleep_minutes"]
PROFILE_SETS = {
    "age + sex": ["age", "female"],
    "+ height": ["age", "female", "height_cm"],
    "+ height + weight": ["age", "female", "height_cm", "weight_kg"],
    "+ height + weight + activity level": ["age", "female", "height_cm", "weight_kg", "activity_moderate", "activity_high"],
}
_PAQ_VIGOROUS = ["PAQ605", "PAQ650"]
_PAQ_MODERATE = ["PAQ620", "PAQ635", "PAQ665"]


def self_reported_activity_level(paq: pd.DataFrame) -> pd.DataFrame:
    """A 3-level answer like an onboarding question would get: 2 = any vigorous work or
    recreation, 1 = otherwise any moderate work, recreation or walking/cycling, 0 = none.
    Missing when any of the five answers is refused or unknown."""
    cols = _PAQ_VIGOROUS + _PAQ_MODERATE
    yes = paq[cols] == 1
    level = np.select([yes[_PAQ_VIGOROUS].any(axis=1), yes[_PAQ_MODERATE].any(axis=1)], [2.0, 1.0], 0.0)
    known = paq[cols].isin([1, 2]).all(axis=1)
    return pd.DataFrame({"SEQN": paq["SEQN"], "activity_level": np.where(known, level, np.nan)})


def daily_values(valid_days: pd.DataFrame, hourly: pd.DataFrame) -> pd.DataFrame:
    """One row per participant and valid day: total MIMS, sleep-wear minutes (a proxy for time
    asleep), and that day's own M10 and relative amplitude (days without 24 hours get NaN)."""
    d = valid_days[["SEQN", "PAXDAYD", "PAXMTSD", "PAXSWMD"]].rename(
        columns={"PAXDAYD": "day", "PAXMTSD": "total_mims", "PAXSWMD": "sleep_minutes"})
    d["day"] = pd.to_numeric(d["day"]).astype(int)
    h = assign_clock_hour(hourly).rename(columns={"PAXDAYH": "day"})
    h["day"] = pd.to_numeric(h["day"]).astype(int)
    h = h.merge(d[["SEQN", "day"]], on=["SEQN", "day"])
    profiles = h.pivot_table(index=["SEQN", "day"], columns="hour", values="PAXMTSH", aggfunc="first").dropna()
    rhythm = pd.DataFrame(
        [m10_l5_ra(row.to_numpy())[::2] for _, row in profiles.iterrows()],
        index=profiles.index, columns=["m10", "ra"],
    ).reset_index()
    return d.merge(rhythm, on=["SEQN", "day"], how="left")


def profile_frame(people: pd.DataFrame, bmx: pd.DataFrame, activity_level: pd.DataFrame,
                  daily: pd.DataFrame) -> pd.DataFrame:
    """One row per participant: profile inputs and the mean of each outcome over valid days.
    Participants missing any input are dropped."""
    means = daily.groupby("SEQN")[PROFILE_OUTCOMES].mean().reset_index()
    df = (people[["SEQN", "RIDAGEYR", "RIAGENDR"]]
          .merge(bmx[["SEQN", "BMXHT", "BMXWT"]], on="SEQN")
          .merge(activity_level, on="SEQN")
          .merge(means, on="SEQN")
          .dropna())
    return pd.DataFrame({
        "SEQN": df["SEQN"],
        "age": df["RIDAGEYR"],
        "female": (df["RIAGENDR"] == 2).astype(float),
        "height_cm": df["BMXHT"],
        "weight_kg": df["BMXWT"],
        "activity_moderate": (df["activity_level"] == 1).astype(float),
        "activity_high": (df["activity_level"] == 2).astype(float),
        **{y: df[y] for y in PROFILE_OUTCOMES},
    }).reset_index(drop=True)


def profile_spread(df: pd.DataFrame, daily: pd.DataFrame, sets: dict[str, list[str]] | None = None,
                   n_splits: int = 5, n_repeats: int = 10, seed: int = 0) -> pd.DataFrame:
    """For each outcome and profile set: out-of-fold R2 of a linear model, the between-person SD
    left after the profile, the typical personal day-to-day SD, their ratio, the share of people
    at or below -1.5 SD of their profile's prediction, and what the profile is worth as a prior
    in days of the person's own data (personal_day_sd^2 / between_sd_left^2, normal-normal model).
    Out-of-fold predictions are averaged over the repeats."""
    from sklearn.linear_model import LinearRegression
    from sklearn.model_selection import KFold, cross_val_predict

    sets = PROFILE_SETS if sets is None else sets
    personal = daily[daily["SEQN"].isin(set(df["SEQN"]))].groupby("SEQN")[PROFILE_OUTCOMES].std().mean()
    rows = []
    for y in PROFILE_OUTCOMES:
        target = df[y]
        candidates = [("(no profile)", pd.Series(target.mean(), index=df.index))]
        for name, cols in sets.items():
            preds = [cross_val_predict(LinearRegression(), df[cols], target,
                                       cv=KFold(n_splits, shuffle=True, random_state=seed + r))
                     for r in range(n_repeats)]
            candidates.append((name, pd.Series(np.mean(preds, axis=0), index=df.index)))
        for name, pred in candidates:
            resid = target - pred
            left = float(resid.std())
            rows.append({
                "metric": y,
                "profile": name,
                "cv_r2": float(1 - (resid ** 2).sum() / ((target - target.mean()) ** 2).sum()),
                "between_sd_left": left,
                "personal_day_sd": float(personal[y]),
                "ratio": left / float(personal[y]),
                "prior_worth_days": float(personal[y]) ** 2 / left ** 2,
                "share_below_-1.5": float((resid <= -1.5 * left).mean()),
            })
    return pd.DataFrame(rows)
