package com.khanaitrader.app;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.view.Window;
import android.view.View;
import android.widget.TextView;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;
import org.json.JSONArray;

import com.tts.in.websocket.FyersSocket;
import com.tts.in.websocket.FyersSocketDelegate;
import com.tts.in.model.FyersClass;
import in.tts.hsjavalib.ChannelModes;
import java.util.Arrays;
import java.util.List;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;


import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private WebView webView;
    private final java.util.Map<String, Integer> fyersOptionLotCache = java.util.Collections.synchronizedMap(new java.util.HashMap<>());
    private final java.util.Map<String, org.json.JSONObject> fyersFoMasterCache = java.util.Collections.synchronizedMap(new java.util.HashMap<>());
    private final java.util.Map<String, org.json.JSONObject> fyersSymbolMasterCache = java.util.Collections.synchronizedMap(new java.util.HashMap<>());
    private final java.util.Map<String, Long> fyersSymbolMasterFetchedAt = java.util.Collections.synchronizedMap(new java.util.HashMap<>());
    private volatile String lastWebError = "";
    private static final int PICK_TOKEN_FILE = 721;
    private static final String APP_ID = "L687OPYY22-100";
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    // Keep quote REST requests independent from SDK/WebSocket connection work.
    // ConnectHSM may block while negotiating; it must never starve quote polling.
    private final ExecutorService fyersRestExecutor = Executors.newFixedThreadPool(2);
    private final ExecutorService fyersSocketExecutor = Executors.newSingleThreadExecutor();

    private volatile FyersSocket fyersDataSocket;
    private volatile boolean fyersStreamStarting = false;
    private volatile boolean fyersReconnectScheduled = false;
    private volatile boolean fyersShutdown = false;
    private int fyersReconnectAttempts = 0;
    private final android.os.Handler fyersReconnectHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable fyersReconnectRunnable = () -> {
        synchronized (MainActivity.this) { fyersReconnectScheduled = false; }
        startFyersDataSocket();
    };

    private static final List<String> FYERS_STREAM_SYMBOLS = Arrays.asList(
        "NSE:NIFTY50-INDEX", "NSE:NIFTYBANK-INDEX",
        "NSE:FINNIFTY-INDEX", "NSE:MIDCPNIFTY-INDEX",
        "BSE:SENSEX-INDEX", "BSE:BANKEX-INDEX",
        "NSE:INDUSINDBK-EQ", "NSE:PCJEWELLER-EQ",
        "NSE:UTLSOLAR-EQ", "NSE:GRASIM-EQ",
        "NSE:HDFCBANK-EQ", "NSE:ICICIGI-EQ",
        "NSE:INFY-EQ", "NSE:ITC-EQ",
        "NSE:KALYANKJIL-EQ", "NSE:ONGC-EQ",
        "NSE:PERSISTENT-EQ", "NSE:RELIANCE-EQ",
        "NSE:SBIN-EQ", "NSE:TCS-EQ",
        "NSE:TATAMOTORS-EQ", "NSE:VEDL-EQ",
        "NSE:SUZLON-EQ", "NSE:ICICIBANK-EQ",
        "NSE:BAJFINANCE-EQ", "NSE:BAJAJFINSV-EQ",
        "NSE:MARUTI-EQ", "NSE:BHARTIARTL-EQ",
        "NSE:ADANIENT-EQ", "NSE:ADANIPORTS-EQ",
        "NSE:ADANIGREEN-EQ", "NSE:TATASTEEL-EQ",
        "NSE:TATAPOWER-EQ", "NSE:ASIANPAINT-EQ",
        "NSE:HINDUNILVR-EQ", "NSE:TITAN-EQ",
        "NSE:COALINDIA-EQ", "NSE:NTPC-EQ",
        "NSE:POWERGRID-EQ", "NSE:ULTRACEMCO-EQ",
        "NSE:NESTLEIND-EQ", "NSE:BRITANNIA-EQ",
        "NSE:SUNPHARMA-EQ", "NSE:CIPLA-EQ",
        "NSE:DRREDDY-EQ", "NSE:HEROMOTOCO-EQ",
        "NSE:BAJAJ-AUTO-EQ", "NSE:WIPRO-EQ"
    );
    private final Set<String> subscribedSymbols = Collections.synchronizedSet(new HashSet<>(FYERS_STREAM_SYMBOLS));


    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);

        webView = new WebView(this);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(false);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        settings.setAllowFileAccessFromFileURLs(true);
        settings.setAllowUniversalAccessFromFileURLs(true);

        webView.setClickable(true);
        webView.setFocusable(true);
        webView.setFocusableInTouchMode(true);

        webView.setVerticalScrollBarEnabled(true);
        webView.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        webView.addJavascriptInterface(new FyersBridge(), "KHAN_FYERS");
        webView.addJavascriptInterface(new KhanAuthBridge(this, webView), "KHAN_AUTH");
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
            }

            @Override
            public void onReceivedError(WebView view, android.webkit.WebResourceRequest request, android.webkit.WebResourceError error) {
                if (request.isForMainFrame()) {
                    lastWebError = "Page load error " + error.getErrorCode() + ": " + error.getDescription();
                    showStartupDiagnostic("Main page failed to load");
                }
            }
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return url == null || !url.startsWith("file:///android_asset/");
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, android.webkit.WebResourceRequest request) {
                String url = request.getUrl().toString();
                return !url.startsWith("file:///android_asset/");
            }
        });
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onConsoleMessage(android.webkit.ConsoleMessage message) {
                String detail = message.message() + " @ " +
                    message.sourceId() + ":" + message.lineNumber();
                if (message.messageLevel() == android.webkit.ConsoleMessage.MessageLevel.ERROR) {
                    lastWebError = detail;
                }
                android.util.Log.e("KHAN_WEBVIEW", detail);
                return true;
            }
        });

        setContentView(webView);
        webView.loadUrl("file:///android_asset/index.html");
        webView.postDelayed(() -> handleFyersAuthIntent(getIntent()), 1200);
        if (getSharedPreferences("fyers_private", MODE_PRIVATE)
                .contains("access_token")) {
            webView.postDelayed(this::startFyersDataSocket, 1800);
        }


        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                this::handleSystemBack
            );
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (webView != null) webView.postDelayed(() -> handleFyersAuthIntent(intent), 500);
    }

    private void handleFyersAuthIntent(Intent intent) {
        if (intent == null || intent.getData() == null) return;
        Uri data = intent.getData();
        if (!"khanaitrader".equals(data.getScheme()) || !"fyers-auth".equals(data.getHost())) return;
        String token = data.getQueryParameter("access_token");
        if (token == null || token.length() < 20 || token.length() > 8192 ||
            token.contains(" ") || token.contains(":")) {
            notifyPage("error", "FYERS login returned an invalid token. Please retry.");
            return;
        }
        getSharedPreferences("fyers_private", MODE_PRIVATE).edit()
            .putString("access_token", token).apply();
        notifyPage("success", "Daily FYERS login completed. Reconnecting live market data…");
        startFyersDataSocket();
        setIntent(new Intent(this, MainActivity.class));
    }

    private class FyersBridge {
        @JavascriptInterface
        public void startLiveStream() {
            MainActivity.this.startFyersDataSocket();
        }

        @JavascriptInterface
        public void loadAngelOneScripMaster() {
            executor.execute(() -> {
                HttpURLConnection connection = null;
                try {
                    URL url = new URL("https://margincalculator.angelone.in/OpenAPI_File/files/OpenAPIScripMaster.json");
                    connection = (HttpURLConnection) url.openConnection();
                    connection.setRequestMethod("GET");
                    connection.setConnectTimeout(25000);
                    connection.setReadTimeout(45000);
                    connection.setRequestProperty("User-Agent", "KHAN-AI-TRADER/2.0");
                    connection.setRequestProperty("Accept", "application/json");
                    int status = connection.getResponseCode();
                    if (status < 200 || status >= 300) throw new Exception("Angel One scrip master HTTP " + status);
                    StringBuilder body = new StringBuilder();
                    try (BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream(), "UTF-8"))) {
                        String line;
                        while ((line = reader.readLine()) != null) body.append(line);
                    }
                    JSONArray source = new JSONArray(body.toString());
                    JSONArray normalized = new JSONArray();
                    int equityCount = 0;
                    int derivativeCount = 0;
                    for (int i = 0; i < source.length(); i++) {
                        JSONObject item = source.optJSONObject(i);
                        if (item == null) continue;
                        String segment = item.optString("exch_seg", "").toLowerCase();
                        if (!segment.equals("nse_cm") && !segment.equals("bse_cm") &&
                            !segment.equals("nse_fo") && !segment.equals("bse_fo") &&
                            !segment.equals("mcx_fo")) continue;
                        String token = item.optString("token", "");
                        String symbol = item.optString("symbol", "");
                        if (token.isEmpty() || symbol.isEmpty()) continue;
                        JSONObject row = new JSONObject();
                        row.put("token", token);
                        row.put("symbol", symbol);
                        row.put("name", item.optString("name", ""));
                        row.put("expiry", item.optString("expiry", ""));
                        row.put("strike", item.optString("strike", ""));
                        row.put("lotsize", item.optString("lotsize", "1"));
                        row.put("instrumenttype", item.optString("instrumenttype", ""));
                        row.put("exch_seg", segment);
                        row.put("tick_size", item.optString("tick_size", ""));
                        row.put("is_cas_enabled", item.optBoolean("is_cas_enabled", false));
                        normalized.put(row);
                        if (segment.equals("nse_cm") || segment.equals("bse_cm")) equityCount++;
                        else derivativeCount++;
                    }
                    JSONObject result = new JSONObject();
                    result.put("source", "ANGEL_ONE_OPENAPI_SCRIP_MASTER");
                    result.put("fetchedAt", System.currentTimeMillis());
                    result.put("total", normalized.length());
                    result.put("equityCount", equityCount);
                    result.put("derivativeCount", derivativeCount);
                    result.put("instruments", normalized);
                    final String payload = JSONObject.quote(result.toString());
                    final int finalEquityCount = equityCount;
                    final int finalDerivativeCount = derivativeCount;
                    runOnUiThread(() -> {
                        if (webView != null) webView.evaluateJavascript(
                            "window.onKhanAngelOneScripMaster&&window.onKhanAngelOneScripMaster(" + payload + ");", null);
                    });
                } catch (Exception e) {
                    final String message = e.getMessage() == null ? "Download failed" : e.getMessage();
                    runOnUiThread(() -> {
                        if (webView != null) webView.evaluateJavascript(
                            "window.onKhanAngelOneScripMasterError&&window.onKhanAngelOneScripMasterError(" + JSONObject.quote(message) + ");", null);
                    });
                } finally {
                    if (connection != null) connection.disconnect();
                }
            });
        }

        @JavascriptInterface
        public void loadSymbolMaster() {
            executor.execute(() -> {
                HttpURLConnection connection = null;
                try {
                    URL url = new URL("https://public.fyers.in/sym_details/NSE_CM_sym_master.json");
                    connection = (HttpURLConnection) url.openConnection();
                    connection.setRequestMethod("GET");
                    connection.setConnectTimeout(20000);
                    connection.setReadTimeout(30000);
                    connection.setRequestProperty("User-Agent", "KHAN-AI-TRADER/1.0");
                    int status = connection.getResponseCode();
                    if (status < 200 || status >= 300) throw new Exception("Symbol master HTTP " + status);
                    StringBuilder body = new StringBuilder();
                    try (BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream(), "UTF-8"))) {
                        String line;
                        while ((line = reader.readLine()) != null) body.append(line);
                    }
                    JSONObject master = new JSONObject(body.toString());
                    JSONArray result = new JSONArray();
                    Iterator<String> keys = master.keys();
                    while (keys.hasNext()) {
                        String symbol = keys.next();
                        if (!symbol.startsWith("NSE:") || !symbol.endsWith("-EQ")) continue;
                        JSONObject details = master.optJSONObject(symbol);
                        if (details != null && details.has("tradeStatus") && details.optInt("tradeStatus", 1) != 1) continue;
                        result.put(symbol);
                    }
                    final String payload = result.toString();
                    final String safe = JSONObject.quote(payload);
                    runOnUiThread(() -> {
                        if (webView != null) webView.evaluateJavascript("window.onKhanSymbolMaster&&window.onKhanSymbolMaster(" + safe + ");", null);
                    });
                } catch (Exception e) {
                    notifyPage("error", "FYERS NSE symbol master could not be loaded");
                } finally {
                    if (connection != null) connection.disconnect();
                }
            });
        }

        @JavascriptInterface
        public void subscribeSymbols(String csv, int planLimit) {
            if (csv == null || csv.length() > 100000 || (planLimit != 100 && planLimit != 5000) ||
                !csv.matches("[A-Za-z0-9:_&.,-]{1,100000}")) {
                notifyPage("error", "Invalid symbol subscription request");
                return;
            }
            List<String> additions = new ArrayList<>();
            synchronized (subscribedSymbols) {
                for (String symbol : csv.split(",")) {
                    if (!symbol.matches("(?:NSE|BSE):[A-Z0-9&._-]{3,40}(?:CE|PE|-EQ|-INDEX)")) continue;
                    if (!subscribedSymbols.contains(symbol)) additions.add(symbol);
                }
                if (subscribedSymbols.size() + additions.size() > planLimit) {
                    notifyPage("error", "FYERS plan limit reached: " + planLimit + " symbols");
                    return;
                }
                subscribedSymbols.addAll(additions);
            }
            if (additions.isEmpty()) {
                notifyPage("connecting", "Selected stocks are already subscribed");
                return;
            }
            FyersSocket socket = fyersDataSocket;
            if (socket != null) {
                executor.execute(() -> {
                    try {
                        FyersSocket active = fyersDataSocket;
                        if (active == null) throw new Exception("Data socket is not connected");
                        active.SubscribeData(additions);
                        notifyPage("connecting", additions.size() + " additional NSE stocks subscription sent");
                    } catch (Exception e) {
                        synchronized (subscribedSymbols) { subscribedSymbols.removeAll(additions); }
                        notifyPage("error", "Could not subscribe selected stocks");
                    }
                });
            } else {
                startFyersDataSocket();
            }
        }

        @JavascriptInterface
        public void unsubscribeSymbols(String csv) {
            if (csv == null || csv.length() > 1000 || !csv.matches("[A-Za-z0-9:_&.,-]{1,1000}")) return;
            List<String> removals = new ArrayList<>();
            synchronized (subscribedSymbols) {
                for (String symbol : csv.split(",")) {
                    if (!symbol.matches("(?:NSE|BSE|MCX):[A-Z0-9&._-]{3,60}(?:CE|PE)")) continue;
                    if (subscribedSymbols.remove(symbol)) removals.add(symbol);
                }
            }
            if (removals.isEmpty()) return;
            FyersSocket socket = fyersDataSocket;
            if (socket != null) {
                executor.execute(() -> {
                    try {
                        FyersSocket active = fyersDataSocket;
                        if (active == null) return;
                        active.UnSubscribeData(removals);
                        notifyPage("connecting", removals.size() + " closed option contract subscription(s) released");
                    } catch (Exception e) {
                        notifyPage("error", "Closed option contract removed from reconnect list; socket refresh will clear any lingering server subscription");
                    }
                });
            }
        }

        @JavascriptInterface
        public boolean hasToken() {
            return getSharedPreferences("fyers_private", MODE_PRIVATE)
                .contains("access_token");
        }

        @JavascriptInterface
        public void startDailyLogin(String workerUrl) {
            try {
                if (workerUrl == null || workerUrl.length() > 500) throw new Exception();
                Uri uri = Uri.parse(workerUrl.trim());
                String host = uri.getHost();
                if (!"https".equalsIgnoreCase(uri.getScheme()) || host == null ||
                    !uri.getPath().equals("/login") || uri.getQuery() != null ||
                    uri.getUserInfo() != null) throw new Exception();
                Intent browser = new Intent(Intent.ACTION_VIEW, uri);
                runOnUiThread(() -> {
                    try { startActivity(browser); }
                    catch (Exception launchError) { notifyPage("error", "Could not open FYERS login in browser"); }
                });
            } catch (Exception e) {
                notifyPage("error", "Enter your HTTPS Cloudflare Worker URL ending in /login");
            }
        }

        @JavascriptInterface
        public void importToken() {
            runOnUiThread(() -> {
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("*/*");
                intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"text/plain", "application/json", "application/octet-stream"});
                startActivityForResult(intent, PICK_TOKEN_FILE);
            });
        }

        @JavascriptInterface
        public void getQuotes(String symbols, String requestId) {
            if (symbols == null || requestId == null ||
                !requestId.matches("[A-Za-z0-9_-]{1,50}") ||
                !symbols.matches("[A-Za-z0-9:_,-]{1,1500}")) {
                sendResult(requestId, "{\"s\":\"error\",\"message\":\"Invalid request\"}");
                return;
            }

            String token = getSharedPreferences("fyers_private", MODE_PRIVATE)
                .getString("access_token", "");

            if (token.isEmpty()) {
                sendResult(requestId, "{\"s\":\"error\",\"message\":\"FYERS token not imported\"}");
                return;
            }

            fyersRestExecutor.execute(() -> {
                HttpURLConnection connection = null;
                String result;

                try {
                    String query = URLEncoder.encode(symbols, "UTF-8");
                    URL url = new URL("https://api-t1.fyers.in/data/quotes?symbols=" + query);
                    connection = (HttpURLConnection) url.openConnection();
                    connection.setRequestMethod("GET");
                    connection.setConnectTimeout(15000);
                    connection.setReadTimeout(15000);
                    connection.setRequestProperty("Authorization", APP_ID + ":" + token);
                    connection.setRequestProperty("User-Agent", "Mozilla/5.0");

                    int status = connection.getResponseCode();
                    InputStream stream = status >= 200 && status < 300
                        ? connection.getInputStream() : connection.getErrorStream();

                    StringBuilder body = new StringBuilder();
                    if (stream != null) {
                        BufferedReader reader = new BufferedReader(
                            new InputStreamReader(stream, "UTF-8"));
                        String line;
                        while ((line = reader.readLine()) != null) body.append(line);
                        reader.close();
                    }
                    result = body.length() > 0 ? body.toString()
                        : "{\"s\":\"error\",\"message\":\"Empty FYERS response\"}";

                } catch (Exception e) {
                    result = "{\"s\":\"error\",\"message\":\"Network request failed\"}";
                } finally {
                    if (connection != null) connection.disconnect();
                }

                sendResult(requestId, result);
            });
        }
        @android.webkit.JavascriptInterface
        public void getOptionLotSize(String symbol, String requestId) {
            if (symbol == null || !symbol.matches("(?:NSE|BSE):[A-Z0-9&._-]{3,40}(?:CE|PE)") ||
                requestId == null || !requestId.matches("[A-Za-z0-9_-]{1,70}")) return;
            new Thread(() -> {
                int lot = 0;
                try {
                    Integer cachedLot = fyersOptionLotCache.get(symbol);
                    if (cachedLot != null) {
                        lot = cachedLot;
                    } else {
                        String exchange = symbol.startsWith("MCX:") ? "MCX" : (symbol.startsWith("BSE:") ? "BSE" : "NSE");
                        org.json.JSONObject root = fyersFoMasterCache.get(exchange);
                        if (root == null) {
                            synchronized (fyersFoMasterCache) {
                                root = fyersFoMasterCache.get(exchange);
                                if (root == null) {
                                    String masterSegment = "MCX".equals(exchange) ? "MCX_COM" : exchange + "_FO";
                                    String master = "https://public.fyers.in/sym_details/" + masterSegment + "_sym_master.json";
                                    java.net.HttpURLConnection c = (java.net.HttpURLConnection)
                                        new java.net.URL(master).openConnection();
                                    c.setRequestMethod("GET");
                                    c.setConnectTimeout(15000);
                                    c.setReadTimeout(25000);
                                    StringBuilder body = new StringBuilder();
                                    try (java.io.BufferedReader reader = new java.io.BufferedReader(
                                        new java.io.InputStreamReader(c.getInputStream(), java.nio.charset.StandardCharsets.UTF_8))) {
                                        String line;
                                        while ((line = reader.readLine()) != null) body.append(line);
                                    } finally { c.disconnect(); }
                                    root = new org.json.JSONObject(body.toString());
                                    fyersFoMasterCache.put(exchange, root);
                                }
                            }
                        }
                        org.json.JSONObject item = root.optJSONObject(symbol);
                        if (item != null && item.optInt("tradeStatus", 0) == 1) lot = "MCX".equals(exchange) ? item.optInt("qtyMultiplier", item.optInt("minLotSize", 0)) : item.optInt("minLotSize", 0);
                        if (lot > 0) fyersOptionLotCache.put(symbol, lot);
                    }
                } catch (Exception ignored) {}
                final int result = lot;
                webView.post(() -> webView.evaluateJavascript(
                    "window.onKhanFyersLotSize&&window.onKhanFyersLotSize(" +
                    org.json.JSONObject.quote(requestId) + "," + result + "," +
                    org.json.JSONObject.quote(symbol) + ")", null));
            }).start();
        }

