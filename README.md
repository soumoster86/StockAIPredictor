# AI Stock Trend Predictor

An access-controlled Streamlit web app for AI-assisted stock analysis. It is
designed primarily for NSE stocks, but it can analyze any ticker supported by
Yahoo Finance.

The app predicts the probability of a meaningful future up move, turns that
probability into a long-only entry and exit rule, tests that rule with
backtests and walk-forward testing, and helps the user plan position size,
stop loss, target, and risk.

> Important: This project is for education and decision support only. It is not
> investment advice, financial advice, or a recommendation service. In India,
> providing paid stock recommendations may require SEBI registration. Past
> performance does not guarantee future returns.

---

## Table of Contents

- [Features](#features)
- [What the App Predicts](#what-the-app-predicts)
- [What happened to BUY, HOLD and SELL](#what-happened-to-buy-hold-and-sell)
- [How the Model Works](#how-the-model-works)
- [Project Structure](#project-structure)
- [Tech Stack](#tech-stack)
- [Local Setup](#local-setup)
- [Authentication Setup](#authentication-setup)
- [Running the App](#running-the-app)
- [Deployment](#deployment)
- [Testing](#testing)
- [Custom Stock Universe](#custom-stock-universe)
- [Known Limitations](#known-limitations)
- [Security Notes](#security-notes)
- [License](#license)

---

## Features

### Stock Analysis

- Select a stock from `stocks.csv` or enter a custom Yahoo Finance ticker.
- View latest close, daily move, and a 30-day sparkline.
- Analyze NSE tickers such as `RELIANCE.NS`, `INFY.NS`, `NETWEB.NS`, and any
  other Yahoo Finance-compatible symbol.
- A data-quality gate cleans bad ticks, non-positive prices, and unadjusted
  splits before any feature is computed, so corrupt input can't distort the model.
- Watchlist data is fetched in one batched request (not one call per stock),
  which is faster and far more resistant to Yahoo rate limits.

### AI Model Options

The app supports multiple model types:

- Ensemble: Neural Network + Random Forest + XGBoost, when XGBoost is installed.
- Neural Network: tabular PyTorch MLP.
- LSTM: sequence model using the latest 20 trading days.
- GRU: sequence model using the latest 20 trading days.
- Global model: a single model pre-trained on the pooled history of every stock
  in the watchlist (run `train_global.py` offline). When its artifacts are
  present the app prefers it automatically, falling back to a per-stock model
  otherwise. Toggle it from the sidebar.

All model types use the same feature pipeline, chronological train-validation-
test split, threshold tuning, backtesting, and explainability flow.

### Model reading

The stock page shows the model's chance of a meaningful rise tomorrow, and where
it sits against two levels tuned for that stock: **above the entry level**,
**between levels**, or **below the exit level**. It is not a buy or sell call
(see [below](#what-happened-to-buy-hold-and-sell)). The backtest and the journal
use the levels as a long-only rule.

### Scanner

The Scanner tab screens the entire watchlist quickly. The shortlist is the
**top 5%** of liquid stocks by **momentum**, strongest first. Each stock is also
scored with the pre-trained **10-day** global model; its probability and Buy
Score are shown for reference. Review the shortlist about every **10 trading
days**.

#### How the shortlist is ranked

Momentum (0 to 100) compares a stock's price trend with every stock trading at
least ₹1 crore a day. It averages the 12-month and 6-month moves, leaves out the
latest month, and divides by the stock's volatility.

It was picked by a walk-forward test on 2,083 NSE stocks. The model was refitted
every one to two years on earlier data only. Each ranking was followed the same
way: hold the top 8, review every 10 trading days, keep a stock while it stays in
the top 16, buy at the next open, pay estimated costs. The ranking was chosen on
2018 to 2022 and then checked on the years after.

| Ranked on | 2018–2022, per year | 2023–Sep 2026, per year | Costs per year | New names in the top 8 each day |
|---|---|---|---|---|
| Buy Score (used until December 2026) | −2.3% | −2.8% | ~10.5% | 4.8 |
| Model probability | +0.8% | +3.8% | ~10.2% | 4.4 |
| Model probability, 10-day average | +5.8% | +4.5% | ~7.8% | 1.2 |
| **Momentum** | **+19.1%** | **+25.4%** | ~4.2% | 1.2 |
| Nifty 500 (price index) | +10.2% | +10.3% | — | — |
| Average liquid stock, before costs | +10.6% | +19.8% | — | — |

Read these with care:

- Momentum still **trailed the index in 2018, 2022 and 2025**, and fell more than
  a third from its high at its worst (33% in this test; 39% as a single top-10
  portfolio since April 2020, against 19% for the index).
- Only stocks listed today are tested. Companies that collapsed or were delisted
  are missing, which flatters every ranking. The average liquid stock is the
  fairer comparison.
- Its lead over the index is about as large as luck alone would produce one time
  in twenty, and several rankings were tried. The live track record is the real
  test.


The `Screen` column shows **SELL** or nothing: the stock's 10-day probability is
under 45%. It is a reason to avoid or review a stock, not to short it.

### Risk and Trade Planning

- Auto-detected support and resistance from recent swing highs/lows.
- ATR-based stop loss and target.
- Reward-to-risk ratio.
- Position sizing calculator based on capital and risk per trade.
- Risk score from volatility, ATR, and one-year drawdown.

### Validation and Explainability

- Out-of-sample accuracy compared with a baseline.
- Backtest vs buy-and-hold, with realistic execution (see below).
- **Plan backtest**: trades exactly what the Plan tab recommends — each time the
  probability is above the entry level, that day's ATR/structure stop and target,
  filled at the next
  open, exited at stop, target, or after 20 trading days.
- **Live track record** (Screener → *Track record*, and in the Android app): what
  happened after each published top 8 since October 2026. Buy at the next open, sell at
  the close of the 10th trading day, after costs, against the same money in the Nifty 500.
  Updated by the nightly job; says "too early to call" until the gap is unlikely to be luck.
- **Screener portfolio backtest** (offline, `scripts/portfolio_backtest.py`):
  runs the screener as a weekly top-N portfolio on years the model never saw,
  against the Nifty 500 and a Nifty 50 total-return ETF. Shown in the
  Scanner tab.
- Cash earns a risk-free rate (6%/yr, `execution.RISK_FREE_RATE`) and Sharpe
  is measured on returns in excess of it.
- Sharpe ratio, max drawdown, exposure, win rate, and trade count.
- Walk-forward validation across multiple market periods.
- Probability calibration metrics: Brier score and expected calibration error.
- Optional isotonic calibration.
- Feature attribution showing what pushed the prediction up or down.
- Random-signal benchmark: ranks the strategy's Sharpe against hundreds of
  random strategies of the same trade frequency, to show whether the edge is
  real or just luck.

### Execution Realism

Every backtest, walk-forward fold, threshold search and journal entry uses the
same execution rules (`execution.py`):

- **Next-open fills.** A signal is computed from the close, so the order fills
  at the *next session's open*. The overnight gap belongs to the position you
  already held; a new signal never gets credit for the gap it predicted.
- **NSE delivery costs.** STT 0.1% on buy and sell, 0.015% stamp duty on the
  buy, exchange and SEBI fees plus 18% GST, and a ₹15.93 DP charge per sell
  (on a ₹1 lakh trade) — about 0.24% per round trip before slippage.
  Non-NSE tickers pay a flat 0.05% per side.
- **Liquidity-based slippage.** Half-spread scales with the stock's 20-day
  median traded value, plus square-root market impact
  (`σ · sqrt(trade size / ADV)`). A large-cap pays a few basis points; a thin
  small-cap can pay 1–3% per round trip.
- **Circuit locks.** Sessions that trade at a single price after a ≥2% move are
  treated as circuit-locked: no buying at the upper circuit, no selling at the
  lower circuit. Blocked orders retry the next session.

### Journal

- Log the app's model reading and trade plan (**per authenticated user**).
- Storage backends:
  - **local** (default): `journals/<user>.csv` — fine locally; ephemeral on Cloud
  - **supabase**: cloud Postgres via secrets — survives redeploys
    (`scripts/supabase_journal.sql` + `[journal]` secrets; see DEPLOYMENT.md)
- Later resolve plans logged above the entry level against real price action, filled like a real
  order: entry at the next open, a gap through the stop or target exits at the
  open (not the level), no exit while locked at the lower circuit, and no fill
  if the next session is locked at the upper circuit or opens past a level.
- Tracks target hit, stop hit, expired plans, win rate, and average return —
  all net of costs.
- Always download CSV from the Journal tab as a backup.

### Reports and alerts

- **One-click report** (Prediction tab): download CSV or PDF of the model reading, risk,
  trade plan, and hold-out metrics for the selected stock (`report.py`).
- **Alerts** (Screener tab): optional Telegram and/or email when new picks reach
  the shortlist. Configure `[alerts]` in Streamlit secrets (see
  DEPLOYMENT.md). De-dupes per rankings snapshot so the same names are not
  re-alerted.

---

## What the App Predicts

The model predicts whether the stock will make a meaningful up move over a
future horizon.

For the 1-day signal, the target is:

```text
Target_1 = 1 if next-day forward return > noise threshold
Target_1 = 0 otherwise
```

The noise threshold is defined in `data.py` and scales by horizon:

```text
threshold = NOISE_THRESHOLD * sqrt(horizon)
```

This means the probability shown by the app is not simply "will the price close
green by any tiny amount?" It is closer to:

```text
What is the probability of a meaningful up move?
```

---

## What happened to BUY, HOLD and SELL

The app used to show these calls. They were tested in December 2026 on about
2,080 NSE stocks, 2018 to 2026, with models refitted on earlier data only, fills
at the next open and estimated costs. The pass marks were set before testing, and
each had to hold in both 2018–2022 and 2023–2026.

**Screener (10-day model): lead over the average actively traded stock on the
same days, per 10 trading days after costs**

| Stocks marked | 2018–2022 | 2023–2026 | Verdict |
|---|---|---|---|
| BUY | −0.45% | −2.68% | Failed: did worse than the average stock. Removed. |
| SELL | −1.44% | −0.89% | Passed: trailed by more than a round trip costs (0.73% and 0.65%). Kept. |
| HOLD | +0.08% | +0.04% | Says nothing useful. Removed. |

SELL also meant something beyond the risk score: at the same score, stocks marked
SELL did about 0.85% worse per 10 days.

**Stock page (1-day model, levels tuned per stock)**

Following the levels beat simply holding, for the risk taken, on 37% of stocks in
2018–2022 and 48% in 2023–2026, short of the half it needed. All stocks together
earned less a year than holding (16.7% against 21.7%, then 15.9% against 16.9%)
with smaller falls. The next day's return after a reading differed from the
average by about 0.01%, far below costs. So the page reports the levels without
calling them BUY or SELL.

Limits: only companies listed today are tested, which flatters every result. The
screener's BUY stocks did beat the average in the calls actually published from
July to December 2026, but over that short a span it proves little against nearly
nine years that say otherwise.

---

## How the Model Works

### 1. Fetch Market Data

Daily OHLCV data is downloaded from Yahoo Finance through `yfinance`,
starting **2010-01-01** so models and walk-forward folds see several market
regimes (override with the `DATA_START` environment variable).

While the exchange is open (NSE 09:15–16:00 IST, US 09:30–16:30 ET), Yahoo
returns today's still-forming candle as a daily bar. The app drops it, so
features and signals always use the last *completed* close; the header says
when the market is open.

For Indian stocks, the app also attempts to fetch NIFTY 50 data through:

```text
^NSEI
```

If NIFTY data is unavailable, market-context features fall back to neutral
values so the app can continue running.

### 2. Engineer Features

The model uses 15 scale-free features:

Trend:

- `Close_MA20`
- `MA20_MA50`
- `MACD_hist`

Momentum:

- `Return`
- `Mom5`
- `Mom10`
- `Mom20`
- `RSI`

Volatility:

- `Vol20`
- `ATR_pct`

Volume:

- `Vol_ratio`

Market context:

- `Nifty_Ret`
- `Nifty_Mom20`
- `Rel_Str5`
- `Rel_Str20`

### 3. Create Targets

The app creates targets for multiple horizons:

```text
1, 3, 5, 10, and 20 trading days
```

The final rows that do not have future data are kept for live prediction but
excluded from training.

### 4. Split Chronologically

The main model uses a chronological split:

```text
64% train
16% validation
20% test
```

The scaler is fit only on the training slice to avoid look-ahead leakage.

### 5. Train Model

The selected model estimates the probability that the target is 1.

For the ensemble:

- Neural Network predicts probability.
- Random Forest predicts probability.
- XGBoost predicts probability, if installed.
- Final probability is the average of member probabilities.

### 6. Tune Thresholds

The app does not blindly use 50% as the trading cutoff.

Instead, it tunes two thresholds on the validation slice:

- Entry threshold: above this probability, the backtest rule buys.
- Exit threshold: below this probability, the backtest rule sells.

The objective is after-cost Sharpe ratio, simulated with next-open fills,
NSE costs, liquidity-based slippage and circuit locks.

### 7. Evaluate on Test Data

The untouched test slice is used for:

- Accuracy.
- Baseline accuracy.
- Precision.
- Recall.
- Backtest.
- Calibration curve.
- Brier score.
- Expected calibration error.

### 8. Refit for Live Signal

After evaluation, the app refits a live model on all rows with known targets so
the displayed prediction uses the latest available history.

### Global Model (optional, pre-trained)

Instead of training one model per stock from about 1,200 rows, you can train a
single global model on the pooled history of many stocks by running
`python train_global.py` (liquid default) or
`python train_global.py --stocks stocks_universe.csv` (full dump).

Training uses a **time-ordered** pool split: earlier calendar days train,
later days evaluate, with an embargo matching the label horizon so overlapping
multi-day targets cannot leak across the cut. The deployed artifact is then
refit on all labeled history.

When present under `global_models/`, the app prefers the global model
automatically and falls back to per-stock training when it is missing or a
stock has too little history. Thresholds stay stock-specific. Accuracy on a
name that was in the training universe is **indicative, not fully
out-of-sample** — the UI states this explicitly; prefer the Walk-Forward tab
for a stricter check. Retrain monthly on real price history only — never on
the model's own predictions.

---

## Project Structure

```text
.
├── app.py              # Thin Streamlit entrypoint
├── ui/                 # Presentation layer (sidebar, tabs, caches, tooltips)
│   ├── services.py     # Cached data/model loaders + scanner
│   ├── sidebar.py      # Settings / stock picker
│   ├── tabs.py         # Prediction, Scanner, Plan, Backtest, …
│   └── …
├── auth.py             # Login gate and PBKDF2 password hashing
├── data.py             # Data download, feature engineering, targets
├── model.py            # Models, training, signals, backtests, trade planning
├── execution.py        # Next-open fills, NSE costs, slippage, circuit locks
├── journal.py          # Journal API + local/Supabase backends
├── report.py           # One-click CSV / PDF analysis packs
├── alerts.py           # Telegram / email alerts for top BUY screens
├── train_global.py     # Offline trainer for the pooled global model
├── scripts/check_models.py  # Validate global_models/ (or GLOBAL_MODEL_DIR)
├── scripts/precompute_rankings.py  # Offline full-universe screener job
├── scripts/update_track_record.py  # Nightly: log today's picks, rescore past ones
├── scripts/portfolio_backtest.py   # Offline out-of-sample portfolio test of the screener
├── portfolio.py        # Screener-as-portfolio simulation (time-split fit, top-N, costs)
├── track_record.py     # Scores past published picks against the Nifty 500
├── screener.py         # Pure batch-scan + rankings I/O (no Streamlit)
├── rankings/           # rankings_latest.csv from precompute (optional commit)
├── stocks.csv          # Optional liquid list (upload / offline convenience)
├── stocks_universe.csv # Default full NSE-style watchlist (~2k+ names)
├── requirements.txt    # Python dependencies (pinned)
├── requirements-dev.txt# Dev extras (pytest)
├── DEPLOYMENT.md       # Streamlit Community Cloud deployment guide
├── LICENSE             # Unlicense / public domain dedication
├── .gitignore          # Secrets, journals/, alerts/, caches, venv
├── .gitattributes      # Git LFS pointers for *.joblib (optional)
├── .streamlit/config.toml      # Theme (safe to commit; no secrets)
├── .github/workflows/ci.yml    # pytest on Python 3.11 and 3.12, Android unit tests
├── tests/              # Unit + static integrity tests
├── android/            # Native Android screener app (Kotlin); see android/README.md
├── journals/           # Per-user CSVs at runtime (gitignored)
├── alerts/             # Alert de-dupe state at runtime (gitignored)
└── global_models/      # Created by train_global.py, then committed / LFS
                        #   global_h1..h20.joblib + global_meta.json
                        #   override path with env GLOBAL_MODEL_DIR
```

---

## Tech Stack

- Python
- Streamlit
- pandas
- NumPy
- yfinance
- Plotly
- PyTorch
- scikit-learn
- XGBoost
- reportlab (PDF reports)

---

## Local Setup

### 1. Clone the Repository

```bash
git clone https://github.com/<your-username>/<your-repo>.git
cd <your-repo>
```

### 2. Create a Virtual Environment

Windows PowerShell:

```powershell
python -m venv .venv
.\.venv\Scripts\Activate.ps1
```

macOS/Linux:

```bash
python -m venv .venv
source .venv/bin/activate
```

### 3. Install Dependencies

```bash
pip install -r requirements.txt
```

Notes:

- `requirements.txt` uses a current CPU-only PyTorch wheel (`2.13.0+cpu`)
  for Streamlit Community Cloud and local installs.
- Prefer **Python 3.11 or 3.12** for the smoothest install. Python 3.14 works
  with recent torch builds; if `+cpu` still fails on your OS, install:

```text
pip install "torch>=2.9,<3"
```

  (omit the `+cpu` pin; pip will fetch a default wheel for your platform.)

---

## Authentication Setup

The app fails closed. If no user is configured, it will not load the stock
analysis UI.

Generate a password hash:

```bash
python auth.py yourpassword
```

Create this file:

```text
.streamlit/secrets.toml
```

Paste the generated block:

```toml
[auth.users]
admin = "salt$hash"
```

You can add multiple users:

```toml
[auth.users]
admin = "salt$hash"
user2 = "salt$hash"
```

Never commit `.streamlit/secrets.toml`.

---

## Running the App

```bash
streamlit run app.py
```

Then open the local Streamlit URL shown in the terminal.

Typical workflow:

1. Log in.
2. Select a stock from the sidebar.
3. Choose a model type.
4. Review the full Signal at the top.
5. Check the Probability tab, Trade Plan, Backtest, Walk-Forward, and Charts.
6. Use Scanner only as a watchlist ranking tool.
7. Log signals in the Journal if you want forward-test tracking.

---

## Android App

`android/` holds a native screener app that reads the nightly `rankings/` files from
GitHub. It needs no server or login. See [android/README.md](android/README.md) to
build and install it.

---

## Deployment

The repository includes `DEPLOYMENT.md` for Streamlit Community Cloud.

Summary:

1. Push the repository to GitHub.
2. Create a Streamlit Community Cloud app.
3. Set the main file path to:

```text
app.py
```

4. Set Python version to 3.12 if available.
5. Paste your `[auth.users]` block into Streamlit Secrets.
6. Deploy.

Important cloud notes:

- The first build can take several minutes because of PyTorch.
- `journal.csv` is local storage and may be lost on cloud restarts.
- Yahoo Finance can rate-limit shared cloud IPs.
- Cached data and models are refreshed periodically.

---

## Testing

Run the test suite with:

```bash
pip install -r requirements-dev.txt
pytest
```

Or run a focused test file:

```bash
pytest tests/test_model.py
```

CI (`.github/workflows/ci.yml`) runs the same suite on Python **3.11** and
**3.12**, plus the Android app's unit tests, for every push to `main` and every
pull request.

The tests cover:

- Model utility math and trade-plan stop floors.
- Signal threshold behavior.
- Time-ordered global training split.
- Feature engineering behavior.
- Journal resolution.
- Auth hashing and validation.
- Static app integrity checks (including watchlist size and `SCAN_MAX`).

---

## Liquidity and Surveillance Filters

The screener shortlist skips names you couldn't realistically trade:

- **Traded value** — median daily value traded over 20 sessions; default
  minimum ₹1 Cr/day (adjustable).
- **Price band** — inferred from the stock's most recent circuit lock. A 2% or
  5% band usually means ASM/GSM surveillance or trade-to-trade settlement.
- **`surveillance.csv`** (optional) — drop a file next to `app.py` with a
  `Symbol` column (and optional `Reason`) to exclude scrips on NSE's current
  ASM / GSM / trade-to-trade lists. Bare NSE codes are accepted
  (`XYZ` → `XYZ.NS`). NSE publishes these lists on its *Surveillance* pages;
  refresh the file when they change.

Position sizing in the Plan tab is also capped at 2% of a typical day's traded
value, so the suggested order can be filled without moving the price.

Precomputed rankings generated before these columns existed skip the filters, and
those from before momentum are ranked by the older Buy Score rule,
until `scripts/precompute_rankings.py` is rerun.

## Custom Stock Universe

The **default app watchlist** is the full NSE-style dump:

```text
stocks_universe.csv
```

Optional shorter liquid list (for uploads / offline convenience):

```text
stocks.csv
```

The stock picker loads the **full** universe. The Screener supports:

1. **Precomputed rankings** — load instantly in the app:
   - **Autopilot (recommended):** GitHub Action `Nightly rankings` runs
     Mon–Fri after the NSE close and commits `rankings/` to `main`. If it fails, it
     opens a GitHub issue.
   - **Manual:** Actions tab → *Nightly rankings* → *Run workflow*, or locally:
     ```bash
     python scripts/precompute_rankings.py
     ```
   Writes `rankings/rankings_latest.csv` (+ meta) for Streamlit Cloud.
2. **Live batches** — walk the list in chunks of **80** (Scan next batch).

Upload a CSV to replace the watchlist for a session.

Expected columns:

```csv
Name,Symbol
Reliance Industries,RELIANCE.NS
Infosys,INFY.NS
```

You can also upload a CSV from the sidebar at runtime. Uploaded lists replace
the default list for that session (scanner still respects the 80-name cap).

---

## Known Limitations

- Daily single-stock direction is difficult to predict. Accuracy near 50% can
  be normal in honest out-of-sample testing.
- The app is a decision-support tool, not an automated trading system.
- A SELL flag is a tendency across many stocks, not a forecast for one.
- Execution is simulated from daily bars: spreads and impact are estimated from
  traded value, not observed order books, and circuit locks are inferred from
  single-price sessions. Costs assume a ₹1 lakh trade at a zero-brokerage
  delivery broker.
- Backtests ignore taxes (STCG/LTCG).
- **Survivorship bias:** the watchlist, the global model's training pool and
  the portfolio backtest all use stocks listed *today*. Companies that were
  delisted or collapsed are missing, which flatters pooled accuracy and
  backtests. A point-in-time universe (e.g. built from NSE bhavcopy
  archives) would remove this; the UI discloses it next to global-model
  metrics. The portfolio backtest also has no sector caps.
- Long-horizon labels overlap, so long-horizon accuracy can look optimistic.
- yfinance data can be delayed, revised, missing, or temporarily rate-limited.
- Streamlit Community Cloud storage is ephemeral, so journal data should be
  downloaded regularly.
- Model performance can change across regimes.

---

## Security Notes

- Passwords are stored as PBKDF2-HMAC-SHA256 hashes.
- Password checks use constant-time comparison.
- The app slows repeated failed login attempts.
- The app refuses to load if no users are configured.
- Do not commit secrets, journal files, or private credentials.

A root `.gitignore` already excludes secrets, `journal.csv`, `journals/`,
caches, and virtualenvs. Do not force-add those paths.

### Model store (Git LFS / external path)

Large `global_models/*.joblib` files are listed in `.gitattributes` for
optional [Git LFS](https://git-lfs.com/). On a new clone:

```bash
git lfs install
git lfs pull
python scripts/check_models.py
```

To load models from a mounted volume or object-store sync directory:

```bash
# Windows PowerShell
$env:GLOBAL_MODEL_DIR = "D:\models\stock-predictor"
streamlit run app.py
```

```bash
# Linux / macOS
export GLOBAL_MODEL_DIR=/data/models
streamlit run app.py
```

---

## License

This project is released under the Unlicense. See `LICENSE` for details.

Market data is fetched through Yahoo Finance via `yfinance`; use is subject to
Yahoo Finance terms and data availability.

---

## Disclaimer

This software is provided "as is" without warranty. Use it at your own risk.
Always do your own research before making any financial decision.
