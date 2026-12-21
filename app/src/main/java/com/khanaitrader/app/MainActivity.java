package com.khanaitrader.app;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.view.Window;
import android.view.View;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.TextView;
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
    private TextView touchDiag;
    private volatile String nativeTouchStatus = "NATIVE TOUCH: waiting";
    private volatile String webEventStatus = "WEB EVENT: waiting";
    private static final int PICK_TOKEN_FILE = 721;
    private static final String APP_ID = "L687OPYY22-100";
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private volatile FyersSocket fyersDataSocket;
    private volatile boolean fyersStreamStarting = false;

    private static final List<String> FYERS_STREAM_SYMBOLS = Arrays.asList(
        "NSE:NIFTY50-INDEX", "NSE:NIFTYBANK-INDEX",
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
        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        settings.setAllowFileAccessFromFileURLs(true);
        settings.setAllowUniversalAccessFromFileURLs(true);

        webView.setClickable(true);
        webView.setFocusable(true);
        webView.setFocusableInTouchMode(true);
        webView.setVerticalScrollBarEnabled(true);
        webView.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        webView.setOnTouchListener((view, event) -> {
            int action = event.getActionMasked();
            float density = getResources().getDisplayMetrics().density;
            if (action == android.view.MotionEvent.ACTION_DOWN) {
                nativeTouchStatus = "NATIVE TOUCH: YES  x=" + Math.round(event.getX()) + " y=" + Math.round(event.getY());
                android.util.Log.e("KHAN_TOUCH_DIAG", nativeTouchStatus);
                updateTouchDiagnostic();
            } else if (action == android.view.MotionEvent.ACTION_UP) {
                final float x = event.getX() / density;
                final float y = event.getY() / density;
                final String js = "(function(){var x=" + x + ",y=" + y + ";var t=document.elementFromPoint(x,y);if(!t)return;var p={bubbles:true,cancelable:true,view:window,clientX:x,clientY:y,button:0,buttons:1};try{t.dispatchEvent(new PointerEvent('pointerdown',Object.assign({pointerId:1,pointerType:'touch',isPrimary:true},p)));t.dispatchEvent(new PointerEvent('pointerup',Object.assign({pointerId:1,pointerType:'touch',isPrimary:true,buttons:0},p)));}catch(e){}t.dispatchEvent(new MouseEvent('mousedown',p));t.dispatchEvent(new MouseEvent('mouseup',Object.assign({},p,{buttons:0})));t.dispatchEvent(new MouseEvent('click',Object.assign({},p,{buttons:0})));try{KHAN_TOUCH_DIAG.onWebEvent('SYNTHETIC CLICK '+t.tagName+'.'+String(t.className||'').slice(0,35));}catch(e){}})();";
                webView.evaluateJavascript(js, value -> {
                    webEventStatus = "JS RESULT: " + (value == null ? "null" : value);
                    updateTouchDiagnostic();
                });
            }
            return false;
        });

        webView.addJavascriptInterface(new FyersBridge(), "KHAN_FYERS");
        webView.addJavascriptInterface(new TouchDiagnosticBridge(), "KHAN_TOUCH_DIAG");
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                webEventStatus = "PAGE FINISHED: " + url;
                updateTouchDiagnostic();
                view.evaluateJavascript("(function(){['pointerdown','touchstart','click'].forEach(function(n){document.addEventListener(n,function(e){try{KHAN_TOUCH_DIAG.onWebEvent(n+' '+e.target.tagName+'.'+String(e.target.className||'').toString().slice(0,55))}catch(x){}},true)});window.addEventListener('scroll',function(){try{KHAN_TOUCH_DIAG.onWebEvent('SCROLL y='+Math.round(window.scrollY))}catch(x){}},true)})()", null);
            }
            @Override
            public void onReceivedError(WebView view, android.webkit.WebResourceRequest request, android.webkit.WebResourceError error) {
                if (request.isForMainFrame()) {
                    webEventStatus = "PAGE ERROR: " + error.getErrorCode();
                    updateTouchDiagnostic();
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
                android.util.Log.e("KHAN_WEBVIEW", message.message() + " @ " +
                    message.sourceId() + ":" + message.lineNumber());
                return true;
            }
        });

        FrameLayout appRoot = new FrameLayout(this);
        appRoot.addView(webView, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ));
        touchDiag = new TextView(this);
        touchDiag.setTextColor(android.graphics.Color.WHITE);
        touchDiag.setTextSize(11);
        touchDiag.setTypeface(android.graphics.Typeface.MONOSPACE);
        touchDiag.setBackgroundColor(android.graphics.Color.rgb(17, 24, 39));
        touchDiag.setPadding(dp(10), dp(8), dp(10), dp(8));
        touchDiag.setText("KHAN TOUCH DIAGNOSTICS\nNATIVE TOUCH: waiting\nWEB EVENT: waiting");
        FrameLayout.LayoutParams diagParams = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        );
        diagParams.setMargins(dp(6), 0, dp(6), dp(6));
        appRoot.addView(touchDiag, diagParams);
        setContentView(appRoot);
        webView.loadUrl("file:///android_asset/index.html");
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

    private class FyersBridge {
        @JavascriptInterface
        public void startLiveStream() {
            MainActivity.this.startFyersDataSocket();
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
                    if (!symbol.matches("NSE:[A-Z0-9&._-]+-EQ")) continue;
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
        public boolean hasToken() {
            return getSharedPreferences("fyers_private", MODE_PRIVATE)
                .contains("access_token");
        }

        @JavascriptInterface
        public void importToken() {
            runOnUiThread(() -> {
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("text/plain");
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

            executor.execute(() -> {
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
            new Thread(() -> {
                int lot = 0;
                try {
                    java.net.HttpURLConnection c = (java.net.HttpURLConnection)
                        new java.net.URL("https://public.fyers.in/sym_details/NSE_FO_sym_master.json").openConnection();
                    c.setRequestMethod("GET");
                    c.setConnectTimeout(15000);
                    c.setReadTimeout(20000);
                    StringBuilder body = new StringBuilder();
                    try (java.io.BufferedReader r = new java.io.BufferedReader(
                        new java.io.InputStreamReader(c.getInputStream(), java.nio.charset.StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = r.readLine()) != null) body.append(line);
                    }
                    c.disconnect();
                    org.json.JSONObject root = new org.json.JSONObject(body.toString());
                    org.json.JSONObject item = root.optJSONObject(symbol);
                    if (item != null) lot = item.optInt("minLotSize", 0);
                } catch (Exception ignored) {}
                final int result = lot;
                webView.post(() -> webView.evaluateJavascript(
                    "window.onKhanFyersLotSize&&window.onKhanFyersLotSize(" +
                    org.json.JSONObject.quote(requestId) + "," + result + "," +
                    org.json.JSONObject.quote(symbol) + ")", null));
            }).start();
        }

public void getOptionChain(String symbol, String strikeCount, String expiry, String requestId) {
                if (symbol == null || !symbol.matches("NSE:NIFTY50-INDEX") ||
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


    private synchronized void startFyersDataSocket() {
        if (fyersStreamStarting || fyersDataSocket != null) return;

        String token = getSharedPreferences("fyers_private", MODE_PRIVATE)
            .getString("access_token", "");
        if (token == null || token.isEmpty()) {
            notifyPage("error", "FYERS token required for live stream");
            return;
        }

        fyersStreamStarting = true;
        executor.execute(() -> {
            try {
                FyersClass fyers = FyersClass.getInstance();
                fyers.clientId = APP_ID;
                fyers.accessToken = token;

                FyersSocket socket = new FyersSocket(3);
                socket.webSocketDelegate = new FyersSocketDelegate() {
                    @Override public void OnOpen(String message) {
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
                        notifyPage("error", "FYERS Data Socket error");
                    }
                    @Override public void OnClose(String message) {
                        fyersDataSocket = null;
                        fyersStreamStarting = false;
                        notifyPage("disconnected", "FYERS Data Socket disconnected; REST fallback active");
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
                notifyPage("error", "FYERS Data Socket could not start");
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
                if (token.length() < 20 || token.length() > 8192 ||
                    token.contains(" ") || token.contains("\n")) {
                    notifyPage("error", "Invalid token file");
                    return;
                }

                getSharedPreferences("fyers_private", MODE_PRIVATE)
                    .edit().putString("access_token", token).apply();

                notifyPage("success", "FYERS token imported securely");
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

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void updateTouchDiagnostic() {
        runOnUiThread(() -> {
            if (touchDiag != null) {
                touchDiag.setText("KHAN TOUCH DIAGNOSTICS\n" + nativeTouchStatus + "\n" + webEventStatus);
            }
        });
    }

    private class TouchDiagnosticBridge {
        @JavascriptInterface
        public void onWebEvent(String event) {
            webEventStatus = "WEB EVENT: " + event;
            updateTouchDiagnostic();
        }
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
            webView.destroy();
            webView = null;
        }
        executor.shutdownNow();
        super.onDestroy();
    }
}
