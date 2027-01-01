# Aurangabad AI Trader — Web Project Handoff & Continuity Notes

Last updated: 2027-01-02

## Purpose
This file preserves the product requirements, architecture decisions, current known state, and migration plan for the Aurangabad AI Trader web app being built in Floot. It is a handoff document, NOT a copy of the Floot source code. Do not treat it as a deployable backup.

## Canonical locations
- GitHub repository: https://github.com/khansufiyan693-eng/Ailgo-
- This handoff branch: `floot-web-handoff-2027`
- Android baseline branch used to create this handoff branch: `fresh-standard-rebuild-2027`
- Floot project ID: `6f3d3183-d7dd-451a-95f6-f448c6a7c418`
- Floot project name: Aurangabad AI Trader
- Floot preview: generated through Floot's project preview; preview tokens expire and should be regenerated from Floot rather than stored here.
- Replit was discovered as an alternate build platform and a connection suggestion was offered in ChatGPT. It is NOT confirmed connected yet.

## Rebrand and visual conversion request
- New product name: **Aurangabad AI Trader** (formerly KHAN AI TRADER). Use this exact name in the app title, launcher label, Home header, web metadata, documentation, and future builds.
- User requests that the existing app be converted to match the already-created Floot design as closely as possible, including the Home page and the rest of the app UI, while preserving all existing working functionality and the six-tab navigation.
- Do not claim a pixel-perfect conversion until the Floot source/design has been inspected and the converted app has been visually compared. The Floot source has not yet been exported into this repository.

## Critical backup status
- The Floot project's source files have NOT yet been exported into this repository.
- On 2027-01-02, Floot returned a fresh daily build-action-limit refusal for project file listing/reads. Therefore the source could not be fetched or committed in this session.
- The repository branch and this handoff document are a continuity backup only. They do not replace the Floot project and do not contain the Floot web app source.
- Once Floot access allows reads, export the complete source tree, package manifest/lockfile, app config, schema/migrations, server endpoints/functions, and public assets into this branch. Exclude secrets, access tokens, private keys, .env files, OAuth client secrets, and production credentials.
- After source export, verify the backup by comparing file counts and checksums and run the app from the repository before switching platforms.

## Product intent and safety
- Paper trading only. Never place real brokerage orders.
- Do not invent market prices, candles, holdings, profit/loss, signals, orders, or generated quote data.
- Use verified fresh FYERS market data for paper trade entry checks. Block a paper BUY when quote data is missing, stale, or unverified.
- Keep live FYERS token/account maintenance inside Account, with a clear token update/paste/refresh path.
- India markets only: NSE, BSE, NIFTY, BANKNIFTY, SENSEX and supported MCX instruments. Do not add Forex.
- Separate user accounts and data by authenticated user ID. Each tester must have independent balance, orders, trades, portfolio and settings.
- Never expose credentials in source control. Keep secrets in the platform's secret manager/environment settings.

## Main navigation and visual behavior
Bottom navigation:
1. Home
2. Watchlist
3. Algo
4. Orders
5. Portfolio
6. Account

Home uses a light, Angel One-inspired layout; other tabs retain the project's dark visual style.
The market ticker is intended to appear only on Home, Watchlist, Orders and Chart. It must not appear on Algo, Portfolio or Account. Each ticker item opens its chart and can be removed with its close control.
Home should not contain market-data maintenance or FYERS token management; keep those in Account.
Home stock selection must not open a Buy/Sell panel. No fabricated quote values.
Current known Home list is limited/hardcoded and is NOT a full NSE/BSE/MCX scrip master.

## Current known Floot UI implementation state (from prior verified work)
- Mobile-first full-height app shell and six bottom tabs exist.
- Home has a light Angel One-inspired treatment, search, market sections and instrument lists.
- Other tabs are primarily dark themed.
- Shared ticker was added to Home, Watchlist and Orders, plus chart view; excluded from Portfolio, Algo and Account.
- Watchlist rows and ticker instruments route to chart.
- Home stock rows do not open a Buy/Sell panel.
- FYERS is not currently confirmed connected in the Floot web app.
- BUY/SELL actions are disabled until fresh verified FYERS quote data exists.
- Portfolio currently has only a basic empty-state shell. It has NOT yet been expanded to match Angel One's full Portfolio feature set.
- A TypeScript check passed after the ticker changes. Browser interaction verification was inconclusive because the hosted browser was not authenticated to the user's live editor session.
- No APK has been built from Floot. A web preview is not an APK and does not prove native build readiness.
- Do not claim the app is complete, published, or fully tested until the corresponding actions succeed.

## Portfolio target scope (implement ONLY in Portfolio tab)
Reference: Angel One official Portfolio user guide reviewed 2027-01-02. Intended top-level tabs:
- All
- Equity
- Mutual Fund
- SGB (Sovereign Gold Bonds; bonds grouped here in the official portfolio experience)

All tab:
- Total market value
- Overall gain/loss amount and percentage
- Invested value
- Today's gain/loss amount and percentage
- Asset category cards with invested/current values and gain/loss
- Quick links: Trades & Charges, Profit & Loss, Active Mutual Fund SIPs, Active Stock SIPs

