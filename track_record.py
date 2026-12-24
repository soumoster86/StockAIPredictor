# =============================
# track_record.py
# =============================
"""Live track record: what happened after each published shortlist.

Unlike the portfolio backtest, nothing here is simulated on old data: every
pick was published before the prices it is judged on existed.

The rule scored is the one a reader could have followed: buy the published
top picks at the next market open, sell at the close of the 10th trading day,
pay real costs. Each pick is paired with the Nifty 500 over exactly the same
sessions, so timing luck affects both sides equally.
"""
import json
import math
from pathlib import Path

import pandas as pd

from execution import market_frame
from model import SCREEN_HORIZON, rank_buy_candidates, ranking_column

ROOT = Path(__file__).resolve().parent
HISTORY_CSV = "picks_history.csv"
RECORD_JSON = "track_record.json"

BENCHMARK = "^CRSLDX"
TOP_N = 8                      # what the web and phone screeners show by default
HOLD_SESSIONS = SCREEN_HORIZON
LAST_ORDER_IST = "09:00"       # published later than this → buy the next session
MAX_DAILY_MOVE = 0.5           # a bigger close-to-close jump is a bad price
MIN_SESSIONS = 20              # never call a result sooner than this
CONCLUSIVE_T = 2.0             # ~95% confidence that the gap isn't luck
MAX_LISTED = 240               # most recent picks written out one by one

HISTORY_COLUMNS = [
    "Published", "Rank", "Symbol", "Name", "Price", "Probability Up", "Buy Score",
    "Method",
]


def picks_from_rankings(rankings, published):
    """The default top picks in one rankings table, as history rows."""
    picks = rank_buy_candidates(rankings, top_n=TOP_N)
    if picks.empty:
        return pd.DataFrame(columns=HISTORY_COLUMNS)
    return picks.assign(Published=published, Method=ranking_column(rankings))[HISTORY_COLUMNS]


def load_history(path):
    path = Path(path)
    if not path.exists():
        return pd.DataFrame(columns=HISTORY_COLUMNS)
    history = pd.read_csv(path)
    if "Method" not in history:
        history["Method"] = "Buy Score"      # everything published before momentum
    return history


def add_to_history(history, picks):
    """Append one publication; adding the same one again changes nothing."""
    if picks.empty:
        return history
    if history.empty:
        return picks.reset_index(drop=True)
    kept = history[~history["Published"].isin(picks["Published"])]
    return pd.concat([kept, picks], ignore_index=True).sort_values(
        ["Published", "Rank"]).reset_index(drop=True)


def buy_sessions(history, calendar):
    """{publication: position in `calendar` of the session it could be bought in}.

    When several publications precede the same open, only the last counts —
    it's the one a reader would have seen. Publications whose session hasn't
    happened yet are left out."""
    out = {}
    for published in sorted(history["Published"].unique()):
        t = pd.Timestamp(published).tz_convert("Asia/Kolkata").tz_localize(None)
        day = t.normalize()
        if t > day + pd.Timedelta(f"{LAST_ORDER_IST}:00"):
            day += pd.Timedelta(days=1)
        pos = int(calendar.searchsorted(day))
        if pos < len(calendar):
            out[pos] = published
    return {published: pos for pos, published in out.items()}


def _position(prices, index, sessions):
    """Daily (pick, index) net returns while one pick is held, or a reason it
    can't be scored. The position opens at the first session's open."""
    if prices is None or prices.empty:
        return "no price"
    first = sessions[0]
    before = prices.index[prices.index < first]
    if first not in prices.index or not len(before):
        return "no price"
    signal = before[-1]
    window = prices.loc[signal:sessions[-1]]
    fills = market_frame(prices.loc[:sessions[-1]])
    if not fills.at[signal, "can_buy"]:
        return "locked"

    # Suspended days carry the last price forward.
    close = window["Close"].reindex(sessions).ffill()
    entry = window["Close"].iloc[0] * (1 + fills.at[signal, "gap"])
    pick = close / close.shift().fillna(entry) - 1
    if not math.isfinite(entry) or pick.abs().max() > MAX_DAILY_MOVE:
        return "no price"
    pick.iloc[0] = (1 + pick.iloc[0]) * (1 - fills.at[signal, "buy_cost"]) - 1
    if len(sessions) == HOLD_SESSIONS:
        sell_cost = fills["sell_cost"].dropna().iloc[-1]
        pick.iloc[-1] = (1 + pick.iloc[-1]) * (1 - sell_cost) - 1

    bench = index["Close"].loc[sessions]
    bench = bench / bench.shift().fillna(index.at[first, "Open"]) - 1
    return pick, bench


