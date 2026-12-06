# KHAN AI TRADER — Android Paper Demo

This Android WebView wrapper packages the supplied KHAN AI TRADER Paper Demo HTML as an installable Android app. It preserves browser LocalStorage in the app's private WebView storage.

## Build

Push this project to a GitHub repository. GitHub Actions runs `.github/workflows/android.yml`. Open Actions → Build KHAN AI TRADER APK → latest run → Artifacts → `KHAN-AI-TRADER-APK` and download `app-debug.apk`.

## Important scope

This is the supplied paper/demo interface only. Its quotes are simulated/random, not live exchange data. It does not connect to Angel One or place real orders. The ₹250 net-profit gate is a simulated screening rule, not a profit guarantee. App data can be lost if Android app storage is cleared or the app is uninstalled.