@JavascriptInterface
        public void searchSymbolMaster(String segment, String query, String requestId) {
            java.util.Set<String> allowed = new java.util.HashSet<>(java.util.Arrays.asList(
                "NSE_CM", "NSE_FO", "NSE_CD", "NSE_COM", "BSE_CM", "BSE_FO", "MCX_COM"
            ));
            if (segment == null || !allowed.contains(segment) ||
                query == null || !query.matches("[A-Za-z0-9& ._:\\-]{2,80}") ||
                requestId == null || !requestId.matches("[A-Za-z0-9_-]{1,50}")) {
                sendSymbolMasterSearchResult(requestId, segment, new org.json.JSONArray(), "Invalid symbol search");
                return;
            }
            final String needle = query.trim().toUpperCase(java.util.Locale.ROOT);
            fyersRestExecutor.execute(() -> {
                HttpURLConnection connection = null;
                try {
                    org.json.JSONObject root = fyersSymbolMasterCache.get(segment);
                    Long fetchedAt = fyersSymbolMasterFetchedAt.get(segment);
                    if (root == null || fetchedAt == null || System.currentTimeMillis() - fetchedAt > 12L * 60L * 60L * 1000L) {
                        String masterUrl = "https://public.fyers.in/sym_details/" + segment + "_sym_master.json";
                        connection = (HttpURLConnection) new URL(masterUrl).openConnection();
                        connection.setRequestMethod("GET");
                        connection.setConnectTimeout(15000);
                        connection.setReadTimeout(45000);
                        connection.setRequestProperty("User-Agent", "KHAN-AI-TRADER/2.0");
                        connection.setRequestProperty("Accept", "application/json");
                        int code = connection.getResponseCode();
                        if (code < 200 || code >= 300) throw new IllegalStateException("FYERS symbol master HTTP " + code);
                        StringBuilder body = new StringBuilder();
                        try (BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream(), java.nio.charset.StandardCharsets.UTF_8))) {
                            String line;
                            while ((line = reader.readLine()) != null) body.append(line);
                        }
                        root = new org.json.JSONObject(body.toString());
                        fyersSymbolMasterCache.put(segment, root);
                        fyersSymbolMasterFetchedAt.put(segment, System.currentTimeMillis());
                    }
                    org.json.JSONArray matches = new org.json.JSONArray();
                    java.util.Iterator<String> keys = root.keys();
                    while (keys.hasNext() && matches.length() < 40) {
                        String key = keys.next();
                        org.json.JSONObject item = root.optJSONObject(key);
                        if (item == null || item.optInt("tradeStatus", 1) == 0) continue;
                        String symbol = item.optString("symTicker", key);
                        if (!symbol.contains(":")) symbol = (segment.startsWith("MCX") ? "MCX:" : segment.startsWith("BSE") ? "BSE:" : "NSE:") + symbol;
                        String name = item.optString("exSymName", item.optString("symDetails", symbol));
                        String details = item.optString("symDetails", "");
                        String haystack = (symbol + " " + name + " " + details).toUpperCase(java.util.Locale.ROOT);
                        if (!haystack.contains(needle)) continue;
                        org.json.JSONObject result = new org.json.JSONObject();
                        result.put("symbol", symbol);
                        result.put("name", name);
                        result.put("segment", segment);
                        int lotSize = ("MCX_COM".equals(segment) || "NSE_COM".equals(segment) || "NSE_CD".equals(segment)) ? item.optInt("qtyMultiplier", item.optInt("minLotSize", 0)) : item.optInt("minLotSize", 0);
                        result.put("lotSize", lotSize);
                        result.put("tickSize", item.optDouble("tickSize", 0));
                        result.put("expiryDate", item.optString("expiryDate", ""));
                        result.put("strikePrice", item.optString("strikePrice", ""));
                        result.put("optionType", item.optString("optType", ""));
                        result.put("tradeStatus", item.optInt("tradeStatus", 1));
                        result.put("underlying", item.optString("underSym", ""));
                        matches.put(result);
                    }
                    sendSymbolMasterSearchResult(requestId, segment, matches, null);
                } catch (Exception error) {
                    sendSymbolMasterSearchResult(requestId, segment, new org.json.JSONArray(),
                        error.getMessage() == null ? "FYERS symbol master search failed" : error.getMessage());
                } finally {
                    if (connection != null) connection.disconnect();
                }
            });
        }

        private void sendSymbolMasterSearchResult(String requestId, String segment, org.json.JSONArray matches, String error) {
            if (requestId == null || !requestId.matches("[A-Za-z0-9_-]{1,50}")) return;
            String safeSegment = org.json.JSONObject.quote(segment == null ? "" : segment);
            String safeMatches = org.json.JSONObject.quote(matches == null ? "[]" : matches.toString());
            String safeError = error == null ? "null" : org.json.JSONObject.quote(error);
            String script = "window.onKhanFyersSymbolMasterSearch&&window.onKhanFyersSymbolMasterSearch(" +
                org.json.JSONObject.quote(requestId) + "," + safeSegment + "," + safeMatches + "," + safeError + ")";
            runOnUiThread(() -> {
                if (webView != null) webView.evaluateJavascript(script, null);
            });
        }

