"""Momentum ranking: the inputs, the 0-100 score, and the shortlist built on it."""
import numpy as np
import pandas as pd
import pytest
from conftest import synthetic

from model import (
    MOMENTUM_SKIP,
    add_momentum_score,
    momentum_inputs,
    rank_buy_candidates,
    ranking_column,
)
from portfolio import momentum_scores, rank_candidates, simulate_portfolio
from screener import merge_scan_frames


def prices(n=400, drift=0.001, noise=0.01, seed=0):
    steps = np.random.default_rng(seed).normal(drift, noise, n)
    return pd.Series(100 * np.exp(np.cumsum(steps)), index=pd.bdate_range("2024-01-01", periods=n))


def scan(n=40, **extra):
    """Trend and probability point in opposite directions, so tests can tell them apart."""
    return pd.DataFrame({
        "Symbol": [f"S{i}.NS" for i in range(n)], "Screen": "SELL",
        "Probability Up": [0.5 - 0.005 * i for i in range(n)],
        "Buy Score": [90.0 - i for i in range(n)],
        "Risk": 4.0, "Traded Value": 5.0, "Price Band": None,
        "Momentum 12m": np.arange(n, dtype=float), "Momentum 6m": np.arange(n, dtype=float),
        **extra,
    })


def test_inputs_are_moves_ending_a_month_ago_over_volatility():
    close = prices()
    log = np.log(close)
    vol = log.diff().tail(252).std()
    got = momentum_inputs(close)
    assert got["Momentum 12m"] == pytest.approx((log.iloc[-22] - log.iloc[-253]) / vol)
    assert got["Momentum 6m"] == pytest.approx((log.iloc[-22] - log.iloc[-127]) / vol)


def test_the_latest_month_only_changes_volatility():
    close = prices()
    crash = close.copy()
    crash.iloc[-MOMENTUM_SKIP:] *= np.linspace(1, 0.7, MOMENTUM_SKIP)
    before, after = momentum_inputs(close), momentum_inputs(crash)
    ratio = after["Momentum 12m"] / before["Momentum 12m"]
    assert ratio == pytest.approx(after["Momentum 6m"] / before["Momentum 6m"])


@pytest.mark.parametrize("close", [prices(252), pd.Series(100.0, index=range(400))])
def test_no_inputs_without_a_year_of_moving_prices(close):
    assert set(momentum_inputs(close).values()) == {None}


def test_score_is_measured_against_stocks_that_trade_enough():
    df = scan(4, **{"Traded Value": [5.0, 5.0, 0.1, 0.1]})
    df.loc[2, ["Momentum 12m", "Momentum 6m"]] = -10.0
    got = add_momentum_score(df)["Momentum"].tolist()
    assert got == [25.0, 75.0, 0.0, 100.0]
    df.loc[1, "Momentum 6m"] = None
    assert pd.isna(add_momentum_score(df)["Momentum"].iloc[1])


def test_shortlist_follows_momentum_not_the_model():
    picks = rank_buy_candidates(add_momentum_score(scan()))
    assert picks["Symbol"].tolist() == ["S39.NS", "S38.NS"]
    assert picks["Rank"].tolist() == [1, 2]
    risky = scan(Risk=[4.0] * 39 + [9.0])
    assert rank_buy_candidates(add_momentum_score(risky))["Symbol"].tolist() == ["S38.NS"]


def test_older_rankings_keep_the_rule_they_were_published_with():
    old = scan().drop(columns=["Momentum 12m", "Momentum 6m"])
    assert add_momentum_score(old) is old
    assert ranking_column(old) == "Buy Score"
    assert rank_buy_candidates(old)["Symbol"].tolist() == ["S0.NS", "S1.NS"]


def test_merging_batches_rescores_everything():
    df = scan()
    merged = merge_scan_frames(merge_scan_frames(None, df.iloc[:20]), df.iloc[20:])
    whole = add_momentum_score(df).set_index("Symbol")["Momentum"]
    assert merged["Symbol"].iloc[0] == "S39.NS"
    assert merged.set_index("Symbol")["Momentum"].sort_index().equals(whole.sort_index())


def _universe():
    frames = {s: synthetic(n=700, seed=i, volume=2e6) for i, s in enumerate("ABCDEF")}
    index = frames["A"].index
    traded = pd.DataFrame(1e9, index=index, columns=list(frames))
    return frames, index, traded


def test_backtest_scores_use_only_past_prices():
    frames, index, traded = _universe()
    day = index[-60]
    cut = {s: d.loc[:day] for s, d in frames.items()}
    full = momentum_scores(frames, traded, [day]).loc[day]
    assert full.notna().all()
    pd.testing.assert_series_equal(full, momentum_scores(cut, traded, [day]).loc[day])


def test_backtest_ranks_and_trades_on_momentum():
    frames, index, traded = _universe()
    day = index[-60]
    scores = momentum_scores(frames, traded, [day]).loc[day]
    nothing = pd.Series(np.nan, index=scores.index)
    ranked = rank_candidates(frames, day, nothing, traded.loc[day], nothing, nothing,
                             max_risk=10, min_quantile=0.5, momentum_row=scores)
    assert ranked == scores.sort_values(ascending=False).index[:3].tolist()

    probs = pd.DataFrame(0.1, index=index, columns=list(frames))      # the model likes nothing
    _, trades, _ = simulate_portfolio(frames, probs, day, top_n=2, rebalance_days=10, max_risk=10,
                                      min_quantile=0.5, rank_by="momentum")
    first = trades[trades["entry_date"] == trades["entry_date"].min()]
    assert set(first["symbol"]) == set(ranked[:2])
