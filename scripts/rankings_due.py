#!/usr/bin/env python3
# =============================
# scripts/rankings_due.py — does the nightly job still have work to do?
# =============================
"""Prints `due=true` or `due=false` for the Nightly rankings workflow.

The workflow is scheduled more than once a day because GitHub starts scheduled
runs late and sometimes drops them. The later runs only do work when the
published rankings don't cover the latest finished session yet. Standard
library only, so it can run before any dependency is installed.

On NSE holidays no new session exists, so every scheduled run is "due"; that
only costs a few minutes and republishes the same prices.
"""
import json
from datetime import UTC, date, datetime, time, timedelta
from pathlib import Path

META = Path(__file__).resolve().parent.parent / "rankings" / "rankings_meta.json"

# 16:00 IST, when data.py starts to trust the day's bar.
SESSION_FINAL_UTC = time(10, 30)


def latest_session(now):
    """Most recent weekday whose NSE session is over at `now` (UTC)."""
    day = now.date()
    if now.time() < SESSION_FINAL_UTC:
        day -= timedelta(days=1)
    while day.weekday() >= 5:
        day -= timedelta(days=1)
    return day


def is_due(meta, now):
    """True unless `meta` says the rankings already use the latest session."""
    try:
        return date.fromisoformat(meta["prices_through"]) < latest_session(now)
    except (KeyError, TypeError, ValueError):
        return True


def main():
    try:
        meta = json.loads(META.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        meta = {}
    print(f"due={'true' if is_due(meta, datetime.now(UTC)) else 'false'}")


if __name__ == "__main__":
    main()