Equity:
- Delivery holdings only; intraday trades belong in Orders/Positions, not delivery holdings.
- Portfolio summary: market value, overall gain/loss amount and %, invested value, today's gain/loss amount and %.
- Per-stock quantity, average buy price, overall gain/loss amount and %, LTP, today's percentage change.
- Search and sorting by alphabet, LTP change, overall gain/loss (amount or %), average buy price.
- Filters: price movement (gainers/losers), unrealised gain/loss, product type, market cap, sector, ETF/equity.
- Holding detail: invested value, current value, today's gain/loss amount and %.
- Portfolio analyser: market-cap allocation, sector allocation, top-holdings concentration, current value and unrealised gain/loss.
- Holdings breakup: quantity, average traded price, total amount paid/received, trade date.
- Dividend earned: payment dates, per-date dividend and financial-year total; FY selector.
- Hide/show sensitive numeric values and quantities; keep percentages visible where practical.

Mutual Fund:
- Overall gain/loss, invested value, current market value, today's gain/loss.
- Scheme-level returns, absolute return and XIRR.

SGB:
- Sovereign Gold Bond investments and bond holdings, with invested value and overall gain/loss where verified data exists.

Paper-only adaptation:
- Never implement real CDSL TPIN/OTP sell authorisation or a real brokerage sell flow.
- If no paper trades exist, show honest empty states and blank/neutral metrics; never seed sample holdings or fake P&L.
- Derive all metrics only from persisted paper trades and verified prices. If current market prices are unavailable, show unavailable rather than a fabricated value.
- Do not change Home, Watchlist, Orders, Algo or Account while implementing Portfolio.

## Algo requirements
- Algo 1: NIFTY, SENSEX and CRUDE OIL strategies covering index/options/commodity.
- Algo 2: Intraday + Delivery, Auto Select and Manual Select (stock + quantity).
- Algo 3: CARRY & COMPOUND PRO, delivery only; own allocation separate from Main Balance; Auto or user-selected stocks; no intraday and no stop loss; hold through settlement; target-based re-buy/sell cycles. Minimum gross profit threshold > ₹250 so net can remain at least ₹200 after costs.
- Every Algo has its own separately allocated budget.

## FYERS integration notes from earlier Android work (validate before reuse in web)
- Native Android bridge previously exposed JS interface `KHAN_FYERS`.
- Historical bridge methods: `hasToken`, `importToken`, `getQuotes`, `getOptionChain`.
- Historical callbacks: `onKhanFyersQuote`, `onKhanFyersOptionChain`, `onKhanFyersToken`, `onKhanFyersStreamState`.
- Earlier REST quotes endpoint used: `https://api-t1.fyers.in/data/quotes?symbols=...`.
- Historical OAuth Worker name: `wispy-pond-6922khan-fyers-auth`; app scheme: `khanaitrader://fyers-auth`.
- These are historical implementation notes, not proof of a working/current integration. Re-check current FYERS API documentation, OAuth requirements, callback handling and token refresh before reuse.
- Do not commit FYERS app secrets, access tokens, token files or any private credential.

## Authentication and user isolation
- Firebase project previously named `khan-ai-trader`; package name in Android app: `com.khanaitrader.app`.
- Phone authentication and per-user Firestore rules were planned/partially configured in the Android project.
- For web, confirm Firebase web app configuration and auth domain from the user's Firebase console; do not guess values or reuse Android config blindly.
- Every user-owned document/query must be scoped to authenticated UID and enforced by backend/security rules, not only by UI filtering.
- Tester accounts must never see one another's paper balance, trades, orders, portfolio or profile.

## Migration / single source of truth plan
1. Preserve the Floot project until a full verified source export exists.
2. Export the entire Floot source tree into this GitHub branch; include a manifest of source file paths and checksums.
3. Make this repository the canonical version-control home for all subsequent work. Every platform's code changes should be committed here.
4. If moving to Replit or another platform, connect the same GitHub repository/branch; do not create an unrelated duplicate project.
5. Work on feature branches and merge reviewed changes into the agreed main integration branch.
6. Keep platform-specific deployment configuration separate, but keep shared application source, docs, schema, and tests in GitHub.
7. Configure secrets independently in each platform's secret manager. Never put secrets in Git.
8. After every batch: run type checks, tests, browser/device checks as applicable, then commit and push the verified changes.
9. Maintain a `CHANGELOG.md` and update this handoff file when requirements or status change.
10. Only call the web app "ready" after deployment is live and tested; only call the Android app "ready" after a successful native build and install test.

## Next immediate actions
- When Floot daily limit is available, list all project files and export them in batches.
- Export app source, endpoints, database schema/migrations, dependency manifest and public assets.
- Create a source manifest and commit to this branch.
- Connect Replit after the user completes the connection prompt, then import this exact GitHub repository/branch.
- Resume the Portfolio implementation using the scope above, without modifying other tabs.
