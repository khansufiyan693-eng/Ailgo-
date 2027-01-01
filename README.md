# Aurangabad AI Trader — Android Paper Trading App

Android WebView application for paper trading only (formerly KHAN AI TRADER). The app does not submit real orders to a broker.

## Build
GitHub Actions workflow: `.github/workflows/android.yml`.
Open Actions → **Build Aurangabad AI Trader APK** → latest successful run → Artifacts → `KHAN-AI-TRADER-APK`.

## Market-data integration
- FYERS Data Socket is the intended primary live quote source.
- FYERS Quotes REST API is a fallback snapshot source when the stream is unavailable or stale.
- NSE and BSE cash symbol masters are loaded from FYERS public symbol-master files.
- The active MCX CRUDEOILM futures contract is resolved from the MCX symbol master.
- Paper-trade entry/exit checks require a recent FYERS WebSocket quote; REST snapshots are display/fallback data and are not accepted as fresh execution quotes.

## Account data
- Phone authentication uses Firebase Authentication.
- Paper account snapshots are stored under each authenticated Firebase UID in Firestore.
- Firestore rules are in `firestore.rules`; deploy them to the `khan-ai-trader` Firebase project when rules change.
- Do not commit private FYERS access tokens or service-account credentials.

## Verification limits
A successful GitHub Actions build verifies Java/Gradle compilation and embedded JavaScript syntax. It does not prove that OTP, touch/scroll, FYERS authorization, socket ticks, every instrument, or cloud persistence work on a physical phone. Live quote verification must be done during an open market session with the user's own current FYERS token.

The three algo strategies are not certified as live signal engines in this build. Algo entries remain blocked when a verified signal engine or fresh contract quote is unavailable. Never treat simulated preview text as a trading signal.
