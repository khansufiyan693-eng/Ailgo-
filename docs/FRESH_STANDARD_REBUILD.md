# KHAN AI TRADER — Fresh Standard Rebuild

## Objective
Rebuild the existing Android paper-trading app into a stable, production-structured Android application while preserving the current repository, Firebase project, FYERS integration, and paper-only safety boundary. This branch is isolated from the working branch; no existing branch or release is overwritten.

## Product invariants
- Paper trading only. Never submit real broker orders.
- Indian markets only: NSE, BSE, NIFTY, BANKNIFTY, SENSEX, and supported MCX contracts. No Forex screens or instruments.
- Home has one search area and a continuous market overview; no duplicated top market-tab navigation.
- Six primary destinations stay pinned at the bottom: Home, Watchlist, Algo, Orders, Portfolio, Account.
- Home does not display account balance. Balance, funds, and account details belong in Account/Portfolio.
- Consistent light theme across every screen; no isolated dark Home sections or conflicting theme overrides.
- FYERS quotes must retain exchange timestamps. Stale or REST-fallback quotes must never authorize a new paper order.
- Firebase user data must remain isolated by authenticated UID.
- Preserve the three separate algo concepts and their independent allocations; do not replace them with fake or paused demo signals.

## Rebuild approach
1. Inventory current screens, navigation, JS entry points, native bridges, Firebase data paths, market-data paths, and existing CI tests.
2. Establish a single navigation model, a single design-token/theme source, and explicit screen boundaries. Remove conflicting duplicate navigation and CSS override layers rather than adding more overrides.
3. Repair startup and event binding so no screen depends on fragile DOM timing or null element handlers.
4. Make each destination independently renderable and testable, with explicit loading, empty, error, and success states.
5. Harden market data and paper execution: symbol validation, exchange timestamp, receive timestamp, freshness thresholds, stream health, reconnect/backoff, and fail-closed execution.
6. Verify Firebase auth and per-UID read/write isolation; never embed secrets or access tokens in source.
7. Add automated regression tests for navigation, scrolling/touch, themes, startup, account/portfolio, quote freshness, option-chain handling, and algo allocation.
8. Build APK in GitHub Actions and inspect test results/artifacts. Physical-phone behavior remains unverified until installed and tested on the user's device.

## Acceptance gates
- App starts without blank screen or JavaScript exceptions.
- All six bottom destinations remain visible while content scrolls and open the correct screen.
- Search and Indian market content work without Forex content.
- Light theme is visually consistent on every screen.
- Account and Portfolio open and show only the correct user's data.
- FYERS connection, quote timestamps, charts, option chain, and search report honest source/freshness states.
- A paper order is blocked unless a verified fresh quote and valid strategy signal exist.
- All three algos preserve separate budgets and their specified modes; no fabricated signals or prices.
- CI build and automated tests pass; no claim of physical-device verification without a phone test.

## Current baseline observations
- The Android shell is a WebView loading `app/src/main/assets/index.html`.
- Native bridges include FYERS, Firebase authentication, and app updater interfaces.
- Existing frontend is a very large bundled HTML/CSS/JS asset with multiple navigation/theme layers; it requires structural audit before targeted replacement.
- Current build configuration uses Android Gradle Plugin project configuration, Firebase Auth/Firestore, FYERS SDK JAR, and OkHttp.
- Existing README explicitly states that CI build success does not prove physical-phone behavior and that algo signal engines are not certified. These statements must remain true until evidence changes them.
