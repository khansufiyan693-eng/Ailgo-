package com.khanaitrader.app;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.IntentFilter;
import android.os.Environment;
import android.provider.Settings;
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

public class MainActivity extends Activity implements FyersSocketDelegate {
    private WebView webView;
    private DownloadManager appUpdateDownloadManager;
    private long pendingAppUpdateDownload = -1L;
    private boolean appUpdateReceiverRegistered = false;
    private final BroadcastReceiver appUpdateReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (DownloadManager.ACTION_DOWNLOAD_COMPLETE.equals(intent.getAction())) {
                long id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L);
                if (id == pendingAppUpdateDownload) installDownloadedUpdate();
            }
        }
    };
    private volatile String lastWebError = "";
    private static final int PICK_TOKEN_FILE = 721;
    private static final String APP_ID = "L687OPYY22-100";
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    // Keep quote REST requests independent from SDK/WebSocket connection work.
    // ConnectHSM may block while negotiating; it must never starve quote polling.
    private final ExecutorService fyersRestExecutor = Executors.newFixedThreadPool(2);
    private final ExecutorService fyersSocketExecutor = Executors.newSingleThreadExecutor();

    private volatile FyersSocket fyersDataSocket;
    private volatile FyersSocket fyersIntentionallyClosedSocket;
    private volatile boolean fyersStreamStarting = false;
    private final android.os.Handler fyersReconnectHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private volatile int fyersReconnectAttempts = 0;
    private volatile boolean fyersReconnectPending = false;
    private static final int FYERS_MAX_RECONNECT_ATTEMPTS = 10;

    private static final List<String> FYERS_STREAM_SYMBOLS = Arrays.asList(
        "NSE:NIFTY50-INDEX", "NSE:NIFTYBANK-INDEX", "BSE:SENSEX-INDEX",
        "NSE:FINNIFTY-INDEX", "NSE:MIDCPNIFTY-INDEX",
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
        // Match WebView text zoom to Android's selected system font scale.
        float systemFontScale = getResources().getConfiguration().fontScale;
        settings.setTextZoom(Math.max(50, Math.min(200, Math.round(100f * systemFontScale))));
        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        // Prevent Android WebView from force-darkening this explicitly styled trading UI.
        // Theme colors are controlled by the app stylesheet, not the device's automatic inversion.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            settings.setAlgorithmicDarkeningAllowed(false);
        }
        settings.setAllowFileAccessFromFileURLs(true);
        // Keep file-origin JavaScript from reaching arbitrary network origins; all market and auth traffic uses native bridges.
        settings.setAllowUniversalAccessFromFileURLs(false);

        webView.setClickable(true);
        webView.setFocusable(true);
        webView.setFocusableInTouchMode(true);

        webView.setVerticalScrollBarEnabled(true);
        webView.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        webView.addJavascriptInterface(new FyersBridge(), "KHAN_FYERS");
        webView.addJavascriptInterface(new KhanAuthBridge(this, webView), "KHAN_AUTH");
        webView.addJavascriptInterface(new AppUpdateBridge(), "KHAN_UPDATE");
        appUpdateDownloadManager = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
        IntentFilter updateFilter = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(appUpdateReceiver, updateFilter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(appUpdateReceiver, updateFilter);
        appUpdateReceiverRegistered = true;
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                // React startup failures do not trigger onReceivedError. Detect a blank
                // login root and show the captured JavaScript/WebView error on-screen.
                view.postDelayed(() -> {
                    if (webView != view) return;
                    view.evaluateJavascript(
                        "(function(){var root=document.getElementById('root');if(!root)return false;" +
                        "var nodes=root.querySelectorAll('*');for(var i=0;i<nodes.length;i++){" +
                        "var e=nodes[i],c=getComputedStyle(e),b=e.getBoundingClientRect();" +
                        "if(c.display!=='none'&&c.visibility!=='hidden'&&Number(c.opacity)!==0&&" +
                        "b.width>1&&b.height>1&&b.bottom>0&&b.right>0&&b.top<innerHeight&&b.left<innerWidth)return true;}" +
                        "return false;})()",
                        value -> {
                            if ("false".equals(value)) {
                                showStartupDiagnostic("Login screen did not render after page load");
                            }
                        }
                    );
                }, 2500);
                // Resume the saved FYERS stream only after WebView has had time to render.
                // Socket work runs on its own executor and cannot block the login screen.
                view.postDelayed(() -> {
                    if (webView != view || isFinishing() || isDestroyed()) return;
                    String savedToken = getSharedPreferences("fyers_private", MODE_PRIVATE)
                        .getString("access_token", "");
                    if (savedToken != null && !savedToken.isEmpty()) startFyersDataSocket();
                }, 3000);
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
        handleFyersAuthIntent(getIntent());
        // Do not auto-start the FYERS SDK during app startup.
        // A previously saved token must never prevent the login screen from rendering.
        // FYERS connects only after the user explicitly saves/imports the token.


        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                this::handleSystemBack
            );
        }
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
                JSONArray result = new JSONArray();
                Set<String> seen = new HashSet<>();
                String[] masters = {
                    "https://public.fyers.in/sym_details/NSE_CM_sym_master.json",
                    "https://public.fyers.in/sym_details/BSE_CM_sym_master.json"
                };
                try {
                    for (String masterUrl : masters) {
                        HttpURLConnection connection = null;
                        try {
                            connection = (HttpURLConnection) new URL(masterUrl).openConnection();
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
                            Iterator<String> keys = master.keys();
                            while (keys.hasNext()) {
                                String symbol = keys.next();
                                boolean nseEquity = symbol.startsWith("NSE:") && symbol.endsWith("-EQ");
                                boolean bseCash = symbol.startsWith("BSE:");
                                if ((!nseEquity && !bseCash) || !seen.add(symbol)) continue;
                                JSONObject details = master.optJSONObject(symbol);
                                if (details != null && details.has("tradeStatus") && details.optInt("tradeStatus", 1) != 1) continue;
                                result.put(symbol);
                            }
                        } finally {
                            if (connection != null) connection.disconnect();
                        }
                    }
                    final String safe = JSONObject.quote(result.toString());
                    runOnUiThread(() -> {
                        if (webView != null) webView.evaluateJavascript("window.onKhanSymbolMaster&&window.onKhanSymbolMaster(" + safe + ");", null);
                    });
                } catch (Exception e) {
                    notifyPage("error", "FYERS NSE/BSE symbol master could not be loaded");
                }
            });
        }

        @JavascriptInterface
        public void loadCrudeOilContract() {
            executor.execute(() -> {
                HttpURLConnection connection = null;
                try {
                    URL url = new URL("https://public.fyers.in/sym_details/MCX_COM_sym_master.json");
                    connection = (HttpURLConnection) url.openConnection();
                    connection.setRequestMethod("GET");
                    connection.setConnectTimeout(20000);
                    connection.setReadTimeout(30000);
                    connection.setRequestProperty("User-Agent", "KHAN-AI-TRADER/1.0");
                    int status = connection.getResponseCode();
                    if (status < 200 || status >= 300) throw new Exception("MCX symbol master HTTP " + status);
                    StringBuilder body = new StringBuilder();
                    try (BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream(), "UTF-8"))) {
                        String line;
                        while ((line = reader.readLine()) != null) body.append(line);
                    }
                    JSONObject master = new JSONObject(body.toString());
                    Iterator<String> keys = master.keys();
                    String selected = "";
                    long nearestExpiry = Long.MAX_VALUE;
                    long now = System.currentTimeMillis() / 1000L;
                    while (keys.hasNext()) {
                        String symbol = keys.next();
                        if (!symbol.startsWith("MCX:CRUDEOILM") || !symbol.endsWith("FUT")) continue;
                        JSONObject details = master.optJSONObject(symbol);
                        if (details == null || details.optInt("tradeStatus", 1) != 1) continue;
                        long expiry = details.optLong("expiryDate", 0L);
                        if (expiry > 1000000000000L) expiry /= 1000L;
                        if (expiry > now && expiry < nearestExpiry) {
                            nearestExpiry = expiry;
                            selected = symbol;
                        }
                    }
                    if (selected.isEmpty()) throw new Exception("No active MCX CRUDEOILM futures contract found");
                    final String contract = selected;
                    runOnUiThread(() -> {
                        if (webView != null) webView.evaluateJavascript(
                            "window.onKhanCrudeOilSymbol&&window.onKhanCrudeOilSymbol(" + JSONObject.quote(contract) + ");", null);
                    });
                } catch (Exception e) {
                    final String message = e.getMessage() == null ? "MCX crude-oil contract lookup failed" : e.getMessage();
                    runOnUiThread(() -> {
                        if (webView != null) webView.evaluateJavascript(
                            "window.onKhanCrudeOilSymbolError&&window.onKhanCrudeOilSymbolError(" + JSONObject.quote(message) + ");", null);
                    });
                } finally {
                    if (connection != null) connection.disconnect();
                }
            });
        }

        @JavascriptInterface
        public boolean subscribeSymbols(String csv, int planLimit) {
            if (csv == null || csv.length() > 100000 || (planLimit != 100) ||
                !csv.matches("[A-Za-z0-9:_&.,-]{1,100000}")) {
                notifyPage("error", "Invalid symbol subscription request");
                return false;
            }
            List<String> additions = new ArrayList<>();
            synchronized (subscribedSymbols) {
                for (String symbol : csv.split(",")) {
                    if (!symbol.matches("(NSE|BSE|MCX):[A-Z0-9&._-]+")) continue;
                    if (!subscribedSymbols.contains(symbol)) additions.add(symbol);
                }
                if (subscribedSymbols.size() + additions.size() > planLimit) {
                    notifyPage("error", "FYERS plan limit reached: " + planLimit + " symbols");
                    return false;
                }
                subscribedSymbols.addAll(additions);
            }
            if (additions.isEmpty()) {
                notifyPage("connecting", "Selected stocks are already subscribed");
                return true;
            }
            FyersSocket socket = fyersDataSocket;
            if (socket != null) {
                executor.execute(() -> {
                    try {
                        FyersSocket active = fyersDataSocket;
                        if (active == null) throw new Exception("Data socket is not connected");
                        active.SubscribeData(additions);
                        notifyPage("connecting", additions.size() + " additional FYERS symbols subscription sent");
                    } catch (Exception e) {
                        synchronized (subscribedSymbols) { subscribedSymbols.removeAll(additions); }
                        notifyPage("error", "Could not subscribe selected stocks");
                    }
                });
            } else {
                startFyersDataSocket();
            }
            return true;
        }

        @JavascriptInterface
        public boolean removeSymbols(String csv) {
            if (csv == null || csv.length() > 100000 || !csv.matches("[A-Za-z0-9:_&.,-]{1,100000}")) return false;
            synchronized (subscribedSymbols) {
                for (String symbol : csv.split(",")) subscribedSymbols.remove(symbol);
            }
            return true;
        }

        @JavascriptInterface
        public boolean hasToken() {
            return getSharedPreferences("fyers_private", MODE_PRIVATE)
                .contains("access_token");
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
        public void openFyersLogin() {
            runOnUiThread(() -> {
                try {
                    Intent intent = new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://wispy-pond-6922khan-fyers-auth.khansufiyan693.workers.dev/login"));
                    startActivity(intent);
                } catch (Exception e) {
                    notifyPage("error", "Could not open secure FYERS login");
                }
            });
        }

        @JavascriptInterface
        public void openFyersDashboard() {
            runOnUiThread(() -> {
                try {
                    Intent intent = new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://myapi.fyers.in/dashboard/"));
                    startActivity(intent);
                } catch (Exception e) {
                    notifyPage("error", "Could not open FYERS API Dashboard");
                }
            });
        }

        @JavascriptInterface
        public void saveAccessToken(String rawToken) {
            if (rawToken == null) {
                notifyPage("error", "Paste today's FYERS access token first");
                return;
            }
            String token = rawToken.trim();
            String appPrefix = APP_ID + ":";
            if (token.startsWith(appPrefix)) token = token.substring(appPrefix.length()).trim();
            if (token.length() < 20 || token.length() > 8192 ||
                token.matches(".*\\s+.*") ||
                token.startsWith("{") || token.contains("=") || token.contains(":")) {
                notifyPage("error", "Invalid token. Paste only the raw FYERS access_token.");
                return;
            }
            final String validToken = token;
            getSharedPreferences("fyers_private", MODE_PRIVATE)
                .edit().putString("access_token", validToken).apply();
            fyersReconnectHandler.removeCallbacksAndMessages(null);
            fyersReconnectAttempts = 0;
            fyersReconnectPending = false;
            stopFyersDataSocket();
            notifyPage("success", "FYERS access token saved. Connecting…");
            webView.post(() -> webView.evaluateJavascript(
                "window.onKhanFyersToken&&window.onKhanFyersToken('success','Token saved. Connecting FYERS…');" +
                "var t=document.getElementById('kfmanual');if(t)t.value='';", null));
            startFyersDataSocket();
        }

        private String rateLimitError(HttpURLConnection connection) {
            long retryAfterMs = 60000L;
            try {
                String millis = connection == null ? null : connection.getHeaderField("X-Retry-After-Ms");
                if (millis != null && !millis.trim().isEmpty()) {
                    retryAfterMs = Long.parseLong(millis.trim());
                } else {
                    String seconds = connection == null ? null : connection.getHeaderField("Retry-After");
                    if (seconds != null && !seconds.trim().isEmpty()) {
                        retryAfterMs = Long.parseLong(seconds.trim()) * 1000L;
                    }
                }
            } catch (Exception ignored) { }
            retryAfterMs = Math.max(1000L, Math.min(300000L, retryAfterMs));
            return "{\"s\":\"error\",\"code\":-429,\"retryAfterMs\":" + retryAfterMs +
                ",\"message\":\"FYERS API rate limit reached; wait before retrying.\"}";
        }

        @JavascriptInterface
        public void getQuotes(String symbols, String requestId) {
            if (symbols == null || requestId == null ||
                !requestId.matches("[A-Za-z0-9_-]{1,50}") ||
                !symbols.matches("[A-Za-z0-9:&._,-]{1,1500}")) {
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
                    result = status == 429 ? rateLimitError(connection) : (body.length() > 0 ? body.toString()
                        : "{\"s\":\"error\",\"message\":\"Empty FYERS response\"}");

                } catch (Exception e) {
                    result = "{\"s\":\"error\",\"message\":\"Network request failed\"}";
                } finally {
                    if (connection != null) connection.disconnect();
                }

                sendResult(requestId, result);
            });
        }
        @JavascriptInterface
        public void getHistory(String symbol, String resolution, String rangeFrom, String rangeTo, String requestId) {
            if (symbol == null || !symbol.matches("[A-Z]{3,5}:[A-Z0-9&._-]{1,40}") ||
                resolution == null || !resolution.matches("5S|10S|15S|30S|45S|1|2|3|5|10|15|20|30|45|60|120|180|240|D|1D|1W|1M") ||
                rangeFrom == null || !rangeFrom.matches("[0-9]{9,12}") ||
                rangeTo == null || !rangeTo.matches("[0-9]{9,12}") ||
                requestId == null || !requestId.matches("[A-Za-z0-9_-]{1,50}")) {
                sendHistoryResult(requestId, "{\"s\":\"error\",\"message\":\"Invalid historical-data request\"}");
                return;
            }
            String token = getSharedPreferences("fyers_private", MODE_PRIVATE)
                .getString("access_token", "");
            if (token == null || token.isEmpty()) {
                sendHistoryResult(requestId, "{\"s\":\"error\",\"message\":\"FYERS token not imported\"}");
                return;
            }
            fyersRestExecutor.execute(() -> {
                HttpURLConnection connection = null;
                String result;
                try {
                    String query = "symbol=" + URLEncoder.encode(symbol, "UTF-8") +
                        "&resolution=" + URLEncoder.encode(resolution, "UTF-8") +
                        "&date_format=0&range_from=" + URLEncoder.encode(rangeFrom, "UTF-8") +
                        "&range_to=" + URLEncoder.encode(rangeTo, "UTF-8");
                    URL url = new URL("https://api-t1.fyers.in/data/history?" + query);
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
                        BufferedReader reader = new BufferedReader(new InputStreamReader(stream, "UTF-8"));
                        String line;
                        while ((line = reader.readLine()) != null) body.append(line);
                        reader.close();
                    }
                    result = status == 429 ? rateLimitError(connection) : (body.length() > 0 ? body.toString()
                        : "{\"s\":\"error\",\"message\":\"Empty FYERS history response\"}");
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
            String safeResult = JSONObject.quote(result);
            runOnUiThread(() -> {
                if (webView != null) webView.evaluateJavascript(
                    "window.onKhanFyersHistory&&window.onKhanFyersHistory(" +
                    JSONObject.quote(requestId) + "," + safeResult + ");", null);
            });
        }

        @JavascriptInterface
        public void getMarketDepth(String symbol, String requestId) {
            if (symbol == null || !symbol.matches("[A-Z]{3,5}:[A-Z0-9&_-]{1,40}") ||
                requestId == null || !requestId.matches("[A-Za-z0-9_-]{1,50}")) {
                sendMarketDepthResult(requestId, "{\"s\":\"error\",\"message\":\"Invalid market-depth request\"}");
                return;
            }
            String token = getSharedPreferences("fyers_private", MODE_PRIVATE)
                .getString("access_token", "");
            if (token == null || token.isEmpty()) {
                sendMarketDepthResult(requestId, "{\"s\":\"error\",\"message\":\"FYERS token not imported\"}");
                return;
            }
            fyersRestExecutor.execute(() -> {
                HttpURLConnection connection = null;
                String result;
                try {
                    String query = "symbol=" + URLEncoder.encode(symbol, "UTF-8") + "&ohlcv_flag=1";
                    URL url = new URL("https://api-t1.fyers.in/data/depth?" + query);
                    connection = (HttpURLConnection) url.openConnection();
                    connection.setRequestMethod("GET");
                    connection.setConnectTimeout(12000);
                    connection.setReadTimeout(12000);
                    connection.setRequestProperty("Authorization", APP_ID + ":" + token);
                    connection.setRequestProperty("User-Agent", "Mozilla/5.0");
                    int status = connection.getResponseCode();
                    InputStream stream = status >= 200 && status < 300
                        ? connection.getInputStream() : connection.getErrorStream();
                    StringBuilder body = new StringBuilder();
                    if (stream != null) {
                        BufferedReader reader = new BufferedReader(new InputStreamReader(stream, "UTF-8"));
                        String line;
                        while ((line = reader.readLine()) != null) body.append(line);
                        reader.close();
                    }
                    result = status == 429 ? rateLimitError(connection) : (body.length() > 0 ? body.toString()
                        : "{\"s\":\"error\",\"message\":\"Empty FYERS depth response\"}");
                } catch (Exception e) {
                    result = "{\"s\":\"error\",\"message\":\"FYERS depth request failed\"}";
                } finally {
                    if (connection != null) connection.disconnect();
                }
                sendMarketDepthResult(requestId, result);
            });
        }

        private void sendMarketDepthResult(String requestId, String result) {
            if (requestId == null || !requestId.matches("[A-Za-z0-9_-]{1,50}")) return;
            String safeResult = JSONObject.quote(result);
            runOnUiThread(() -> {
                if (webView != null) webView.evaluateJavascript(
                    "window.onKhanFyersMarketDepth&&window.onKhanFyersMarketDepth(" +
                    JSONObject.quote(requestId) + "," + safeResult + ");", null);
            });
        }

        @JavascriptInterface
        public void getMarketStatus(String requestId) {
            if (requestId == null || !requestId.matches("[A-Za-z0-9_-]{1,50}")) return;
            String token = getSharedPreferences("fyers_private", MODE_PRIVATE).getString("access_token", "");
            if (token == null || token.isEmpty()) {
                sendFyersApiResult("onKhanFyersMarketStatus", requestId, "{\"s\":\"error\",\"message\":\"FYERS token not imported\"}");
                return;
            }
            fyersRestExecutor.execute(() -> {
                HttpURLConnection connection = null;
                String result;
                try {
                    URL url = new URL("https://api-t1.fyers.in/data/marketStatus");
                    connection = (HttpURLConnection) url.openConnection();
                    connection.setRequestMethod("GET");
                    connection.setConnectTimeout(12000);
                    connection.setReadTimeout(12000);
                    connection.setRequestProperty("Authorization", APP_ID + ":" + token);
                    connection.setRequestProperty("Accept", "application/json");
                    int status = connection.getResponseCode();
                    InputStream stream = status >= 200 && status < 300 ? connection.getInputStream() : connection.getErrorStream();
                    StringBuilder body = new StringBuilder();
                    if (stream != null) {
                        BufferedReader reader = new BufferedReader(new InputStreamReader(stream, "UTF-8"));
                        String line;
                        while ((line = reader.readLine()) != null) body.append(line);
                        reader.close();
                    }
                    result = body.length() > 0 ? body.toString() : "{\"s\":\"error\",\"message\":\"Empty market-status response (HTTP " + status + ")\"}";
                } catch (Exception e) {
                    result = "{\"s\":\"error\",\"message\":\"FYERS market-status request failed\"}";
                } finally {
                    if (connection != null) connection.disconnect();
                }
                sendFyersApiResult("onKhanFyersMarketStatus", requestId, result);
            });
        }

        @JavascriptInterface
        public void getFuturesChain(String symbol, String requestId) {
            if (symbol == null || !symbol.matches("[A-Z]{3,5}:[A-Z0-9&._-]{1,40}") ||
                requestId == null || !requestId.matches("[A-Za-z0-9_-]{1,50}")) {
                sendFyersApiResult("onKhanFyersFuturesChain", requestId, "{\"s\":\"error\",\"message\":\"Invalid futures-chain request\"}");
                return;
            }
            String token = getSharedPreferences("fyers_private", MODE_PRIVATE).getString("access_token", "");
            if (token == null || token.isEmpty()) {
                sendFyersApiResult("onKhanFyersFuturesChain", requestId, "{\"s\":\"error\",\"message\":\"FYERS token not imported\"}");
                return;
            }
            fyersRestExecutor.execute(() -> {
                HttpURLConnection connection = null;
                String result;
                try {
                    String query = "symbol=" + URLEncoder.encode(symbol, "UTF-8");
                    URL url = new URL("https://api-t1.fyers.in/data/futures-chain?" + query);
                    connection = (HttpURLConnection) url.openConnection();
                    connection.setRequestMethod("GET");
                    connection.setConnectTimeout(12000);
                    connection.setReadTimeout(15000);
                    connection.setRequestProperty("Authorization", APP_ID + ":" + token);
                    connection.setRequestProperty("Accept", "application/json");
                    int status = connection.getResponseCode();
                    InputStream stream = status >= 200 && status < 300 ? connection.getInputStream() : connection.getErrorStream();
                    StringBuilder body = new StringBuilder();
                    if (stream != null) {
                        BufferedReader reader = new BufferedReader(new InputStreamReader(stream, "UTF-8"));
                        String line;
                        while ((line = reader.readLine()) != null) body.append(line);
                        reader.close();
                    }
                    result = body.length() > 0 ? body.toString() : "{\"s\":\"error\",\"message\":\"Empty futures-chain response (HTTP " + status + ")\"}";
                } catch (Exception e) {
                    result = "{\"s\":\"error\",\"message\":\"FYERS futures-chain request failed\"}";
                } finally {
                    if (connection != null) connection.disconnect();
                }
                sendFyersApiResult("onKhanFyersFuturesChain", requestId, result);
            });
        }

        private void sendFyersApiResult(String callback, String requestId, String result) {
            if (requestId == null || !requestId.matches("[A-Za-z0-9_-]{1,50}") ||
                !("onKhanFyersMarketStatus".equals(callback) || "onKhanFyersFuturesChain".equals(callback))) return;
            String safe = JSONObject.quote(result == null ? "{}" : result);
            String safeId = JSONObject.quote(requestId);
            runOnUiThread(() -> {
                if (webView != null) webView.evaluateJavascript(
                    "window." + callback + "&&window." + callback + "(" + safeId + "," + safe + ");", null);
            });
        }

        @JavascriptInterface
        public void getScreenersConfig(String requestId) {
            requestFyersScreener("config", "", "", "", "", requestId);
        }

        @JavascriptInterface
        public void getScreener(String type, String screenerId, String fields,
                                String universe, String timeframe, String requestId) {
            if (type == null || !(type.equals("standard") || type.equals("technical") ||
                    type.equals("candlestick")) ||
                screenerId == null || !screenerId.matches("[A-Za-z0-9_]{1,80}") ||
                (fields != null && !fields.isEmpty() && !fields.matches("[A-Za-z0-9_,]{1,400}")) ||
                (universe != null && !universe.isEmpty() && !universe.matches("[A-Za-z0-9_]{1,40}")) ||
                (timeframe != null && !timeframe.isEmpty() && !timeframe.matches("[A-Za-z0-9_]{1,40}")) ||
                requestId == null || !requestId.matches("[A-Za-z0-9_-]{1,50}")) {
                sendScreenerResult(requestId, "{\"s\":\"error\",\"message\":\"Invalid FYERS screener request\"}");
                return;
            }
            requestFyersScreener(type, screenerId, fields, universe, timeframe, requestId);
        }

        private void requestFyersScreener(String type, String screenerId, String fields,
                                          String universe, String timeframe, String requestId) {
            if (requestId == null || !requestId.matches("[A-Za-z0-9_-]{1,50}")) return;
            String token = getSharedPreferences("fyers_private", MODE_PRIVATE)
                .getString("access_token", "");
            if (token == null || token.isEmpty()) {
                sendScreenerResult(requestId, "{\"s\":\"error\",\"message\":\"FYERS token not imported\"}");
                return;
            }
            fyersRestExecutor.execute(() -> {
                HttpURLConnection connection = null;
                String result;
                try {
                    String endpoint = "https://api-t1.fyers.in/api/v3/screeners/" + type;
                    String query = "";
                    if (!type.equals("config")) {
                        query = "screener_id=" + URLEncoder.encode(screenerId, "UTF-8");
                        if (fields != null && !fields.isEmpty())
                            query += "&fields=" + URLEncoder.encode(fields, "UTF-8");
                        if (universe != null && !universe.isEmpty())
                            query += "&universe=" + URLEncoder.encode(universe, "UTF-8");
                        if (timeframe != null && !timeframe.isEmpty())
                            query += "&timeframe=" + URLEncoder.encode(timeframe, "UTF-8");
                    }
                    URL url = new URL(endpoint + (query.isEmpty() ? "" : "?" + query));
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
                        BufferedReader reader = new BufferedReader(
                            new InputStreamReader(stream, "UTF-8"));
                        String line;
                        while ((line = reader.readLine()) != null) body.append(line);
                        reader.close();
                    }
                    result = body.length() > 0 ? body.toString()
                        : "{\"s\":\"error\",\"message\":\"Empty FYERS screener response (HTTP " + status + ")\"}";
                } catch (Exception e) {
                    result = "{\"s\":\"error\",\"message\":\"FYERS screener request failed\"}";
                } finally {
                    if (connection != null) connection.disconnect();
                }
                sendScreenerResult(requestId, result);
            });
        }

        private void sendScreenerResult(String requestId, String result) {
            if (requestId == null || !requestId.matches("[A-Za-z0-9_-]{1,50}")) return;
            String safe = JSONObject.quote(result == null ? "{}" : result);
            runOnUiThread(() -> {
                if (webView != null) webView.evaluateJavascript(
                    "window.onKhanFyersScreener&&window.onKhanFyersScreener(" +
                    JSONObject.quote(requestId) + "," + safe + ");", null);
            });
        }

        private final java.util.Map<String, org.json.JSONObject> optionMasterCache = new java.util.HashMap<>();
        private final java.util.Map<String, Long> optionMasterCacheAt = new java.util.HashMap<>();
        private static final long OPTION_MASTER_TTL_MS = 6L * 60L * 60L * 1000L;

        private synchronized org.json.JSONObject getOptionLotMaster(String segment) throws Exception {
            String key = segment == null ? "" : segment.toUpperCase(java.util.Locale.ROOT);
            if (!key.matches("NSE_FO|BSE_FO|NSE_COM|MCX_COM|NSE_CM|BSE_CM")) throw new IllegalArgumentException("Unsupported FYERS option segment");
            long now = System.currentTimeMillis();
            org.json.JSONObject cached = optionMasterCache.get(key);
            long cachedAt = optionMasterCacheAt.containsKey(key) ? optionMasterCacheAt.get(key) : 0L;
            if (cached != null && now - cachedAt >= 0 && now - cachedAt < OPTION_MASTER_TTL_MS) return cached;
            java.net.HttpURLConnection c = (java.net.HttpURLConnection)
                new java.net.URL("https://public.fyers.in/sym_details/" + key + "_sym_master.json").openConnection();
            try {
                c.setRequestMethod("GET");
                c.setConnectTimeout(15000);
                c.setReadTimeout(25000);
                c.setRequestProperty("User-Agent", "KHAN-AI-TRADER/2.0");
                c.setRequestProperty("Accept", "application/json");
                int status = c.getResponseCode();
                if (status < 200 || status >= 300) throw new java.io.IOException("FYERS symbol master HTTP " + status);
                StringBuilder body = new StringBuilder();
                try (java.io.BufferedReader reader = new java.io.BufferedReader(
                    new java.io.InputStreamReader(c.getInputStream(), java.nio.charset.StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) body.append(line);
                }
                org.json.JSONObject parsed = new org.json.JSONObject(body.toString());
                optionMasterCache.put(key, parsed);
                optionMasterCacheAt.put(key, now);
                return parsed;
            } finally {
                c.disconnect();
            }
        }

        private String[] optionSegmentsForSymbol(String symbol) {
            if (symbol == null) return new String[0];
            if (symbol.startsWith("NSE:")) return new String[]{"NSE_FO", "NSE_COM"};
            if (symbol.startsWith("BSE:")) return new String[]{"BSE_FO"};
            if (symbol.startsWith("MCX:")) return new String[]{"MCX_COM"};
            return new String[0];
        }

        private org.json.JSONObject findActiveOption(String symbol) throws Exception {
            for (String segment : optionSegmentsForSymbol(symbol)) {
                org.json.JSONObject item = getOptionLotMaster(segment).optJSONObject(symbol);
                if (item != null && item.optInt("tradeStatus", 0) == 1) {
                    String type = item.optString("optType", "").toUpperCase(java.util.Locale.ROOT);
                    if ("CE".equals(type) || "PE".equals(type)) return item;
                }
            }
            return null;
        }

        private long parseFyersExpiry(org.json.JSONObject item) {
            String raw = item == null ? "" : item.optString("expiryDate", "");
            try {
                long value = Long.parseLong(raw.trim());
                return value > 1000000000000L ? value / 1000L : value;
            } catch (Exception ignored) {
                long value = item == null ? 0L : item.optLong("expiryDate", 0L);
                return value > 1000000000000L ? value / 1000L : value;
            }
        }

        private String resolveUnderlyingTicker(String segment, org.json.JSONObject item, java.util.Map<String, String> underlyingByToken) {
            if (item == null) return "";
            String token = item.optString("underFyTok", "");
            String under = item.optString("underSym", "").trim().toUpperCase(java.util.Locale.ROOT);
            if (segment.startsWith("NSE_")) {
                if (under.contains("NIFTY BANK") || under.equals("BANKNIFTY") || under.equals("NIFTYBANK")) return "NSE:NIFTYBANK-INDEX";
                if (under.contains("NIFTY FIN") || under.equals("FINNIFTY")) return "NSE:FINNIFTY-INDEX";
                if (under.contains("NIFTY MID") || under.equals("MIDCPNIFTY")) return "NSE:MIDCPNIFTY-INDEX";
                if (under.contains("NIFTY 50") || under.equals("NIFTY") || under.equals("NIFTY50")) return "NSE:NIFTY50-INDEX";
            }
            if (segment.startsWith("BSE_") && under.contains("BANKEX")) return "BSE:BANKEX-INDEX";
            if (segment.startsWith("BSE_") && under.contains("SENSEX 50")) return "BSE:SENSEX50-INDEX";
            if (segment.startsWith("BSE_") && under.contains("SENSEX")) return "BSE:SENSEX-INDEX";
            String resolved = underlyingByToken == null ? "" : underlyingByToken.get(token);
            if (resolved != null && !resolved.isEmpty()) return resolved;
            if (!under.isEmpty()) {
                if (segment.startsWith("MCX_")) return "MCX:" + under;
                if (segment.startsWith("BSE_")) return "BSE:" + under + "-A";
                if ("NSE_COM".equals(segment)) return "NSE:" + under;
                return "NSE:" + under + "-EQ";
            }
            return "";
        }

        @JavascriptInterface
        public void getOptionLotSize(String symbol, String requestId) {
            new Thread(() -> {
                int lot = 0;
                if (requestId != null && requestId.matches("[A-Za-z0-9_-]{1,50}")) {
                    try {
                        org.json.JSONObject item = findActiveOption(symbol);
                        if (item != null) lot = item.optInt("minLotSize", 0);
                    } catch (Exception error) {
                        android.util.Log.w("KHAN_FYERS", "Option lot-size lookup failed for " + symbol, error);
                    }
                }
                final int result = lot;
                final String safeSymbol = symbol == null ? "" : symbol;
                if (webView != null) webView.post(() -> {
                    if (webView != null && !isFinishing() && !isDestroyed()) webView.evaluateJavascript(
                        "window.onKhanFyersLotSize&&window.onKhanFyersLotSize(" +
                        org.json.JSONObject.quote(requestId == null ? "" : requestId) + "," + result + "," +
                        org.json.JSONObject.quote(safeSymbol) + ")", null);
                });
            }).start();
        }

        @JavascriptInterface
        public void getOptionUniverse(String requestId) {
            if (requestId == null || !requestId.matches("[A-Za-z0-9_-]{1,50}")) return;
            executor.execute(() -> {
                org.json.JSONArray rows = new org.json.JSONArray();
                org.json.JSONArray warnings = new org.json.JSONArray();
                String[] segments = {"NSE_FO", "BSE_FO", "NSE_COM", "MCX_COM"};
                java.util.Map<String, String> underlyingByToken = new java.util.HashMap<>();
                String[] underlyingSegments = {"NSE_CM", "BSE_CM", "NSE_COM", "MCX_COM"};
                for (String underlyingSegment : underlyingSegments) {
                    try {
                        org.json.JSONObject underlyingMaster = getOptionLotMaster(underlyingSegment);
                        java.util.Iterator<String> underlyingKeys = underlyingMaster.keys();
                        while (underlyingKeys.hasNext()) {
                            String ticker = underlyingKeys.next();
                            org.json.JSONObject candidate = underlyingMaster.optJSONObject(ticker);
                            if (candidate == null) continue;
                            String fyToken = candidate.optString("fyToken", "");
                            if (!fyToken.isEmpty() && !underlyingByToken.containsKey(fyToken)) underlyingByToken.put(fyToken, ticker);
                        }
                    } catch (Exception error) {
                        android.util.Log.w("KHAN_FYERS", "Underlying master unavailable: " + underlyingSegment, error);
                        warnings.put(underlyingSegment + " underlying map unavailable");
                    }
                }
                long now = System.currentTimeMillis() / 1000L;
                for (String segment : segments) {
                    try {
                        org.json.JSONObject master = getOptionLotMaster(segment);
                        java.util.Iterator<String> keys = master.keys();
                        while (keys.hasNext()) {
                            String symbol = keys.next();
                            org.json.JSONObject item = master.optJSONObject(symbol);
                            if (item == null || item.optInt("tradeStatus", 0) != 1) continue;
                            String type = item.optString("optType", "").toUpperCase(java.util.Locale.ROOT);
                            if (!"CE".equals(type) && !"PE".equals(type)) continue;
                            long expiry = parseFyersExpiry(item);
                            if (expiry <= now) continue;
                            int lot = item.optInt("minLotSize", 0);
                            double strike = item.optDouble("strikePrice", 0d);
                            if (lot <= 0 || !(strike > 0d)) continue;
                            org.json.JSONObject row = new org.json.JSONObject();
                            row.put("symbol", symbol);
                            row.put("segment", segment);
                            row.put("underlying", item.optString("underSym", ""));
                            row.put("underlyingFytoken", item.optString("underFyTok", ""));
                            row.put("underlyingSymbol", resolveUnderlyingTicker(segment, item, underlyingByToken));
                            row.put("expiry", expiry);
                            row.put("strike", strike);
                            row.put("type", type);
                            row.put("lotSize", lot);
                            row.put("tickSize", item.optDouble("tickSize", 0d));
                            row.put("description", item.optString("symDetails", item.optString("symbolDesc", "")));
                            rows.put(row);
                        }
                    } catch (Exception error) {
                        android.util.Log.w("KHAN_FYERS", "Option master unavailable: " + segment, error);
                        warnings.put(segment + " option master unavailable");
                    }
                }
                org.json.JSONObject response = new org.json.JSONObject();
                try {
                    response.put("s", rows.length() > 0 ? "ok" : "error");
                    response.put("rows", rows);
                    response.put("receivedAt", System.currentTimeMillis());
                    response.put("segments", new org.json.JSONArray(java.util.Arrays.asList(segments)));
                    response.put("warnings", warnings);
                    if (rows.length() == 0) response.put("message", "No active FYERS option contracts could be loaded");
                } catch (Exception ignored) {}
                final String safePayload = response.toString();
                runOnUiThread(() -> {
                    if (webView != null && !isFinishing() && !isDestroyed()) webView.evaluateJavascript(
                        "window.onKhanFyersOptionUniverse&&window.onKhanFyersOptionUniverse(" +
                        JSONObject.quote(requestId) + "," + JSONObject.quote(safePayload) + ")", null);
                });
            });
        }

        @JavascriptInterface
        public void getOptionChain(String symbol, String strikeCount, String expiry, String requestId) {
                if (symbol == null || !symbol.matches("(NSE|BSE|MCX):[A-Z0-9&._-]+") ||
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
                        result = status == 429 ? rateLimitError(connection) : (body.length() > 0 ? body.toString() : "{\"s\":\"error\",\"message\":\"Empty FYERS response\"}");
                    } catch (Exception e) {
                        result = "{\"s\":\"error\",\"message\":\"Option chain request failed\"}";
                    } finally {
                        if (connection != null) connection.disconnect();
                    }
                    sendOptionChainResult(requestId, result);
                });
            }

            @JavascriptInterface
            public void getOptionDepth(String symbol, String requestId) {
                if (symbol == null || !symbol.matches("(NSE:[A-Z0-9&._-]+(-(INDEX|EQ)|CE|PE)|BSE:[A-Z0-9&._-]+(-INDEX|-[A-Z]|CE|PE)|MCX:[A-Z0-9&._-]+(FUT|CE|PE))") ||
                    requestId == null || !requestId.matches("[A-Za-z0-9_-]{1,50}")) {
                    sendOptionDepthResult(requestId, "{\"s\":\"error\",\"message\":\"Invalid depth request\"}");
                    return;
                }
                String token = getSharedPreferences("fyers_private", MODE_PRIVATE).getString("access_token", "");
                if (token.isEmpty()) {
                    sendOptionDepthResult(requestId, "{\"s\":\"error\",\"message\":\"FYERS token not imported\"}");
                    return;
                }
                executor.execute(() -> {
                    HttpURLConnection connection = null;
                    String result;
                    try {
                        String query = "symbol=" + URLEncoder.encode(symbol, "UTF-8") + "&ohlcv_flag=1";
                        URL url = new URL("https://api-t1.fyers.in/data/depth?" + query);
                        connection = (HttpURLConnection) url.openConnection();
                        connection.setRequestMethod("GET");
                        connection.setConnectTimeout(12000);
                        connection.setReadTimeout(15000);
                        connection.setRequestProperty("Authorization", APP_ID + ":" + token);
                        connection.setRequestProperty("Accept", "application/json");
                        connection.setRequestProperty("User-Agent", "KHAN-AI-TRADER/2.0");
                        int status = connection.getResponseCode();
                        InputStream stream = status >= 200 && status < 300 ? connection.getInputStream() : connection.getErrorStream();
                        StringBuilder body = new StringBuilder();
                        if (stream != null) {
                            try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, "UTF-8"))) {
                                String line;
                                while ((line = reader.readLine()) != null) body.append(line);
                            }
                        }
                        if (status < 200 || status >= 300) throw new java.io.IOException("FYERS depth HTTP " + status);
                        JSONObject root = new JSONObject(body.toString());
                        JSONObject data = root.optJSONObject("d");
                        JSONObject quote = data == null ? null : data.optJSONObject(symbol);
                        if (!"ok".equalsIgnoreCase(root.optString("s", "")) || quote == null) throw new java.io.IOException("FYERS depth returned no contract data");
                        JSONArray bids = quote.optJSONArray("bids"), asks = quote.optJSONArray("ask");
                        JSONObject bid = bids != null && bids.length() > 0 ? bids.optJSONObject(0) : null;
                        JSONObject ask = asks != null && asks.length() > 0 ? asks.optJSONObject(0) : null;
                        JSONObject normalized = new JSONObject();
                        normalized.put("s", "ok");
                        normalized.put("symbol", symbol);
                        normalized.put("ltp", quote.optDouble("ltp", 0d));
                        normalized.put("change", quote.optDouble("ch", 0d));
                        normalized.put("changePct", quote.optDouble("chp", 0d));
                        normalized.put("open", quote.optDouble("o", 0d));
                        normalized.put("high", quote.optDouble("h", 0d));
                        normalized.put("low", quote.optDouble("l", 0d));
                        normalized.put("volume", quote.optLong("v", 0L));
                        normalized.put("oi", quote.optDouble("oi", 0d));
                        normalized.put("oiAvailable", quote.optBoolean("oiflag", false));
                        normalized.put("bid", bid == null ? 0d : bid.optDouble("price", 0d));
                        normalized.put("ask", ask == null ? 0d : ask.optDouble("price", 0d));
                        normalized.put("receivedAt", System.currentTimeMillis());
                        result = normalized.toString();
                    } catch (Exception error) {
                        android.util.Log.w("KHAN_FYERS", "Option depth failed for " + symbol, error);
                        int httpCode = 0; try { httpCode = connection == null ? 0 : connection.getResponseCode(); } catch (Exception ignored) { }
                        result = httpCode == 429 ? rateLimitError(connection) : "{\"s\":\"error\",\"message\":\"FYERS market depth unavailable for this option\"}";
                    } finally {
                        if (connection != null) connection.disconnect();
                    }
                    sendOptionDepthResult(requestId, result);
                });
            }

            private void sendOptionDepthResult(String requestId, String result) {
                if (requestId == null || !requestId.matches("[A-Za-z0-9_-]{1,50}")) return;
                String safeResult = JSONObject.quote(result);
                runOnUiThread(() -> {
                    if (webView != null && !isFinishing() && !isDestroyed()) webView.evaluateJavascript(
                        "window.onKhanFyersOptionDepth&&window.onKhanFyersOptionDepth(" +
                        JSONObject.quote(requestId) + "," + safeResult + ")", null);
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


    // SAFETY HOTFIX: keep the SDK WebSocket disabled until its Android runtime
    // crash is reproduced and fixed against device logcat. FYERS REST quote requests
    // remain enabled and are refreshed by the existing 5-second UI poll.
    private synchronized void startFyersDataSocket() {
        fyersStreamStarting = false;
        notifyPage("disconnected", "FYERS Data WebSocket is disabled for stability; verified live quotes use FYERS REST snapshots.");
        android.util.Log.w("KHAN_FYERS", "Data WebSocket intentionally disabled by stability hotfix; REST quotes remain active.");
    }

    @Override
    public void OnOpen(String status) {
        fyersReconnectAttempts = 0;
        fyersReconnectPending = false;
        FyersSocket socket = fyersDataSocket;
        if (socket == null) {
            notifyPage("error", "FYERS socket opened without an active connection.");
            return;
        }
        try {
            socketSubscribe(socket);
            notifyPage("success", "FYERS live Data Socket connected; subscribing to selected symbols.");
        } catch (Throwable error) {
            android.util.Log.e("KHAN_FYERS", "FYERS subscribe failed", error);
            scheduleFyersReconnect(socket);
        }
    }

    @Override
    public void OnScrips(JSONObject scrips) {
        forwardFyersTick(scrips);
    }

    @Override
    public void OnIndex(JSONObject index) {
        forwardFyersTick(index);
    }

    @Override
    public void OnDepth(JSONObject depths) {
        forwardFyersTick(depths);
    }

    @Override
    public void OnMessage(JSONObject message) {
        if (message != null) forwardFyersTick(message);
    }

    @Override
    public void OnError(JSONObject error) {
        android.util.Log.e("KHAN_FYERS", "FYERS Data Socket error: " + String.valueOf(error));
        scheduleFyersReconnect(fyersDataSocket);
    }

    @Override
    public void OnClose(String status) {
        if (fyersIntentionallyClosedSocket != null) {
            fyersIntentionallyClosedSocket = null;
            return;
        }
        android.util.Log.w("KHAN_FYERS", "FYERS Data Socket closed: " + status);
        scheduleFyersReconnect(fyersDataSocket);
    }

    @Override
    public void OnOrder(JSONObject orders) {
        // This app is paper-only; no broker order stream is consumed.
    }

    @Override
    public void OnTrade(JSONObject trades) {
        // This app is paper-only; no broker trade stream is consumed.
    }

    @Override
    public void OnPosition(JSONObject positions) {
        // This app is paper-only; no broker position stream is consumed.
    }

    private void scheduleFyersReconnect(FyersSocket failedSocket) {
        if (isFinishing() || isDestroyed() || fyersReconnectPending) return;
        fyersReconnectPending = true;
        fyersStreamStarting = false;
        if (failedSocket != null) {
            fyersIntentionallyClosedSocket = failedSocket;
            try { failedSocket.CloseHSM(); } catch (Exception ignored) {}
            if (fyersDataSocket == failedSocket) fyersDataSocket = null;
        }
        if (fyersReconnectAttempts >= FYERS_MAX_RECONNECT_ATTEMPTS) {
            fyersReconnectPending = false;
            notifyPage("error", "FYERS reconnect limit reached. Re-import today's access token and retry.");
            return;
        }
        int attempt = ++fyersReconnectAttempts;
        long delayMs = Math.min(30000L, 2000L * (1L << Math.min(attempt - 1, 4)));
        fyersReconnectHandler.removeCallbacksAndMessages(null);
        fyersReconnectHandler.postDelayed(() -> {
            String token = getSharedPreferences("fyers_private", MODE_PRIVATE).getString("access_token", "");
            fyersReconnectPending = false;
            if (token == null || token.isEmpty() || isFinishing() || isDestroyed()) return;
            FyersSocket oldSocket = fyersDataSocket;
            fyersDataSocket = null;
            if (oldSocket != null) {
                fyersIntentionallyClosedSocket = oldSocket;
                try { oldSocket.CloseHSM(); } catch (Exception ignored) {}
            }
            notifyPage("connecting", "Reconnecting FYERS Data Socket (" + attempt + "/" + FYERS_MAX_RECONNECT_ATTEMPTS + ")");
            startFyersDataSocket();
        }, delayMs);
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
        FyersSocket socket = fyersDataSocket;
        fyersDataSocket = null;
        fyersStreamStarting = false;
        if (socket != null) {
            fyersIntentionallyClosedSocket = socket;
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
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleFyersAuthIntent(intent);
    }

    // Receives the one-time OAuth handoff from the configured FYERS auth Worker.
    // The Worker must redirect to khanaitrader://fyers-auth?access_token=...
    private void handleFyersAuthIntent(Intent intent) {
        if (intent == null || intent.getData() == null) return;
        Uri callback = intent.getData();
        if (!"khanaitrader".equals(callback.getScheme()) ||
            !"fyers-auth".equals(callback.getHost())) return;

        String error = callback.getQueryParameter("error");
        if (error != null && !error.isEmpty()) {
            notifyPage("error", "FYERS login failed: " + error);
            return;
        }

        String token = callback.getQueryParameter("access_token");
        if (token == null || token.isEmpty()) token = callback.getQueryParameter("accessToken");
        if (token == null || token.isEmpty()) token = callback.getQueryParameter("token");
        if ((token == null || token.isEmpty()) && callback.getFragment() != null) {
            Uri fragment = Uri.parse("https://callback.invalid/?" + callback.getFragment());
            token = fragment.getQueryParameter("access_token");
            if (token == null || token.isEmpty()) token = fragment.getQueryParameter("token");
        }

        if (token == null) token = "";
        token = token.trim();
        if (token.length() < 20 || token.length() > 8192 ||
            token.matches(".*\\s+.*") || token.contains(":") ||
            token.contains("=") || token.startsWith("{")) {
            notifyPage("error", "FYERS returned no valid access token. Re-run today's FYERS login.");
            return;
        }

        getSharedPreferences("fyers_private", MODE_PRIVATE)
            .edit().putString("access_token", token).apply();
        fyersReconnectHandler.removeCallbacksAndMessages(null);
        fyersReconnectAttempts = 0;
        fyersReconnectPending = false;
        stopFyersDataSocket();
        notifyPage("success", "FYERS login completed. Starting live market feed…");
        if (webView != null) webView.post(() -> {
            if (webView != null) webView.evaluateJavascript(
                "window.onKhanFyersToken&&window.onKhanFyersToken('success','FYERS login completed. Connecting live data…');",
                null
            );
        });
        startFyersDataSocket();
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

                notifyPage("success", "FYERS token imported. Reconnecting with the new token…");
                webView.post(() -> webView.evaluateJavascript(
                    "window.onKhanFyersToken&&window.onKhanFyersToken('success','FYERS token imported. Reconnecting with the new token…');", null));
                fyersReconnectHandler.removeCallbacksAndMessages(null);
                fyersReconnectAttempts = 0;
                fyersReconnectPending = false;
                stopFyersDataSocket();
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


    private class AppUpdateBridge {
        @JavascriptInterface public void checkForUpdate() {
            executor.execute(() -> {
                HttpURLConnection connection = null;
                try {
                    URL url = new URL("https://api.github.com/repos/khansufiyan693-eng/Ailgo-/releases?per_page=100");
                    connection = (HttpURLConnection) url.openConnection();
                    connection.setConnectTimeout(12000); connection.setReadTimeout(12000);
                    connection.setRequestProperty("Accept", "application/vnd.github+json");
                    connection.setRequestProperty("User-Agent", "KHAN-AI-TRADER-Updater");
                    int code = connection.getResponseCode();
                    if (code != 200) throw new Exception("Update server HTTP " + code);
                    StringBuilder body = new StringBuilder();
                    try (BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream()))) {
                        String line; while ((line = reader.readLine()) != null) body.append(line);
                    }
                    JSONArray releases = new JSONArray(body.toString());
                    JSONObject release = null;
                    String tag = "";
                    int latestCode = -1;
                    java.util.regex.Pattern versionPattern = java.util.regex.Pattern.compile("^app-v(\\d+)$");
                    for (int i = 0; i < releases.length(); i++) {
                        JSONObject candidate = releases.optJSONObject(i);
                        if (candidate == null || candidate.optBoolean("draft", false) || candidate.optBoolean("prerelease", false)) continue;
                        String candidateTag = candidate.optString("tag_name", "");
                        java.util.regex.Matcher candidateMatcher = versionPattern.matcher(candidateTag);
                        if (!candidateMatcher.matches()) continue;
                        int candidateCode = Integer.parseInt(candidateMatcher.group(1));
                        if (candidateCode > latestCode) {
                            latestCode = candidateCode;
                            tag = candidateTag;
                            release = candidate;
                        }
                    }
                    if (release == null) throw new Exception("No published app-vN APK release found");
                    JSONArray assets = release.optJSONArray("assets"); String apkUrl = "";
                    if (assets != null) for (int i=0;i<assets.length();i++) {
                        JSONObject asset=assets.optJSONObject(i);
                        if(asset!=null && asset.optString("name","").toLowerCase().endsWith(".apk")) {
                            apkUrl=asset.optString("browser_download_url",""); break;
                        }
                    }
                    if(apkUrl.isEmpty() || !apkUrl.startsWith("https://github.com/")) throw new Exception("APK release asset missing");
                    JSONObject out=new JSONObject();
                    out.put("ok",true); out.put("installedVersionCode",BuildConfig.VERSION_CODE);
                    out.put("installedVersionName",BuildConfig.VERSION_NAME); out.put("latestVersionCode",latestCode);
                    out.put("latestVersionName",tag); out.put("updateAvailable",latestCode>BuildConfig.VERSION_CODE);
                    out.put("apkUrl",apkUrl); out.put("releaseUrl",release.optString("html_url",""));
                    notifyUpdateCallback("onKhanUpdateCheck",out.toString());
                } catch(Exception e) {
                    JSONObject out=new JSONObject();
                    try { out.put("ok",false); out.put("error",e.getMessage()==null?"Update check failed":e.getMessage()); } catch(Exception ignored) {}
                    notifyUpdateCallback("onKhanUpdateCheck",out.toString());
                } finally { if(connection!=null) connection.disconnect(); }
            });
        }
        @JavascriptInterface public void downloadAndInstall(String apkUrl) {
            runOnUiThread(() -> {
                try {
                    if(apkUrl==null || !apkUrl.startsWith("https://github.com/") || !apkUrl.endsWith(".apk"))
                        throw new IllegalArgumentException("Untrusted APK URL");
                    DownloadManager.Request request=new DownloadManager.Request(Uri.parse(apkUrl));
                    request.setTitle("KHAN AI TRADER Update"); request.setDescription("Downloading latest app version");
                    request.setMimeType("application/vnd.android.package-archive");
                    request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                    request.setAllowedOverMetered(true);
                    request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS,"KHAN-AI-TRADER-update.apk");
                    pendingAppUpdateDownload=appUpdateDownloadManager.enqueue(request);
                    getSharedPreferences("app_update",MODE_PRIVATE).edit().putLong("pending_download",pendingAppUpdateDownload).apply();
                    notifyUpdateCallback("onKhanUpdateDownload","{\"status\":\"downloading\"}");
                } catch(Exception e) {
                    JSONObject out=new JSONObject(); try{out.put("status","error");out.put("error",e.getMessage());}catch(Exception ignored){}
                    notifyUpdateCallback("onKhanUpdateDownload",out.toString());
                }
            });
        }
    }

    private void notifyUpdateCallback(String callback,String payload) {
        if(webView==null)return; String safe=JSONObject.quote(payload);
        webView.post(()->{if(webView!=null)webView.evaluateJavascript("if(window."+callback+")window."+callback+"("+safe+");",null);});
    }

    private void installDownloadedUpdate() {
        if(pendingAppUpdateDownload<0 || appUpdateDownloadManager==null)return;
        Uri apkUri=appUpdateDownloadManager.getUriForDownloadedFile(pendingAppUpdateDownload);
        if(apkUri==null){notifyUpdateCallback("onKhanUpdateDownload","{\"status\":\"error\",\"error\":\"APK download failed\"}");return;}
        if(Build.VERSION.SDK_INT>=26 && !getPackageManager().canRequestPackageInstalls()) {
            getSharedPreferences("app_update",MODE_PRIVATE).edit().putLong("pending_download",pendingAppUpdateDownload).apply();
            Intent settings=new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName()));
            settings.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(settings);
            notifyUpdateCallback("onKhanUpdateDownload","{\"status\":\"permission_required\"}"); return;
        }
        Intent install=new Intent(Intent.ACTION_VIEW);
        install.setDataAndType(apkUri,"application/vnd.android.package-archive");
        install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(install);
            getSharedPreferences("app_update",MODE_PRIVATE).edit().remove("pending_download").apply();
            notifyUpdateCallback("onKhanUpdateDownload","{\"status\":\"installer_opened\"}");
        } catch(Exception e) { notifyUpdateCallback("onKhanUpdateDownload","{\"status\":\"error\",\"error\":\"Could not open Android installer\"}"); }
    }

    @Override protected void onResume() {
        super.onResume();
        if(appUpdateDownloadManager!=null) {
            long saved=getSharedPreferences("app_update",MODE_PRIVATE).getLong("pending_download",-1L);
            if(saved>=0) {
                pendingAppUpdateDownload=saved;
                try( android.database.Cursor cursor=appUpdateDownloadManager.query(new DownloadManager.Query().setFilterById(saved)) ) {
                    if(cursor!=null && cursor.moveToFirst()
                        && cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))==DownloadManager.STATUS_SUCCESSFUL
                        && (Build.VERSION.SDK_INT < 26 || getPackageManager().canRequestPackageInstalls()))
                        installDownloadedUpdate();
                } catch(Exception ignored) {}
            }
        }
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
        fyersReconnectHandler.removeCallbacksAndMessages(null);
        if(appUpdateReceiverRegistered){try{unregisterReceiver(appUpdateReceiver);}catch(Exception ignored){}appUpdateReceiverRegistered=false;}
        stopFyersDataSocket();
        if (webView != null) {
            webView.stopLoading();
            webView.removeJavascriptInterface("KHAN_FYERS");
            webView.removeJavascriptInterface("KHAN_AUTH");
            webView.removeJavascriptInterface("KHAN_UPDATE");
            webView.destroy();
            webView = null;
        }
        executor.shutdownNow();
        fyersRestExecutor.shutdownNow();
        fyersSocketExecutor.shutdownNow();
        super.onDestroy();
    }
}
