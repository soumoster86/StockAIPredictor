# StockAI Screener for Android

A native Kotlin app that shows the nightly screener rankings on your phone. It has no
server of its own and no login: it downloads `rankings_latest.csv`, `rankings_meta.json` and
`track_record.json` from `rankings/` on the `main` branch on GitHub.

- **Top picks:** the web screener's shortlist, with the same filters and defaults. Stocks with the
  screener's SELL flag are marked in every list, on their page and in new-pick notifications.
- **Track record:** how past top picks did against the Nifty 500, after costs. It scores the
  default top 8, whatever filters you set.
- **All stocks:** search and sort every scored stock.
- **Watchlist:** starred stocks, saved on the phone.
- **Prices:** the latest price and day's change of the stocks on screen, from Yahoo Finance, updated
  every minute while the NSE is open. The time of the price is shown, because it can be delayed.
- **Price chart:** one day, one month, six months, one year or five years. Drag to read a price.
- **Stock details:** momentum, probability, Buy Score, risk, support, resistance, liquidity, and why a
  stock is or isn't shortlisted.
- **Trade plan:** where to buy, stop and take profit, on each stock's page, and how many shares keep
  the loss within the risk you choose. Your capital and risk are saved on the phone.
- **App lock:** optional. Asks for your fingerprint or phone PIN when you open the app or come back
  to it, and hides it from screenshots and the recent apps view.
- **Settings:** profile, light or dark theme, app lock, notifications, trading capital, backup and
  restore, storage and privacy. The cards follow ExpensePocket's settings page.
- **Notifications:** optional, off until you turn them on in Settings. One for new top picks, one for
  starred stocks that join or leave the shortlist or move 5% or more in a day.
- **Offline:** the last downloaded rankings stay available. A banner says when they are out
  of date or GitHub can't be reached.

Figures are drawn as well as written: a ring for momentum, blocks for risk, bars for the model's
chance and past accuracy, ticks for your filters and lines for price levels and the trade plan.

Not included yet: full model analysis and the journal.

## Build and install

Open this `android/` folder in Android Studio and press Run, or build from PowerShell with
JDK 17 or newer (set `JAVA_HOME`):

```powershell
.\gradlew.bat assembleRelease
```

The app is written to `app/build/outputs/apk/release/app-release.apk`. With USB debugging on:

```powershell
adb install -r app\build\outputs\apk\release\app-release.apk
```

Or copy the APK to the phone and open it. Requires Android 8.0 or newer.

The release build is signed with this computer's debug key, which is fine for your own phone.
An APK built on another computer won't install over it without uninstalling first. For Google
Play, create your own signing key and change `signingConfig` in `app/build.gradle.kts`.

## Things to know

- **App lock keeps people out of the app, it doesn't encrypt anything.** Its state is in
  `data/AppLock.kt` and the prompt in `ui/LockScreen.kt`. The setting is left out of backups and
  Google's backup, so a new phone never starts locked. Notifications still name stocks.
- **The GitHub repo must stay public.** If it becomes private, host the files elsewhere and
  change `RANKINGS_URL` in `app/build.gradle.kts`. Never put a GitHub token in the app.
- **Two pieces of logic exist twice:** `rank_buy_candidates` in `model.py` and `data/Screener.kt`,
  and `position_size` in `model.py` and `data/TradePlan.kt`. After changing a Python version, run
  `python android/tools/make_fixtures.py` from the repo root, then the tests; they fail if the
  two disagree. GitHub runs both sides on every pull request: `tests/test_android_parity.py`
  checks Python against the saved results, and `ScreenerParityTest` and `TradePlanTest` check the
  app. Rankings files without a Momentum column still use the older Buy Score rule.
- **Scores, lists and trade plans use the last close, not the latest price.** Only the price, day's
  change and chart are live. The plan says so when the price has already passed its stop or target.
- **Prices use Yahoo's unofficial chart data,** the same source as the Python side. It needs no key,
  but it is meant for personal use and can change or refuse requests at any time. The app then
  shows the last close, and the chart offers to try again.
- **The stop and target come from the nightly job** (`Stop` and `Target` in `rankings_latest.csv`).
  Files made before it recorded them show a note instead of a plan.
- **Notifications come from the phone, not a server.** About every three hours Android lets the
  app check for new rankings and compare them with its saved copy. Some phones stop background
  work to save battery; if notifications don't arrive, set the app's battery use to
  *Unrestricted* in Android settings. Rankings you have already opened in the app don't notify.
- `surveillance.csv` exclusions are not applied in the app.

## Test

```powershell
.\gradlew.bat testDebugUnitTest
```
