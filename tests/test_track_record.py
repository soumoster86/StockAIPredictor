"""Live track record: buy dates, scoring against the index, and the history file."""
import json

import numpy as np
import pandas as pd
import pytest

from track_record import (
    HOLD_SESSIONS,
    add_to_history,
    buy_sessions,
    load_history,
    load_track_record,
    picks_from_rankings,
    score_history,
)

DAYS = pd.bdate_range("2026-09-01", periods=80)


def ohlcv(close, open_=None):
    close = pd.Series(np.asarray(close, float), index=DAYS)
    open_ = close.shift().fillna(close.iloc[0]) if open_ is None else open_
    return pd.DataFrame({
        "Open": open_, "High": np.maximum(open_, close) * 1.01,
        "Low": np.minimum(open_, close) * 0.99, "Close": close, "Volume": 5e6,
    })


def growth(rate):
    return ohlcv(100 * (1 + rate) ** np.arange(len(DAYS)))


def history(*rows):
    return pd.DataFrame(
        [{"Published": p, "Rank": i, "Symbol": s, "Name": s, "Price": 1.0,
          "Probability Up": 0.5, "Buy Score": 50.0, "Method": "Buy Score"} for i, (p, s) in enumerate(rows, 1)])


def after_close(day):
    return f"{DAYS[day].date()}T13:00:00Z"


def test_buy_session_is_the_next_open_the_reader_could_reach():
    day = DAYS[10]
    h = history(
        (f"{day.date()}T03:00:00Z", "A"),                      # 08:30 IST: today
        (f"{DAYS[11].date()}T03:42:00Z", "B"),                 # 09:12 IST: too late
        (after_close(20), "C"), (f"{DAYS[21].date()}T01:00:00Z", "D"),  # same open: last wins
        (after_close(79), "E"),                                # next session unknown
    )
    got = {h.set_index("Published").at[p, "Symbol"]: i for p, i in buy_sessions(h, DAYS).items()}
    assert got == {"A": 10, "B": 12, "D": 21}


def test_buy_session_skips_holidays():
    calendar = DAYS.delete(11)
    assert list(buy_sessions(history((after_close(10), "A")), calendar).values()) == [11]
    assert calendar[11] == DAYS[12]


def test_pick_and_index_are_measured_over_the_same_sessions():
    rec = score_history(history((after_close(20), "A")), {"A": growth(0.01)}, growth(0.002))
    pick = rec["picks"][0]
    assert (pick["bought"], pick["last"]) == (str(DAYS[21].date()), str(DAYS[30].date()))
    assert pick["closed"]
    assert pick["nifty"] == pytest.approx(1.002 ** HOLD_SESSIONS - 1, abs=1e-4)
    gross = 1.01 ** HOLD_SESSIONS - 1
    assert gross - 0.01 < pick["return"] < gross - 0.002       # costs were charged
    s = rec["summary"]
    assert (s["closed"], s["open"], s["beat_nifty"], s["sessions"]) == (1, 0, 1.0, HOLD_SESSIONS)
    assert s["total_return"] == pytest.approx(pick["return"], abs=1e-4)


def test_open_picks_count_in_the_curve_but_not_the_averages():
    rec = score_history(history((after_close(75), "A")), {"A": growth(0.01)}, growth(0.0))
    s = rec["summary"]
    assert (s["closed"], s["open"], s["avg_return"], s["beat_nifty"]) == (0, 1, None, None)
    assert len(rec["curve"]) == 4


def test_unbuyable_and_unpriced_picks_are_counted_not_hidden():
    locked = growth(0.0)
    locked.loc[DAYS[21]:, ["Open", "High", "Low", "Close"]] = 105.0   # one-price session, +5%
    split = growth(0.0)
    split.loc[DAYS[25]:, ["Open", "High", "Low", "Close"]] /= 5       # unadjusted split
    h = history(*[(after_close(20), s) for s in ("OK", "LOCKED", "SPLIT", "GONE")])
    rec = score_history(
        h, {"OK": growth(0.0), "LOCKED": locked, "SPLIT": split, "GONE": pd.DataFrame()},
        growth(0.0))
    s = rec["summary"]
    assert (s["closed"], s["could_not_buy"], s["no_price"]) == (1, 1, 2)


def test_verdict_needs_both_time_and_a_clear_gap():
    rng = np.random.default_rng(0)
    noisy = ohlcv(100 * np.cumprod(1 + 0.01 + rng.normal(0, 0.002, len(DAYS))))
    short = history((after_close(20), "A"))
    long = history(*[(after_close(d), "A") for d in range(20, 60)])
    index = growth(0.0)
    assert score_history(short, {"A": noisy}, index)["summary"]["verdict"] == "too_early"
    assert score_history(long, {"A": noisy}, index)["summary"]["verdict"] == "ahead"
    assert score_history(long, {"A": index}, noisy)["summary"]["verdict"] == "behind"


def test_nothing_to_score_yet():
    assert score_history(history((after_close(79), "A")), {}, growth(0.0)) is None


def test_history_is_append_only_and_idempotent(tmp_path):
    n = 40
    rankings = pd.DataFrame({
        "Symbol": [f"S{i}.NS" for i in range(n)], "Name": "x", "Price": 10.0,
        "Probability Up": np.linspace(0.6, 0.3, n), "Buy Score": 60.0, "Risk": 5.0,
        "Traded Value": 20.0, "Price Band": np.nan,
    })
    first = picks_from_rankings(rankings, after_close(1))
    assert first["Symbol"].tolist() == ["S0.NS", "S1.NS"]              # top 5% of 40
    path = tmp_path / "picks_history.csv"
    assert load_history(path).empty
    add_to_history(load_history(path), first).to_csv(path, index=False)
    again = add_to_history(load_history(path), first)
    assert len(again) == 2
    both = add_to_history(again, picks_from_rankings(rankings, after_close(2)))
    assert both["Published"].tolist() == [after_close(1)] * 2 + [after_close(2)] * 2


def test_load_track_record_tolerates_missing_or_damaged_files(tmp_path):
    assert load_track_record(tmp_path) is None
    path = tmp_path / "track_record.json"
    for text in ("{", "[]", '{"summary": {}}'):
        path.write_text(text, encoding="utf-8")
        assert load_track_record(tmp_path) is None
    rec = score_history(history((after_close(20), "A")), {"A": growth(0.0)}, growth(0.0))
    path.write_text(json.dumps(rec), encoding="utf-8")
    assert load_track_record(tmp_path)["summary"]["closed"] == 1


def test_each_ranking_method_is_also_scored_on_its_own():
    h = history((after_close(20), "A"), (after_close(40), "B")).assign(
        Method=["Buy Score", "Momentum"])
    rec = score_history(h, {"A": growth(-0.01), "B": growth(0.01)}, growth(0.002))
    new, old = rec["methods"]
    assert (new["method"], old["method"]) == ("Momentum", "Buy Score")
    assert new["total_return"] > 0 > old["total_return"]
    assert (old["first_buy"], old["last"]) == (str(DAYS[21].date()), str(DAYS[30].date()))
    assert rec["summary"]["closed"] == new["closed"] + old["closed"] == 2   # nothing dropped


def test_history_saved_before_momentum_is_labelled(tmp_path):
    path = tmp_path / "h.csv"
    history((after_close(20), "A")).drop(columns="Method").to_csv(path, index=False)
    assert load_history(path)["Method"].tolist() == ["Buy Score"]