def score_history(history, prices, index):
    """Score every publication in `history`.

    prices: {symbol: OHLCV}; index: OHLC of the benchmark, whose dates are the
    trading calendar. Returns a JSON-ready dict, or None when nothing could
    have been bought yet."""
    index = index[["Open", "Close"]].dropna()
    calendar = index.index
    starts = buy_sessions(history, calendar)
    rows, daily, methods = [], [], []
    skipped = {"locked": 0, "no price": 0}
    for published, group in history.groupby("Published"):
        if published not in starts:
            continue
        sessions = calendar[starts[published]:starts[published] + HOLD_SESSIONS]
        for _, pick in group.iterrows():
            held = _position(prices.get(pick["Symbol"]), index, sessions)
            if isinstance(held, str):
                skipped[held] += 1
                continue
            mine, bench = held
            daily.append(pd.DataFrame({"pick": mine, "nifty": bench}))
            methods.append(pick["Method"])
            rows.append({
                "symbol": pick["Symbol"],
                "name": pick["Name"],
                "bought": str(sessions[0].date()),
                "last": str(sessions[-1].date()),
                "closed": len(sessions) == HOLD_SESSIONS,
                "return": round(float((1 + mine).prod() - 1), 5),
                "nifty": round(float((1 + bench).prod() - 1), 5),
            })
    if not rows:
        return None

    curve, summary = _summarize(rows, daily)
    by_method = []
    for method in sorted(set(methods), key=methods.index, reverse=True):   # newest first
        mine = [i for i, m in enumerate(methods) if m == method]
        part, result = _summarize([rows[i] for i in mine], [daily[i] for i in mine])
        by_method.append({"method": method, "first_buy": str(part.index[0].date()),
                          "last": str(part.index[-1].date()), **result})
    summary.update({"could_not_buy": skipped["locked"], "no_price": skipped["no price"]})
    rows.sort(key=lambda r: r["bought"], reverse=True)   # stable: keeps rank order
    return {
        "prices_through": str(calendar[-1].date()),
        "first_buy": str(curve.index[0].date()),
        "top_n": TOP_N,
        "hold_sessions": HOLD_SESSIONS,
        "summary": summary,
        "methods": by_method,
        "curve": [
            [str(d.date()), round(float(p) * 100, 2), round(float(n) * 100, 2)]
            for d, p, n in curve[["pick", "nifty"]].itertuples()
        ],
        "picks": rows[:MAX_LISTED],
    }


def _summarize(rows, daily):
    """(daily value curve, summary dict) for a set of scored picks."""
    # Money spread evenly over every pick held that day, against the same
    # money in the index at the same times.
    by_day = pd.concat(daily).groupby(level=0).mean()
    curve = (1 + by_day).cumprod()
    gap = by_day["pick"] - by_day["nifty"]
    spread = float(gap.std()) if len(gap) > 1 else 0.0
    t_stat = float(gap.mean()) / (spread / math.sqrt(len(gap))) if spread else 0.0
    if len(gap) < MIN_SESSIONS or abs(t_stat) < CONCLUSIVE_T:
        verdict = "too_early"
    else:
        verdict = "ahead" if t_stat > 0 else "behind"

    closed = pd.DataFrame([r for r in rows if r["closed"]])
    summary = {
        "closed": len(closed),
        "open": len(rows) - len(closed),
        "stocks": len({r["symbol"] for r in rows}),
        "sessions": len(by_day),
        "total_return": round(float(curve["pick"].iloc[-1] - 1), 5),
        "total_nifty": round(float(curve["nifty"].iloc[-1] - 1), 5),
        "avg_return": None, "avg_nifty": None, "beat_nifty": None, "made_money": None,
        "t_stat": round(t_stat, 2),
        "verdict": verdict,
    }
    if len(closed):
        summary.update({
            "avg_return": round(float(closed["return"].mean()), 5),
            "avg_nifty": round(float(closed["nifty"].mean()), 5),
            "beat_nifty": round(float((closed["return"] > closed["nifty"]).mean()), 4),
            "made_money": round(float((closed["return"] > 0).mean()), 4),
        })
    return curve, summary


def load_track_record(directory):
    """The published record, or None when absent or unreadable."""
    try:
        record = json.loads((Path(directory) / RECORD_JSON).read_text(encoding="utf-8"))
        return record if record["summary"] and record["curve"] else None
    except (OSError, ValueError, KeyError, TypeError):
        return None
