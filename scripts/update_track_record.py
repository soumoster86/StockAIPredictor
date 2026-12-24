#!/usr/bin/env python3
"""Record today's top picks and rescore every past one → rankings/

    python scripts/update_track_record.py              # after precompute_rankings.py
    python scripts/update_track_record.py --backfill   # rebuild the history from git

Writes picks_history.csv (what was published, append-only) and
track_record.json (how it turned out). The nightly job runs this after the
rankings. Backfill reads every rankings file ever committed since the current
model and shortlist rules went live, so it needs the full git history.
"""
from __future__ import annotations

import argparse
import io
import json
import subprocess
import sys
from datetime import UTC, datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

import pandas as pd  # noqa: E402

from data import fetch_data, fetch_many  # noqa: E402
from screener import RANKINGS_CSV, RANKINGS_DIR, RANKINGS_META, SCAN_BATCH  # noqa: E402
from track_record import (  # noqa: E402
    BENCHMARK,
    HISTORY_COLUMNS,
    HISTORY_CSV,
    RECORD_JSON,
    add_to_history,
    load_history,
    picks_from_rankings,
    score_history,
)

# First rankings from the current 10-day model and top-5% shortlist. Rankings
# without a Momentum column are replayed with the Buy Score rule they used.
LIVE_SINCE = "2026-10-04"


def git_history():
    """Top picks from every rankings file committed since LIVE_SINCE."""
    def git(*args):
        return subprocess.run(["git", *args], cwd=ROOT, capture_output=True, check=True).stdout

    history = pd.DataFrame(columns=HISTORY_COLUMNS)
    commits = git("log", "--reverse", "--format=%H", f"--since={LIVE_SINCE}T00:00:00Z",
                  "--", f"rankings/{RANKINGS_CSV}").decode().split()
    for commit in commits:
        rankings = pd.read_csv(io.BytesIO(git("show", f"{commit}:rankings/{RANKINGS_CSV}")))
        meta = json.loads(git("show", f"{commit}:rankings/{RANKINGS_META}"))
        history = add_to_history(history, picks_from_rankings(rankings, meta["generated_at"]))
    return history


def main():
    ap = argparse.ArgumentParser(description="Update the live track record")
    ap.add_argument("--backfill", action="store_true", help="Rebuild the history from git")
    ap.add_argument("--dir", type=Path, default=RANKINGS_DIR, help="Rankings folder")
    args = ap.parse_args()

    if args.backfill:
        history = git_history()
    else:
        meta = json.loads((args.dir / RANKINGS_META).read_text(encoding="utf-8"))
        rankings = pd.read_csv(args.dir / RANKINGS_CSV)
        history = add_to_history(load_history(args.dir / HISTORY_CSV),
                                 picks_from_rankings(rankings, meta["generated_at"]))
    history.to_csv(args.dir / HISTORY_CSV, index=False, lineterminator="\n")
    print(f"{len(history)} picks from {history['Published'].nunique()} rankings")

    index = fetch_data(BENCHMARK)
    if index is None or index.empty:
        sys.exit(f"No prices for {BENCHMARK}; keeping the previous track record.")
    symbols = list(history["Symbol"].unique())
    prices = {}
    for i in range(0, len(symbols), SCAN_BATCH):
        prices.update(fetch_many(symbols[i:i + SCAN_BATCH]))
    # One retry for whatever Yahoo dropped.
    prices.update(fetch_many([s for s in symbols if prices[s].empty]))

    record = score_history(history, prices, index)
    if record is None:
        print("Nothing to score yet.")
        return 0
    s = record["summary"]
    scored = s["closed"] + s["open"]
    if s["no_price"] > 0.1 * (scored + s["no_price"]):
        sys.exit(f"{s['no_price']} picks have no prices; keeping the previous track record.")
    record = {"updated_at": datetime.now(UTC).strftime("%Y-%m-%dT%H:%M:%SZ"), **record}
    (args.dir / RECORD_JSON).write_text(
        json.dumps(record, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8")
    print(json.dumps(s, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
