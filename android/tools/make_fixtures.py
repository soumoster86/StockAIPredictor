"""Regenerate the Android parity-test fixtures from the Python screener.

Run from the repo root after changing rank_buy_candidates or position_size in
model.py:

    python android/tools/make_fixtures.py [rankings.csv]

Writes a sample of the current rankings, plus the shortlist Python produces for
several filter settings, to android/app/src/test/resources/. The files named
*_before_momentum are a fixed sample in the older format, which the app must
still rank by the older rule; only their expected shortlists are rewritten.
expected_positions.json does the same for position_size.

tests/test_android_parity.py fails when these files no longer match model.py.
"""
import json
import sys
from itertools import product
from pathlib import Path

import pandas as pd

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "android" / "app" / "src" / "test" / "resources"
sys.path.insert(0, str(ROOT))

from model import position_size, rank_buy_candidates  # noqa: E402

# (top_pct as a whole percent, max_risk, min_turnover_cr, exclude_tight_band, require_edge)
CASES = [
    (5, 8.0, 1.0, True, False),     # app defaults
    (5, 8.0, 1.0, False, False),
    (5, 8.0, 1.0, True, True),
    (1, 10.0, 0.0, False, False),
    (20, 6.5, 10.0, True, False),
    (13, 9.0, 50.0, True, True),
    (20, 3.0, 100.0, True, True),   # strict: few or none
]

# (capital, risk_pct, entry, stop, traded value in crore or None)
POSITIONS = [
    (capital, risk, entry, entry * (1 - gap), traded)
    for capital, risk, entry, gap, traded in product(
        (50_000, 1_000_000), (0.25, 1.0, 3.0), (7.150000095367432, 206.2100067138672, 130485.0),
        (0.021, 0.0537, 0.13), (0.15052915753817558, 25.0),
    )
] + [
    (1_000_000, 1.0, 100.0, 95.0, None),    # traded value unknown
    (1_000_000, 1.0, 100.0, 100.0, 25.0),   # no distance to the stop
    (1_000_000, 1.0, 0.3, 0.2, 25.0),       # floor division on inexact decimals
    (100, 1.0, 1.0, 0.9, 25.0),
]


def main():
    source = sys.argv[1] if len(sys.argv) > 1 else ROOT / "rankings" / "rankings_latest.csv"
    df = pd.read_csv(source).iloc[::4]
    if "Momentum" not in df.columns:
        sys.exit(f"{source} has no Momentum column; use rankings from the current screener.")
    OUT.mkdir(parents=True, exist_ok=True)
    df.to_csv(OUT / "rankings_sample.csv", index=False, lineterminator="\n")
    write_expected("rankings_sample.csv", "expected_shortlists.json")
    write_expected("rankings_before_momentum.csv", "expected_before_momentum.json")
    write_positions()


def expected_cases(rankings):
    """The shortlist Python produces from a sample file, for each of CASES."""
    df = pd.read_csv(OUT / rankings)
    cases = []
    for pct, risk, turnover, tight, edge in CASES:
        picks = rank_buy_candidates(
            df, max_risk=risk, require_edge=edge, top_n=None,
            min_turnover_cr=turnover, exclude_tight_band=tight,
            top_pct=pct / 100.0,
        )
        cases.append({
            "topPercent": pct, "maxRisk": risk, "minTurnoverCr": turnover,
            "skipTightBand": tight, "requireEdge": edge,
            "symbols": [] if picks.empty else picks["Symbol"].tolist(),
        })
    return cases


def expected_positions():
    """What position_size says for each of POSITIONS; shares is null for no plan."""
    cases = []
    for capital, risk, entry, stop, traded in POSITIONS:
        p = position_size(capital, risk, entry, stop,
                          adv_value=None if traded is None else traded * 1e7)
        cases.append({
            "capital": capital, "riskPercent": risk, "entry": entry, "stop": stop,
            "tradedValueCr": traded,
            "shares": p and p["shares"], "cost": p and p["position_value"],
            "loss": p and p["actual_risk"],
            "cappedByCapital": p and p["capped_by_capital"],
            "cappedByLiquidity": p and p["capped_by_liquidity"],
        })
    return cases


def write_positions():
    rows = ",\n".join(json.dumps(c) for c in expected_positions())
    (OUT / "expected_positions.json").write_text(
        f"[\n{rows}\n]\n", encoding="utf-8", newline="\n",
    )


def write_expected(rankings, expected):
    cases = expected_cases(rankings)
    for case in cases:
        print(case["topPercent"], len(case["symbols"]))
    (OUT / expected).write_text(
        json.dumps(cases, indent=1) + "\n", encoding="utf-8", newline="\n",
    )


if __name__ == "__main__":
    main()
