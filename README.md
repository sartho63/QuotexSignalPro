# Quotex Signal Pro

Android research scanner for 1-minute Quotex OTC candles supplied by OTCFeed.

## OTCFeed Free Plan behaviour

- The app enforces a local limit of five distinct candle-chart requests per UTC day.
- Each symbol is requested at most once per UTC day on this device.
- The scanner ranks currently live Quotex symbols by the payout information returned by OTCFeed and scans only the remaining daily allowance.
- A provider response indicating that its daily chart limit has been reached immediately locks further candle requests until the next local quota-day rollover.
- The symbol catalogue/connection check does not request candle charts. The optional **Test Candle Data** action consumes one of the five daily chart requests.
- The local quota is a safety guard, not an authoritative provider counter. If the provider counts usage from another device, website, or API client, the app will detect the provider's limit response and stop.
- The local counter rolls over at 00:00 UTC. OTCFeed controls its own reset time; if its reset window differs, its response remains authoritative.

## Analysis limitations

The SMC engine evaluates completed candles for market structure, BOS/CHoCH, liquidity sweeps, FVG/order-block retests, EMA 9/21, RSI 14, and a derived 5-minute bias. It uses strict confirmation gates and may correctly return **NO TRADE**.

Confluence scores are points, not win probabilities. Outputs are research candidates only. This project does not have a validated historical backtest, out-of-sample performance report, or forward-tested expiry calibration. Do not treat its output as a live trading instruction or a guaranteed result.

## Security

The OTCFeed API key is stored encrypted on the Android device using Android Keystore. Never share the key in screenshots, messages, or source code.

## Build

Requires JDK 17 and a compatible Android Gradle Plugin/Gradle installation.

```bash
gradle assembleDebug
```

APK output:
`app/build/outputs/apk/debug/app-debug.apk`

## GitHub Actions

Pushes to `main` and `feature/**` trigger the Android debug APK workflow. Download the `QuotexSignalPro-debug` artifact from a successful workflow run.
