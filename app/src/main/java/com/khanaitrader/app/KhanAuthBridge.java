package com.khanaitrader.app;

import android.app.Activity;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import com.google.firebase.FirebaseException;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.PhoneAuthCredential;
import com.google.firebase.auth.PhoneAuthOptions;
import com.google.firebase.auth.PhoneAuthProvider;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;

import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

public final class KhanAuthBridge {
    private final Activity activity;
    private final WebView webView;
    private final FirebaseAuth auth;
    private String verificationId;

    public KhanAuthBridge(Activity activity, WebView webView) {
        this.activity = activity;
        this.webView = webView;
        this.auth = FirebaseAuth.getInstance();
    }

    @JavascriptInterface
    public String getUid() {
        FirebaseUser user = auth.getCurrentUser();
        return user == null ? "" : user.getUid();
    }

    @JavascriptInterface
    public void sendOtp(String phoneNumber) {
        if (phoneNumber == null || !phoneNumber.matches("^\\+[1-9][0-9]{7,14}$")) {
            callback("window.khanAuthError(" + JSONObject.quote("Enter a valid phone number with country code.") + ")");
            return;
        }
        PhoneAuthOptions options = PhoneAuthOptions.newBuilder(auth)
            .setPhoneNumber(phoneNumber)
            .setTimeout(60L, TimeUnit.SECONDS)
            .setActivity(activity)
            .setCallbacks(new PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
                @Override
                public void onVerificationCompleted(PhoneAuthCredential credential) {
                    signIn(credential);
                }

                @Override
                public void onVerificationFailed(FirebaseException e) {
                    String message = e.getMessage() == null ? "Phone verification failed." : e.getMessage();
                    callback("window.khanAuthError(" + JSONObject.quote(message) + ")");
                }

                @Override
                public void onCodeSent(String id, PhoneAuthProvider.ForceResendingToken token) {
                    verificationId = id;
                    callback("window.khanAuthOtpSent&&window.khanAuthOtpSent()");
                }
            }).build();
        PhoneAuthProvider.verifyPhoneNumber(options);
    }

    @JavascriptInterface
    public void verifyOtp(String code) {
        if (verificationId == null || code == null || !code.matches("^[0-9]{6}$")) {
            callback("window.khanAuthError(" + JSONObject.quote("Request an OTP and enter its 6 digits.") + ")");
            return;
        }
        signIn(PhoneAuthProvider.getCredential(verificationId, code));
    }

    private void signIn(PhoneAuthCredential credential) {
        auth.signInWithCredential(credential).addOnCompleteListener(activity, task -> {
            if (task.isSuccessful() && auth.getCurrentUser() != null) {
                FirebaseUser user = auth.getCurrentUser();
                callback("window.khanAuthSignedIn&&window.khanAuthSignedIn(" +
                    JSONObject.quote(user.getUid()) + "," +
                    JSONObject.quote(user.getPhoneNumber() == null ? "" : user.getPhoneNumber()) + ")");
            } else {
                String message = task.getException() == null ? "OTP verification failed." :
                    task.getException().getMessage();
                callback("window.khanAuthError(" + JSONObject.quote(message == null ? "OTP verification failed." : message) + ")");
            }
        });
    }

    @JavascriptInterface
    public void loadCloudState() {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            callback("window.khanAuthError(" + JSONObject.quote("Please sign in first.") + ")");
            return;
        }
        FirebaseFirestore.getInstance().collection("users").document(user.getUid())
            .collection("appState").document("main").get()
            .addOnSuccessListener(doc -> {
                if (!doc.exists()) {
                    callback("window.khanCloudStateMissing&&window.khanCloudStateMissing()");
                    return;
                }
                String payload = doc.getString("payload");
                if (payload == null) {
                    callback("window.khanCloudSaveError&&window.khanCloudSaveError(" +
                        JSONObject.quote("Cloud backup is empty.") + ")");
                    return;
                }
                callback("window.khanCloudStateLoaded&&window.khanCloudStateLoaded(" +
                    JSONObject.quote(payload) + ")");
            })
            .addOnFailureListener(e -> callback("window.khanCloudSaveError&&window.khanCloudSaveError(" +
                JSONObject.quote(e.getMessage() == null ? "Could not load cloud backup." : e.getMessage()) + ")"));
    }

    @JavascriptInterface
    public void saveCloudState(String payload) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) return;
        if (payload == null || payload.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 850000) {
            callback("window.khanCloudSaveError&&window.khanCloudSaveError(" +
                JSONObject.quote("Backup is too large for one Firestore document.") + ")");
            return;
        }
        Map<String, Object> data = new HashMap<>();
        data.put("payload", payload);
        data.put("updatedAt", FieldValue.serverTimestamp());
        FirebaseFirestore.getInstance().collection("users").document(user.getUid())
            .collection("appState").document("main").set(data)
            .addOnFailureListener(e -> callback("window.khanCloudSaveError&&window.khanCloudSaveError(" +
                JSONObject.quote(e.getMessage() == null ? "Cloud backup failed." : e.getMessage()) + ")"));
    }

    @JavascriptInterface
    public void signOut(String payload) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            callback("window.khanAuthSignedOut&&window.khanAuthSignedOut()");
            return;
        }
        Map<String, Object> data = new HashMap<>();
        data.put("payload", payload == null ? "{}" : payload);
        data.put("updatedAt", FieldValue.serverTimestamp());
        FirebaseFirestore.getInstance().collection("users").document(user.getUid())
            .collection("appState").document("main").set(data)
            .addOnSuccessListener(unused -> {
                auth.signOut();
                callback("window.khanAuthSignedOut&&window.khanAuthSignedOut()");
            })
            .addOnFailureListener(e -> callback("window.khanAuthError(" +
                JSONObject.quote(e.getMessage() == null ? "Could not save before sign out." : e.getMessage()) + ")"));
    }

    private void callback(String javascript) {
        activity.runOnUiThread(() -> {
            if (webView != null) webView.evaluateJavascript(javascript, null);
        });
    }
}