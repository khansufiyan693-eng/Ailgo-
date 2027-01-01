# Fresh Standard Rebuild — Source Audit (2027-01-01)

This is a source-level audit of branch `fresh-standard-rebuild-2027`. It is not a claim of device testing.

## Confirmed source-level conflicts

1. **Theme architecture is contradictory.** The current `index.html` contains a `khan-home-angelone-reference` stylesheet that deliberately forces `.khan-home-dark` to remain dark even in light mode. Later styles attempt to reverse this. The file also contains several subsequent theme overrides and chart-specific dark surfaces. This explains why adding another CSS patch is not a reliable fix.
2. **Navigation has accumulated competing patches.** The same file has multiple rules for `nav[aria-label="Trading navigation"]`, including light and dark versions, followed by a viewport fix and a sixth-item visibility fix. The bottom nav is fixed in a later stylesheet, but earlier rules still conflict. This needs one authoritative layout rule, not another override.
3. **Home market tabs remain in the source.** The current Home regression test explicitly requires the six-item FYERS market tab list `Overview / F&O / Stocks / Commodities / ETFs / Indices`. This conflicts with the approved requirement: search at the top, one continuous Indian-market Home, and no duplicated six-tab navigation at the top.
4. **The current UX regression test enforces a dark workspace.** `scripts/test-dhan-ux.cjs` explicitly requires the dark bottom navigation and dark Dhan-inspired screen styling. That conflicts with the approved consistent-light-theme requirement.
5. **The current Home test requires a Global market tab.** `scripts/test-home-navigation.cjs` asserts `homeOverviewTab==="Global"`. The approved product scope is Indian markets only; no Forex/global market section.
6. **Current paper feed policy is fail-closed in the modular Algo feed.** `algo/01-feed.js` rejects unsupported sources, missing/future timestamps, and quotes older than 5 seconds. The risk ledger also requires a fresh verified FYERS quote. Preserve and extend this safety; do not loosen it to make a demo trade appear.
7. **Firestore rules are UID-scoped.** `firestore.rules` allows authenticated access only to `/users/{userId}` where the path UID equals the signed-in UID. This is a good baseline, but a two-account runtime isolation test is still required.
8. **The WebView frontend is a large bundled single-file implementation.** `index.html` is approximately 680 KB and contains a minified React application plus many appended style/behavior patches. A safe redesign requires isolating and testing screen components and state transitions; broad string replacement or a last-minute CSS override is unsafe.

## Existing automated test coverage found

The CI workflow currently runs:
- Embedded WebView JavaScript syntax validation.
- External Algo module syntax checks.
- Algo quote/capital regression tests.
- Home/navigation source-marker regression tests.
- Updater integration tests.
- Phone-auth/cloud-account tests.
- Mobile UX source-marker tests.
- Java/Gradle APK build.

These are useful but several tests currently lock in the wrong UX requirements listed above. Source-marker tests do not prove that buttons actually work on a physical Android WebView.

## Required correction sequence

1. Rewrite the UI acceptance tests first so they assert the approved product contract, not the legacy dark/global/duplicate-tab design.
2. Replace the competing theme CSS with one token-driven light theme and explicit component variants.
3. Establish one root scroll container and one fixed six-destination bottom navigation; remove competing navigation patches only after runtime tests cover chart overlays and auth screens.
4. Rebuild Home as search + continuous Indian-market sections. Keep balance out of Home.
5. Repair and test Account, Portfolio, Watchlist, Orders, and FYERS screens independently.
6. Verify Android bridge lifecycle, auth gating, token refresh, quote exchange timestamps, REST/stream health, and fail-closed paper execution.
7. Verify all three algo allocations and strategy requirements against tests and a market-hours FYERS session.
8. Run CI, install on a real Android phone, and complete a device checklist. CI success alone is not release acceptance.

## Release gate

Do not publish this branch as a completed app until the new tests pass, the APK builds, and real-phone tests confirm touch, scroll, bottom navigation, authentication, FYERS data, all primary screens, and all three paper algos. No real broker order capability may be introduced.