@JavascriptInterface
        public void getHistory(String symbol, String resolution, String rangeFrom, String rangeTo, String requestId) {
            if (symbol == null || !symbol.matches("(?:NSE|BSE|MCX):[A-Z0-9&._-]{2,60}") ||
                resolution == null || !resolution.matches("(?:5S|10S|15S|30S|45S|1|2|3|5|10|15|20|30|60|120|240|D|1D|1W|1M)") ||
                rangeFrom == null || !rangeFrom.matches("[0-9]{9,12}") ||
                rangeTo == null || !rangeTo.matches("[0-9]{9,12}") ||
                requestId == null || !requestId.matches("[A-Za-z0-9_-]{1,50}")) {
                sendHistoryResult(requestId, "{\"s\":\"error\",\"message\":\"Invalid history request\"}");
                return;
            }
            final long from;
            final long to;
            try {
                from = Long.parseLong(rangeFrom);
                to = Long.parseLong(rangeTo);
                if (from >= to || to - from > 366L * 24L * 60L * 60L) throw new IllegalArgumentException();
            } catch (Exception invalidRange) {
                sendHistoryResult(requestId, "{\"s\":\"error\",\"message\":\"Invalid history date range\"}");
                return;
            }
            String token = getSharedPreferences("fyers_private", MODE_PRIVATE).getString("access_token", "");
            if (token.isEmpty()) {
                sendHistoryResult(requestId, "{\"s\":\"error\",\"message\":\"FYERS token not imported\"}");
                return;
            }
            fyersRestExecutor.execute(() -> {
                HttpURLConnection connection = null;
                String result;
                try {
                    String query = "symbol=" + URLEncoder.encode(symbol, "UTF-8") +
                        "&resolution=" + URLEncoder.encode(resolution, "UTF-8") +
                        "&date_format=0&range_from=" + from + "&range_to=" + to;
                    URL url = new URL("https://api-t1.fyers.in/data/history?" + query);
                    connection = (HttpURLConnection) url.openConnection();
                    connection.setRequestMethod("GET");
                    connection.setConnectTimeout(15000);
                    connection.setReadTimeout(20000);
                    connection.setRequestProperty("Authorization", APP_ID + ":" + token);
                    connection.setRequestProperty("Accept", "application/json");
                    connection.setRequestProperty("User-Agent", "KHAN-AI-TRADER/1.0");
                    int status = connection.getResponseCode();
                    InputStream stream = status >= 200 && status < 300
                        ? connection.getInputStream() : connection.getErrorStream();
                    StringBuilder body = new StringBuilder();
                    if (stream != null) {
                        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, "UTF-8"))) {
                            String line;
                            while ((line = reader.readLine()) != null) body.append(line);
                        }
                    }
                    result = body.length() > 0 ? body.toString()
                        : "{\"s\":\"error\",\"message\":\"Empty FYERS history response (HTTP " + status + ")\"}";
                } catch (Exception e) {
                    result = "{\"s\":\"error\",\"message\":\"FYERS history request failed\"}";
                } finally {
                    if (connection != null) connection.disconnect();
                }
                sendHistoryResult(requestId, result);
            });
        }

        private void sendHistoryResult(String requestId, String result) {
            if (requestId == null || !requestId.matches("[A-Za-z0-9_-]{1,50}")) return;
            try {
                String safeResult = JSONObject.quote(result);
                runOnUiThread(() -> {
                    if (webView != null) webView.evaluateJavascript(
                        "window.onKhanFyersHistory&&window.onKhanFyersHistory('" +
                        requestId + "'," + safeResult + ");", null);
                });
            } catch (Exception ignored) {}
        }

