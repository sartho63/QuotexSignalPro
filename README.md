# Quotex Signal Pro — Advanced Edition

This is a fresh Android Studio/Gradle Kotlin project with a redesigned dark dashboard, strict-mode scanner shell, sound/vibration preference controls, and a GitHub Actions APK build workflow.

## Important data limitation

The project intentionally does **not** generate BUY/SELL signals yet. No verified free Quotex OTC candle-data provider has been configured or validated. OTC prices are platform-specific; ordinary forex feeds are not a valid substitute for Quotex OTC candles.

The dashboard displays `NO TRADE` / `WAITING FOR VERIFIED DATA` until a legitimate feed adapter is integrated. Do not treat the UI, any indicator score, or a future confidence score as a guaranteed win probability. A 90%+ win rate must be established by out-of-sample testing on the exact OTC feed and expiry conditions, including payout and ties.

## Build

Requires JDK 17 and Gradle 8.9 (or Android Studio with compatible Gradle setup).

```bash
gradle assembleDebug
```

APK output:
`app/build/outputs/apk/debug/app-debug.apk`

## GitHub Actions

The included workflow builds a debug APK on push to `main` or manual workflow dispatch. Download the `QuotexSignalPro-Advanced` artifact from a successful Actions run.

## Next integration work

1. Select a provider that explicitly supplies the same Quotex OTC instruments and 1-minute OHLC candles.
2. Verify its terms, availability, rate limits, timestamps, and symbol mapping.
3. Implement a feed adapter and stale-data checks.
4. Implement indicators and a signal policy.
5. Backtest and then forward-test; show measured win rate with sample size and confidence interval.
6. Enable alerts only when the verified feed and signal engine are active.
