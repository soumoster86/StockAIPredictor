"""Regenerate the Android parity-test fixtures from the Python screener.

Run from the repo root after changing rank_buy_candidates in model.py:

    python android/tools/make_fixtures.py

Writes a sample of the current rankings, plus the shortlist Python produces for
several filter settings, to android/app/src/test/resources/.
"""
import json
import sys
from pathlib import Path

import pandas as pd

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "android" / "app" / "src" / "test" / "resources"
sys.path.insert(0, str(ROOT))

from model import rank_buy_candidates  # noqa: E402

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


def main():
    df = pd.read_csv(ROOT / "rankings" / "rankings_latest.csv").iloc[::4]
    OUT.mkdir(parents=True, exist_ok=True)
    csv_path = OUT / "rankings_sample.csv"
    df.to_csv(csv_path, index=False, lineterminator="\n")
    df = pd.read_csv(csv_path)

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
        print(cases[-1]["topPercent"], len(cases[-1]["symbols"]))
    (OUT / "expected_shortlists.json").write_text(
        json.dumps(cases, indent=1) + "\n", encoding="utf-8", newline="\n",
    )


if __name__ == "__main__":
    main()
