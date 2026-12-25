"""Pure strategy/analytics logic — every function with hand-checkable math."""
import numpy as np
import pandas as pd

from data import FEATURES, add_features
from execution import signal_label
from model import (
    build_positions,
    calibration_metrics,
    clean_screen,
    compute_risk_score,
    compute_trade_plan,
    find_support_resistance,
    performance_stats,
    position_size,
    predict,
    screen_flag,
    tune_thresholds,
)


def test_build_positions_hysteresis():
    probs = np.array([0.7, 0.55, 0.35, 0.55, 0.8])
    assert build_positions(probs, 0.6, 0.4).tolist() == [1, 1, 0, 0, 1]


def test_performance_stats_hand_check():
    pos = np.array([1.0, 1, 0, 0, 1])
    rets = np.array([0.01, -0.01, 0.02, -0.02, 0.01])
    s = performance_stats(pos, rets, cost=0.001)
    expected = np.prod(1 + np.array([0.009, -0.01, -0.001, 0.0, 0.009])) - 1
    assert abs(s["total_return"] - expected) < 1e-12
    assert s["n_trades"] == 2 and s["exposure"] == 0.6
    assert abs(s["win_rate"] - 2 / 3) < 1e-12


def test_tune_thresholds_finds_planted_edge():
    rng = np.random.default_rng(1)
    probs = rng.uniform(0.2, 0.8, 400)
    rets = np.where(probs > 0.6, 0.01, -0.002) + rng.normal(0, 0.001, 400)
    entry, _ = tune_thresholds(probs, rets)
    assert entry >= 0.6


def test_screener_keeps_only_the_sell_call():
    assert [screen_flag(p) for p in (0.20, 0.44, 0.45, 0.55, 0.90)] == ["SELL", "SELL", "-", "-", "-"]
    old = pd.DataFrame({"Screen": ["BUY", "HOLD", "SELL", None]})
    assert list(clean_screen(old)["Screen"]) == ["-", "-", "SELL", "-"]
    assert clean_screen(None) is None


def test_stock_page_reading_is_not_worded_as_a_call():
    for value in ("BUY", "HOLD", "SELL"):
        assert value not in signal_label(value).upper().split()


def test_predict_signal_uses_tuned_thresholds_not_rating_bands():
    class DummyPredictor:
        def __init__(self, prob):
            self.prob = prob

        def predict_last(self, _):
            return self.prob

    class IdentityScaler:
        def transform(self, x):
            return x

    data = pd.DataFrame({feat: [0.0] for feat in FEATURES})

    assert predict(DummyPredictor(0.58), IdentityScaler(), data, thresholds=(0.55, 0.45))[0] == "BUY"
    assert predict(DummyPredictor(0.50), IdentityScaler(), data, thresholds=(0.55, 0.45))[0] == "HOLD"
    assert predict(DummyPredictor(0.40), IdentityScaler(), data, thresholds=(0.55, 0.45))[0] == "SELL"


def test_risk_score_orders_calm_vs_wild():
    rng = np.random.default_rng(0)

    def make(vol):
        idx = pd.bdate_range("2023-01-01", periods=400)
        c = pd.Series(100 * np.exp(np.cumsum(rng.normal(0.0003, vol, 400))), index=idx)
        return add_features(pd.DataFrame({
            "Open": c, "High": c * (1 + vol), "Low": c * (1 - vol),
            "Close": c, "Volume": np.full(400, 1e6)}, index=idx))

    calm, wild = compute_risk_score(make(0.004)), compute_risk_score(make(0.045))
    assert calm["score"] < wild["score"] and calm["level"] == "Low"


def test_calibration_metrics_separate_good_from_overconfident():
    rng = np.random.default_rng(0)
    p = rng.uniform(0.2, 0.8, 5000)
    y_good = (rng.uniform(size=5000) < p).astype(float)
    y_over = (rng.uniform(size=5000) < 0.5 + 0.3 * (p - 0.5)).astype(float)
    assert calibration_metrics(p, y_over)["ece"] > 2 * calibration_metrics(p, y_good)["ece"]


def _swingy_stock():
    idx = pd.bdate_range("2024-01-01", periods=400)
    t = np.arange(400)
    close = pd.Series(1512.5 + 62.5 * np.sin(t / 18.0)
                      + np.random.default_rng(7).normal(0, 2, 400), index=idx)
    close.iloc[-1] = 1525.0
    return add_features(pd.DataFrame({
        "Open": close, "High": close + 4, "Low": close - 4,
        "Close": close, "Volume": np.full(400, 1e6)}, index=idx))


def test_support_resistance_bracket_price():
    sr = find_support_resistance(_swingy_stock())
    assert sr["support"] < sr["price"] < sr["resistance"]
    assert 1430 < sr["support"] < 1480 and 1545 < sr["resistance"] < 1595


def test_trade_plan_arithmetic_and_fallbacks():
    d = _swingy_stock()
    sr = find_support_resistance(d)
    plan = compute_trade_plan(d, sr["support"], sr["resistance"])
    assert plan["stop"] < plan["entry"] < plan["target"]
    rr = (plan["target"] - plan["entry"]) / (plan["entry"] - plan["stop"])
    assert abs(rr - plan["reward_risk"]) < 1e-9
    plan2 = compute_trade_plan(d, None, None)
    assert "ATR" in plan2["stop_basis"] and "ATR" in plan2["target_basis"]


def test_position_size_formula_and_caps():
    ps = position_size(1_000_000, 1.0, 1525, 1480)
    assert ps["shares"] == 222 and ps["risk_amount"] == 10_000
    capped = position_size(100_000, 2.0, 1000, 999)
    assert capped["shares"] == 100 and capped["capped_by_capital"]
    assert position_size(100_000, 1.0, 1000, 1000) is None