@JavascriptInterface
        public void getOptionChain(String symbol, String strikeCount, String expiry, String requestId) {
                if (symbol == null || !symbol.matches("(?:NSE|BSE|MCX):[A-Z0-9&._-]{2,60}") ||
                    strikeCount == null || !strikeCount.matches("[1-2]?[0-9]|50") ||
                    requestId == null || !requestId.matches("[A-Za-z0-9_-]{1,50}") ||
                    (expiry != null && !expiry.isEmpty() && !expiry.matches("[0-9]{9,12}"))) {
                    sendOptionChainResult(requestId, "{\"s\":\"error\",\"message\":\"Invalid option-chain request\"}");
                    return;
                }
                String token = getSharedPreferences("fyers_private", MODE_PRIVATE).getString("access_token", "");
                if (token.isEmpty()) {
                    sendOptionChainResult(requestId, "{\"s\":\"error\",\"message\":\"FYERS token not imported\"}");
                    return;
                }
                executor.execute(() -> {
                    HttpURLConnection connection = null;
                    String result;
                    try {
                        String query = "symbol=" + URLEncoder.encode(symbol, "UTF-8") +
                            "&strikecount=" + URLEncoder.encode(strikeCount, "UTF-8") + "&greeks=1";
                        if (expiry != null && !expiry.isEmpty()) query += "&timestamp=" + URLEncoder.encode(expiry, "UTF-8");
                        URL url = new URL("https://api-t1.fyers.in/data/options-chain-v3?" + query);
                        connection = (HttpURLConnection) url.openConnection();
                        connection.setRequestMethod("GET");
                        connection.setConnectTimeout(15000);
                        connection.setReadTimeout(15000);
                        connection.setRequestProperty("Authorization", APP_ID + ":" + token);
                        connection.setRequestProperty("User-Agent", "Mozilla/5.0");
                        int status = connection.getResponseCode();
                        InputStream stream = status >= 200 && status < 300 ? connection.getInputStream() : connection.getErrorStream();
                        StringBuilder body = new StringBuilder();
                        if (stream != null) {
                            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, "UTF-8"));
                            String line;
                            while ((line = reader.readLine()) != null) body.append(line);
                            reader.close();
                        }
                        result = body.length() > 0 ? body.toString() : "{\"s\":\"error\",\"message\":\"Empty FYERS response\"}";
                    } catch (Exception e) {
                        result = "{\"s\":\"error\",\"message\":\"Option chain request failed\"}";
                    } finally {
                        if (connection != null) connection.disconnect();
                    }
                    sendOptionChainResult(requestId, result);
                });
            }

            private void sendOptionChainResult(String requestId, String result) {
                if (requestId == null || !requestId.matches("[A-Za-z0-9_-]{1,50}")) return;
                try {
                    String safeResult = JSONObject.quote(result);
                    runOnUiThread(() -> {
                        if (webView != null) webView.evaluateJavascript(
                            "if(window.onKhanFyersOptionChain){window.onKhanFyersOptionChain('" +
                            requestId + "'," + safeResult + ");}", null);
                    });
                } catch (Exception ignored) {}
            }

    }


    private synchronized void scheduleFyersReconnect() {
        if (fyersShutdown || fyersReconnectScheduled || isFinishing() || isDestroyed()) return;
        String token = getSharedPreferences("fyers_private", MODE_PRIVATE).getString("access_token", "");
        if (token == null || token.isEmpty()) return;
        long delayMs = Math.min(60000L, 3000L * (1L << Math.min(fyersReconnectAttempts, 4)));
        fyersReconnectAttempts++;
        fyersReconnectScheduled = true;
        fyersReconnectHandler.removeCallbacks(fyersReconnectRunnable);
        fyersReconnectHandler.postDelayed(fyersReconnectRunnable, delayMs);
    }

    private synchronized void startFyersDataSocket() {
        if (fyersShutdown || fyersStreamStarting || fyersDataSocket != null) return;
        fyersReconnectHandler.removeCallbacks(fyersReconnectRunnable);
        fyersReconnectScheduled = false;

        String token = getSharedPreferences("fyers_private", MODE_PRIVATE)
            .getString("access_token", "");
        if (token == null || token.isEmpty()) {
            notifyPage("error", "FYERS token required for live stream");
            return;
        }

        fyersStreamStarting = true;
        fyersSocketExecutor.execute(() -> {
            try {
                FyersClass fyers = FyersClass.getInstance();
                fyers.clientId = APP_ID;
                fyers.accessToken = token;

                FyersSocket socket = new FyersSocket(3);
                socket.webSocketDelegate = new FyersSocketDelegate() {
                    @Override public void OnOpen(String message) {
                        fyersReconnectAttempts = 0;
                        fyersReconnectHandler.removeCallbacks(fyersReconnectRunnable);
                        fyersReconnectScheduled = false;
                        try {
                            socketSubscribe(socket);
                            notifyPage("connecting", "FYERS Data Socket connected; waiting for ticks");
                        } catch (Exception e) {
                            notifyPage("error", "FYERS subscription failed");
                        }
                    }
                    @Override public void OnScrips(JSONObject data) {
                        forwardFyersTick(data);
                    }
                    @Override public void OnIndex(JSONObject data) {
                        forwardFyersTick(data);
                    }
                    @Override public void OnDepth(JSONObject data) {
                        forwardFyersTick(data);
                    }
                    @Override public void OnMessage(JSONObject data) {
                        forwardFyersTick(data);
                    }
                    @Override public void OnError(JSONObject data) {
                        fyersDataSocket = null;
                        fyersStreamStarting = false;
                        notifyPage("error", "FYERS Data Socket error; automatic reconnect scheduled");
                        try { socket.CloseHSM(); } catch (Exception ignored) {}
                        scheduleFyersReconnect();
                    }
                    @Override public void OnClose(String message) {
                        fyersDataSocket = null;
                        fyersStreamStarting = false;
                        notifyPage("disconnected", "FYERS Data Socket disconnected; REST fallback active; reconnect scheduled");
                        scheduleFyersReconnect();
                    }
                    @Override public void OnOrder(JSONObject data) {}
                    @Override public void OnTrade(JSONObject data) {}
                    @Override public void OnPosition(JSONObject data) {}
                };

                fyersDataSocket = socket;
                socket.ConnectHSM(ChannelModes.LITE);
            } catch (Exception e) {
                fyersDataSocket = null;
                fyersStreamStarting = false;
                notifyPage("error", "FYERS Data Socket could not start; automatic reconnect scheduled");
                scheduleFyersReconnect();
            }
        });
    }

    private void socketSubscribe(FyersSocket socket) {
        List<String> symbols;
        synchronized (subscribedSymbols) { symbols = new ArrayList<>(subscribedSymbols); }
        socket.SubscribeData(symbols);
        fyersStreamStarting = false;
    }

    private void forwardFyersTick(JSONObject data) {
        if (data == null || webView == null) return;
        String payload = data.toString();
        String safe = JSONObject.quote(payload);
        webView.post(() -> {
            if (webView != null) {
                webView.evaluateJavascript(
                    "window.onKhanFyersTick&&window.onKhanFyersTick(" + safe + ");",
                    null
                );
            }
        });
    }

    private synchronized void stopFyersDataSocket() {
        fyersShutdown = true;
        fyersReconnectHandler.removeCallbacks(fyersReconnectRunnable);
        fyersReconnectScheduled = false;
        FyersSocket socket = fyersDataSocket;
        fyersDataSocket = null;
        fyersStreamStarting = false;
        if (socket != null) {
            try { socket.CloseHSM(); } catch (Exception ignored) {}
        }
    }

    private void sendResult(String requestId, String result) {
        if (requestId == null || !requestId.matches("[A-Za-z0-9_-]{1,50}")) return;
        try {
            String safeResult = JSONObject.quote(result);
            runOnUiThread(() -> {
                if (webView != null) {
                    webView.evaluateJavascript(
                        "if(window.onKhanFyersQuote){window.onKhanFyersQuote('" +
                        requestId + "'," + safeResult + ");}", null);
                }
            });
        } catch (Exception ignored) {}
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == PICK_TOKEN_FILE && resultCode == RESULT_OK &&
            data != null && data.getData() != null) {
            Uri uri = data.getData();
            try (InputStream input = getContentResolver().openInputStream(uri)) {
                if (input == null) throw new Exception("File unavailable");

                BufferedReader reader = new BufferedReader(
                    new InputStreamReader(input, "UTF-8"));
                StringBuilder content = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) content.append(line.trim());

                String token = content.toString().trim();
                // Accept the common FYERS token-file formats: raw token, key=value,
                // or a small JSON object exported by an auth helper.
                if (token.startsWith("{")) {
                    JSONObject tokenJson = new JSONObject(token);
                    token = tokenJson.optString("access_token",
                        tokenJson.optString("accessToken", tokenJson.optString("token", ""))).trim();
                } else if (token.startsWith("access_token=")) {
                    token = token.substring("access_token=".length()).trim();
                }
                // Some exported files include the app-id prefix already. The REST
                // Authorization header adds it, so store only the token portion.
                String appPrefix = APP_ID + ":";
                if (token.startsWith(appPrefix)) token = token.substring(appPrefix.length()).trim();
                if (token.length() < 20 || token.length() > 8192 ||
                    token.contains(" ") || token.contains("\n") || token.contains("\r") ||
                    token.startsWith("{") || token.contains("=")) {
                    notifyPage("error", "Invalid FYERS token file. Choose today's raw access-token file or a JSON file containing access_token.");
                    return;
                }
                if (token.contains(":")) {
                    notifyPage("error", "Token app ID does not match this app's configured FYERS client ID.");
                    return;
                }

                getSharedPreferences("fyers_private", MODE_PRIVATE)
                    .edit().putString("access_token", token).apply();

                notifyPage("success", "FYERS token imported. Fetching live quotes…");
                webView.post(() -> webView.evaluateJavascript(
                    "window.onKhanFyersToken&&window.onKhanFyersToken('success','FYERS token imported. Fetching live quotes…');", null));
                startFyersDataSocket();
            } catch (Exception e) {
                notifyPage("error", "Could not import token file");
            }
        }
    }

    private void notifyPage(String status, String message) {
        if (webView == null) return;
        String safeStatus = JSONObject.quote(status);
        String safeMessage = JSONObject.quote(message);
        webView.post(() -> webView.evaluateJavascript(
            "if(window.onKhanFyersStreamState){window.onKhanFyersStreamState(" +
            safeStatus + "," + safeMessage + ");}" +
            "else if(window.onKhanFyersToken){window.onKhanFyersToken(" +
            safeStatus + "," + safeMessage + ");}", null));
    }


    private void showStartupDiagnostic(String reason) {
        if (webView == null) return;
        String safeReason = JSONObject.quote(reason == null ? "Startup error" : reason);
        String safeError = JSONObject.quote(lastWebError == null ? "" : lastWebError);
        webView.post(() -> {
            if (webView == null) return;
            webView.evaluateJavascript(
                "(function(){try{" +
                "var root=document.getElementById('root'),visible=false;" +
                "if(root){var nodes=root.querySelectorAll('*');for(var i=0;i<nodes.length;i++){" +
                "var e=nodes[i],c=getComputedStyle(e),r=e.getBoundingClientRect();" +
                "if(c.display!=='none'&&c.visibility!=='hidden'&&Number(c.opacity)!==0&&r.width>1&&r.height>1&&r.bottom>0&&r.right>0&&r.top<innerHeight&&r.left<innerWidth){visible=true;break;}}}" +
                "if(visible)return;" +
                "var old=document.getElementById('khan-native-startup-error');if(old)old.remove();" +
                "var p=document.createElement('main');p.id='khan-native-startup-error';" +
                "p.style.cssText='position:fixed;inset:0;z-index:2147483647;overflow:auto;background:#f8fafc;color:#111827;padding:24px 18px;font:14px system-ui;box-sizing:border-box';" +
                "var h=document.createElement('h2');h.textContent='KHAN AI TRADER • SCREEN STARTUP ERROR';h.style.cssText='font-size:20px;font-weight:800;margin:0 0 14px';" +
                "var d=document.createElement('pre');d.style.cssText='white-space:pre-wrap;overflow-wrap:anywhere;line-height:1.55;font:13px system-ui';" +
                "d.textContent='Reason: '+ " + safeReason + " + '\\nPage: '+document.readyState+'\\nRoot: '+(root?'found':'missing')+'\\nRoot children: '+(root?root.children.length:0)+'\\nBody text length: '+((document.body&&document.body.innerText)||'').length+'\\nJavaScript errors: '+((window.__KHAN_BOOT_ERRORS||[]).join(' | ')||'none captured')+'\\nWebView console: '+ " + safeError + ";" +
                "p.appendChild(h);p.appendChild(d);document.body.appendChild(p);" +
                "}catch(e){document.body.innerText='KHAN AI TRADER startup diagnostic failed: '+e;}})();",
                null
            );
        });
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void handleSystemBack() {
        if (webView == null) {
            finish();
            return;
        }
        webView.evaluateJavascript(
            "(function(){return window.KHAN_SYSTEM_BACK ? window.KHAN_SYSTEM_BACK() : false;})()",
            value -> {}
        );
    }

    @Override
    public void onBackPressed() {
        handleSystemBack();
    }

    @Override
    protected void onDestroy() {
        stopFyersDataSocket();
        if (webView != null) {
            webView.stopLoading();
            webView.removeJavascriptInterface("KHAN_FYERS");
            webView.removeJavascriptInterface("KHAN_AUTH");
            webView.destroy();
            webView = null;
        }
        executor.shutdownNow();
        fyersRestExecutor.shutdownNow();
        fyersSocketExecutor.shutdownNow();
        super.onDestroy();
    }
}
