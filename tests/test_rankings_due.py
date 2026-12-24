"""When the nightly rankings job should run, and what it records."""
from datetime import UTC, date, datetime

import pandas as pd
import pytest

import screener
from scripts.rankings_due import is_due, latest_session


def at(text):
    return datetime.fromisoformat(text).replace(tzinfo=UTC)


@pytest.mark.parametrize("now, expected", [
    ("2026-12-24T10:29", date(2026, 12, 23)),   # Thursday, bar not final yet
    ("2026-12-24T10:30", date(2026, 12, 24)),
    ("2026-12-26T12:00", date(2026, 12, 25)),   # Saturday
    ("2026-12-28T03:00", date(2026, 12, 25)),   # Monday before the open
])
def test_latest_session(now, expected):
    assert latest_session(at(now)) == expected


def test_backup_run_is_skipped_only_when_prices_are_current():
    now = at("2026-12-24T15:47")
    assert not is_due({"prices_through": "2026-12-24"}, now)
    assert is_due({"prices_through": "2026-12-23"}, now)


@pytest.mark.parametrize("meta", [{}, {"prices_through": None}, {"prices_through": "?"}, []])
def test_unknown_price_date_counts_as_due(meta):
    assert is_due(meta, at("2026-12-24T15:47"))


def test_scan_records_the_most_common_last_bar(monkeypatch):
    def frame(day):
        return pd.DataFrame({"Close": [1.0]}, index=pd.to_datetime([day]))

    prices = {
        "A.NS": frame("2026-12-24"), "B.NS": frame("2026-12-24"),
        "C.NS": frame("2026-11-02"), "D.NS": pd.DataFrame(),
    }
    monkeypatch.setattr(screener, "fetch_index", lambda: None)
    monkeypatch.setattr(screener, "global_model_available", lambda: False)
    monkeypatch.setattr(screener, "fetch_many", lambda syms: {s: prices[s] for s in syms})
    _, failures, meta = screener.scan_universe([(s, s) for s in prices], batch_size=3, pause_s=0)
    assert meta["prices_through"] == "2026-12-24"
    assert len(failures) == 4


def test_scan_with_no_data_has_no_price_date(monkeypatch):
    monkeypatch.setattr(screener, "fetch_index", lambda: None)
    monkeypatch.setattr(screener, "global_model_available", lambda: False)
    monkeypatch.setattr(screener, "fetch_many", lambda syms: {})
    _, _, meta = screener.scan_universe([("A", "A.NS")], pause_s=0)
    assert meta["prices_through"] is None
