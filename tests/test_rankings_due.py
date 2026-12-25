"""When the nightly rankings job should run, and what it records."""
from collections import Counter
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


def test_a_session_without_closing_prices_does_not_count():
    """Yahoo listed 24 December for every stock but had few closes: scores used the 23rd."""
    nan = float("nan")

    def frame(last):
        return pd.DataFrame({"Close": [1.0, last]}, index=pd.to_datetime(["2026-12-23", "2026-12-24"]))

    prices = {"A.NS": frame(1.0), "B.NS": frame(nan), "C.NS": frame(nan), "D.NS": frame(nan)}
    with pytest.MonkeyPatch.context() as m:
        m.setattr(screener, "fetch_index", lambda: None)
        m.setattr(screener, "global_model_available", lambda: False)
        m.setattr(screener, "fetch_many", lambda syms: {s: prices[s] for s in syms})
        _, _, meta = screener.scan_universe([(s, s) for s in prices], pause_s=0)
    assert meta["prices_through"] == "2026-12-23"
    assert meta["latest_session_share"] == 0.25


def test_coverage_ignores_a_stray_date_but_not_a_split():
    assert screener.session_coverage(Counter({"2026-12-24": 1990, "2026-12-25": 3})) == (
        "2026-12-24", pytest.approx(0.998, abs=1e-3))
    assert screener.session_coverage(Counter({"2026-12-23": 1423, "2026-12-24": 663}))[1] < 0.35
    assert screener.session_coverage(Counter()) == (None, 0.0)


@pytest.mark.parametrize("share, published", [(0.32, False), (0.97, True)])
def test_mixed_sessions_are_not_published(monkeypatch, tmp_path, share, published):
    from scripts import precompute_rankings as job

    rows = pd.DataFrame({"Symbol": [f"S{i}.NS" for i in range(20)]})
    meta = {"n_requested": 20, "n_scored": 20, "n_failed": 0, "engine": "global",
            "elapsed_s": 1.0, "latest_session_share": share}
    logged = []
    monkeypatch.setattr(job, "scan_universe", lambda *a, **k: (rows, [], dict(meta)))
    monkeypatch.setattr(job, "_log_to_supabase", lambda m, status, **k: logged.append(status) or {"ok": True})
    watch = tmp_path / "w.csv"
    watch.write_text("Name,Symbol\n" + "\n".join(f"N{i},S{i}.NS" for i in range(20)), encoding="utf-8")
    monkeypatch.setattr("sys.argv", ["job", "--stocks", str(watch), "--out", str(tmp_path / "out")])
    if published:
        assert job.main() == 0
    else:
        with pytest.raises(SystemExit, match="32% of stocks"):
            job.main()
    assert (tmp_path / "out" / screener.RANKINGS_CSV).exists() is published
    assert logged == ["success" if published else "failed"]
