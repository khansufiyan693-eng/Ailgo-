package com.khanaitrader.app;

import android.app.Activity;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.os.Handler;
import android.os.Looper;

import com.google.firebase.FirebaseException;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.PhoneAuthCredential;
import com.google.firebase.auth.PhoneAuthOptions;
import com.google.firebase.auth.PhoneAuthProvider;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.WriteBatch;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public final class KhanAuthBridge {
    private final Activity activity;
    private final WebView webView;
    private final FirebaseAuth auth;
    private String verificationId;
    // Serialize full-state snapshots so overlapping saves cannot interleave Firestore chunks.
    private Task<Void> cloudWriteQueue = Tasks.forResult(null);

    private synchronized Task<Void> enqueueCloudSnapshot(String uid, String payload) {
        Task<Void> next = cloudWriteQueue.continueWithTask(ignored -> writeCloudSnapshot(uid, payload));
        // Keep the queue usable after a failed write; the returned task still reports that failure.
        cloudWriteQueue = next.continueWith(ignored -> null);
        return next;
    }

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
        // Firebase Tasks should complete promptly. Bound the UI wait so a stalled
        // network/auth request can never leave VERIFY OTP disabled indefinitely.
        AtomicBoolean completed = new AtomicBoolean(false);
        Handler mainHandler = new Handler(Looper.getMainLooper());
        Runnable timeout = () -> {
            if (!completed.compareAndSet(false, true)) return;
            callback("window.khanAuthError(" + JSONObject.quote(
                "Firebase phone sign-in timed out. Check internet, then request a fresh OTP and try again."
            ) + ")");
        };
        mainHandler.postDelayed(timeout, 30000);
        auth.signInWithCredential(credential).addOnCompleteListener(activity, task -> {
            if (!completed.compareAndSet(false, true)) return;
            mainHandler.removeCallbacks(timeout);
            if (task.isSuccessful() && auth.getCurrentUser() != null) {
                FirebaseUser user = auth.getCurrentUser();
                verificationId = null;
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

        // Never leave the WebView on an endless PLEASE WAIT screen when the
        // device is offline, Firestore is unreachable, or a read is stalled.
        AtomicBoolean completed = new AtomicBoolean(false);
        Handler mainHandler = new Handler(Looper.getMainLooper());
        Runnable timeout = () -> finishCloudLoad(completed, null,
            "window.khanCloudLoadError&&window.khanCloudLoadError(" +
            JSONObject.quote("Cloud account load timed out. Check your internet connection and Firestore rules, then tap RETRY CLOUD ACCOUNT LOAD.") + ")");
        mainHandler.postDelayed(timeout, 20000);

        FirebaseFirestore db = FirebaseFirestore.getInstance();
        com.google.firebase.firestore.DocumentReference root = db.collection("users")
            .document(user.getUid()).collection("appState").document("main");
        root.get().addOnSuccessListener(doc -> {
            if (!doc.exists()) {
                finishCloudLoad(completed, timeout,
                    "window.khanCloudStateMissing&&window.khanCloudStateMissing()");
                return;
            }
            // Read older single-document backups for backward compatibility.
            String legacyPayload = doc.getString("payload");
            if (legacyPayload != null) {
                finishCloudLoad(completed, timeout,
                    "window.khanCloudStateLoaded&&window.khanCloudStateLoaded(" +
                    JSONObject.quote(legacyPayload) + ")");
                return;
            }
            Long chunkCount = doc.getLong("chunks");
            if (chunkCount == null || chunkCount < 1 || chunkCount > 450) {
                finishCloudLoad(completed, timeout,
                    "window.khanCloudLoadError&&window.khanCloudLoadError(" +
                    JSONObject.quote("Cloud backup index is invalid.") + ")");
                return;
            }
            List<Task<DocumentSnapshot>> reads = new ArrayList<>();
            for (int i = 0; i < chunkCount; i++) {
                String partId = String.format(java.util.Locale.US, "%05d", i);
                reads.add(root.collection("chunks").document(partId).get());
            }
            Tasks.whenAllSuccess(reads).addOnSuccessListener(parts -> {
                StringBuilder payload = new StringBuilder();
                for (Object part : parts) {
                    if (!(part instanceof DocumentSnapshot)) {
                        finishCloudLoad(completed, timeout,
                            "window.khanCloudLoadError&&window.khanCloudLoadError(" +
                            JSONObject.quote("A cloud backup part is missing.") + ")");
                        return;
                    }
                    String value = ((DocumentSnapshot) part).getString("data");
                    if (value == null) {
                        finishCloudLoad(completed, timeout,
                            "window.khanCloudLoadError&&window.khanCloudLoadError(" +
                            JSONObject.quote("A cloud backup part is empty.") + ")");
                        return;
                    }
                    payload.append(value);
                }
                finishCloudLoad(completed, timeout,
                    "window.khanCloudStateLoaded&&window.khanCloudStateLoaded(" +
                    JSONObject.quote(payload.toString()) + ")");
            }).addOnFailureListener(e -> finishCloudLoad(completed, timeout,
                "window.khanCloudLoadError&&window.khanCloudLoadError(" +
                JSONObject.quote(e.getMessage() == null ? "Could not read cloud backup parts." : e.getMessage()) + ")"));
        }).addOnFailureListener(e -> finishCloudLoad(completed, timeout,
            "window.khanCloudLoadError&&window.khanCloudLoadError(" +
            JSONObject.quote(e.getMessage() == null ? "Could not load cloud backup." : e.getMessage()) + ")"));
    }

    private void finishCloudLoad(AtomicBoolean completed, Runnable timeout, String javascript) {
        if (!completed.compareAndSet(false, true)) return;
        if (timeout != null) new Handler(Looper.getMainLooper()).removeCallbacks(timeout);
        callback(javascript);
    }

    private Task<Void> writeCloudSnapshot(String uid, String payload) {
        FirebaseFirestore db = FirebaseFirestore.getInstance();
        com.google.firebase.firestore.DocumentReference root = db.collection("users")
            .document(uid).collection("appState").document("main");
        // Keep each Firestore write batch comfortably below the 10 MiB request limit.
        // 50k UTF-16 chars is at most about 150 KiB in UTF-8; 40 chunks stay below 6 MiB.
        final int chunkSize = 50000;
        List<String> chunks = new ArrayList<>();
        for (int from = 0; from < payload.length();) {
            int to = Math.min(payload.length(), from + chunkSize);
            // Never split a UTF-16 surrogate pair across Firestore documents.
            if (to < payload.length() && to > from &&
                Character.isHighSurrogate(payload.charAt(to - 1)) &&
                Character.isLowSurrogate(payload.charAt(to))) {
                to--;
            }
            chunks.add(payload.substring(from, to));
            from = to;
        }
        if (chunks.isEmpty()) chunks.add("{}");
        int count = chunks.size();
        if (count > 450) {
            throw new IllegalArgumentException("Backup is too large to store safely.");
        }
        Task<Void> chain = Tasks.forResult(null);
        final int writesPerBatch = 40;
        for (int from = 0; from < count; from += writesPerBatch) {
            WriteBatch chunkBatch = db.batch();
            int to = Math.min(count, from + writesPerBatch);
            for (int i = from; i < to; i++) {
                Map<String, Object> part = new HashMap<>();
                part.put("data", chunks.get(i));
                String partId = String.format(java.util.Locale.US, "%05d", i);
                chunkBatch.set(root.collection("chunks").document(partId), part);
            }
            final WriteBatch currentBatch = chunkBatch;
            chain = chain.continueWithTask(previous -> {
                if (!previous.isSuccessful()) {
                    Exception failure = previous.getException();
                    return Tasks.forException(failure == null
                        ? new IllegalStateException("A previous cloud backup batch failed.")
                        : failure);
                }
                return currentBatch.commit();
            });
        }

        // Publish the new chunk count only after every chunk is safely written.
        Map<String, Object> metadata = new HashMap<>();
        metadata.put("chunks", count);
        metadata.put("updatedAt", FieldValue.serverTimestamp());
        WriteBatch metadataBatch = db.batch();
        metadataBatch.set(root, metadata);
        return chain.continueWithTask(previous -> {
            if (!previous.isSuccessful()) {
                Exception failure = previous.getException();
                return Tasks.forException(failure == null
                    ? new IllegalStateException("Cloud backup chunks could not be saved.")
                    : failure);
            }
            return metadataBatch.commit();
        });
    }

    @JavascriptInterface
    public void saveCloudState(String payload) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            callback("window.khanCloudSaveError&&window.khanCloudSaveError(" +
                JSONObject.quote("Please sign in again before saving this cloud backup.") + ")");
            return;
        }
        try {
            enqueueCloudSnapshot(user.getUid(), payload == null ? "{}" : payload)
                .addOnSuccessListener(unused -> callback("window.khanCloudStateSaved&&window.khanCloudStateSaved()"))
                .addOnFailureListener(e -> callback("window.khanCloudSaveError&&window.khanCloudSaveError(" +
                    JSONObject.quote(e.getMessage() == null ? "Cloud backup failed." : e.getMessage()) + ")"));
        } catch (Exception e) {
            callback("window.khanCloudSaveError&&window.khanCloudSaveError(" +
                JSONObject.quote(e.getMessage() == null ? "Cloud backup is too large." : e.getMessage()) + ")");
        }
    }

    @JavascriptInterface
    public void signOut(String payload) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            callback("window.khanAuthSignedOut&&window.khanAuthSignedOut()");
            return;
        }
        try {
            enqueueCloudSnapshot(user.getUid(), payload == null ? "{}" : payload)
                .addOnSuccessListener(unused -> {
                    auth.signOut();
                    callback("window.khanAuthSignedOut&&window.khanAuthSignedOut()");
                })
                .addOnFailureListener(e -> callback("window.khanAuthError(" +
                    JSONObject.quote(e.getMessage() == null ? "Could not save before sign out." : e.getMessage()) + ")"));
        } catch (Exception e) {
            callback("window.khanAuthError(" +
                JSONObject.quote(e.getMessage() == null ? "Could not save before sign out." : e.getMessage()) + ")");
        }
    }

    private void callback(String javascript) {
        activity.runOnUiThread(() -> {
            if (webView != null) webView.evaluateJavascript(javascript, null);
        });
    }
}