def test_trade_plan_rejects_noise_tight_support_stop():
    """A support sitting almost at entry must NOT create a noise-tight stop
    (the 1:13.6 R:R bug). The stop distance is floored at 0.5x ATR."""
    from model import compute_trade_plan
    idx = pd.bdate_range("2024-01-01", periods=60)
    d = pd.DataFrame(index=idx)
    d["Close"] = 122.13
    d["ATR_pct"] = 3.4 / 122.13          # ATR = 3.4

    p = compute_trade_plan(d, support=122.0, resistance=136.0)
    assert (p["entry"] - p["stop"]) >= 0.5 * 3.4 - 0.01
    assert p["stop_basis"] == "1.5× ATR below entry"
    assert p["reward_risk"] < 8

    p2 = compute_trade_plan(d, support=120.0, resistance=136.0)
    assert p2["stop_basis"] == "just below the nearest support"


def _mini_stock_frame(seed, n=400, start="2018-01-01"):
    """Synthetic OHLCV + features for global-pool tests."""
    rng = np.random.default_rng(seed)
    idx = pd.bdate_range(start, periods=n)
    rets = rng.normal(0.0004, 0.015, n)
    close = 100 * np.exp(np.cumsum(rets))
    df = pd.DataFrame({
        "Open": close * (1 + rng.normal(0, 0.002, n)),
        "High": close * (1 + np.abs(rng.normal(0.005, 0.003, n))),
        "Low": close * (1 - np.abs(rng.normal(0.005, 0.003, n))),
        "Close": close,
        "Volume": rng.integers(1e5, 1e6, n),
    }, index=idx)
    return add_features(df)


def test_train_global_uses_time_split_not_shuffle():
    """Pooled global training must cut by calendar date (with embargo)."""
    from model import train_global_predictor

    frames = {
        "AAA.NS": _mini_stock_frame(1, 450, "2018-01-01"),
        "BBB.NS": _mini_stock_frame(2, 450, "2018-03-01"),
        "CCC.NS": _mini_stock_frame(3, 450, "2018-06-01"),
    }
    _, _, metrics = train_global_predictor(
        frames, "Target_1", model_type="Neural Network", train_frac=0.8,
    )
    assert metrics["split"] == "time"
    assert metrics["n_train"] >= 300
    assert metrics["n_test"] >= 50
    assert metrics["embargo_days"] == 1
    assert "cut_date" in metrics
    assert metrics["n_stocks"] == 3


def test_buy_score_orders_strong_over_weak():
    from model import buy_score, rank_buy_candidates

    strong = buy_score(0.72, accuracy=0.58, baseline=0.50, risk=3.0,
                       reward_risk=2.5, to_support=0.03)
    weak = buy_score(0.52, accuracy=0.48, baseline=0.50, risk=9.0,
                     reward_risk=1.0, to_support=0.25)
    assert 0 <= weak < strong <= 100

    df = pd.DataFrame([
        {"Name": "A", "Symbol": "A.NS", "Screen": "BUY", "Probability Up": 0.70,
         "Test Acc": 0.56, "Baseline": 0.50, "Risk": 4.0, "Reward Risk": 2.0,
         "To Support": 0.02, "Buy Score": strong},
        {"Name": "B", "Symbol": "B.NS", "Screen": "BUY", "Probability Up": 0.56,
         "Test Acc": 0.49, "Baseline": 0.50, "Risk": 5.0, "Reward Risk": 1.5,
         "To Support": 0.10, "Buy Score": weak},
        {"Name": "C", "Symbol": "C.NS", "Screen": "SELL", "Probability Up": 0.40,
         "Test Acc": 0.55, "Baseline": 0.50, "Risk": 3.0, "Reward Risk": 2.0,
         "To Support": 0.01, "Buy Score": 30.0},
    ])
    # require_edge drops B (acc < baseline); SELL C excluded
    picks = rank_buy_candidates(df, min_prob=0.55, max_risk=8.0,
                                require_edge=True, top_n=5)
    assert list(picks["Symbol"]) == ["A.NS"]
    assert picks.iloc[0]["Rank"] == 1


def test_quick_scan_global_uses_frozen_weights():
    """Scanner global path must not train a new tree; returns source=global."""
    from data import FEATURES
    from model import quick_scan_global, train_global_predictor

    frames = {
        "AAA.NS": _mini_stock_frame(20, 500),
        "BBB.NS": _mini_stock_frame(21, 500),
    }
    predictor, scaler, _ = train_global_predictor(
        frames, "Target_1", model_type="Neural Network",
    )
    bundle = {"predictor": predictor, "scaler": scaler, "features": list(FEATURES)}
    scan = quick_scan_global(frames["AAA.NS"], bundle=bundle)
    assert scan is not None
    assert scan["source"] == "global"
    assert scan["model"] == "Global"
    assert 0.0 <= scan["probability"] <= 1.0
    assert scan["signal"] in ("SELL", "-")


def test_predict_with_global_sets_honest_oos_note():
    from data import FEATURES
    from model import predict_with_global, train_global_predictor

    frames = {
        "AAA.NS": _mini_stock_frame(10, 500),
        "BBB.NS": _mini_stock_frame(11, 500),
    }
    predictor, scaler, _ = train_global_predictor(
        frames, "Target_1", model_type="Neural Network",
    )
    bundle = {"predictor": predictor, "scaler": scaler, "features": list(FEATURES)}
    out = predict_with_global(frames["AAA.NS"], bundle, calibrate=False)
    metrics = out[2]
    assert metrics["source"] == "global"
    note = metrics["oos_note"].lower()
    assert "indicative" in note or "not fully out-of-sample" in note
