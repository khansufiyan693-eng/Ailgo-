(function () {
  "use strict";
  if (window.__KHAN_FIREBASE_AUTH_UI__) return;
  window.__KHAN_FIREBASE_AUTH_UI__ = true;
  var bridge = window.KHAN_AUTH;
  if (!bridge) return;

  var original = {
    setItem: Storage.prototype.setItem,
    removeItem: Storage.prototype.removeItem,
    clear: Storage.prototype.clear
  };
  var syncing = false, ready = false, attachingExistingData = false, timer = null, overlay, phone, code, sendBtn, verifyBtn, retryBtn, message, logoutBtn;

  function snapshot() {
    var out = {};
    try { for (var i = 0; i < localStorage.length; i++) { var k = localStorage.key(i); out[k] = localStorage.getItem(k); } } catch (_) {}
    return out;
  }
  function syncCloud() {
    if (!ready || syncing || !bridge.getUid()) return;
    clearTimeout(timer);
    timer = setTimeout(function () {
      try { bridge.saveCloudState(JSON.stringify(snapshot())); } catch (_) {}
    }, 1000);
  }
  Storage.prototype.setItem = function (key, value) {
    original.setItem.call(this, key, value);
    if (this === localStorage) syncCloud();
  };
  Storage.prototype.removeItem = function (key) {
    original.removeItem.call(this, key);
    if (this === localStorage) syncCloud();
  };
  Storage.prototype.clear = function () {
    original.clear.call(this);
    if (this === localStorage) syncCloud();
  };

  function el(tag, attrs, text) {
    var n = document.createElement(tag);
    Object.keys(attrs || {}).forEach(function (k) { n.setAttribute(k, attrs[k]); });
    if (text != null) n.textContent = text;
    return n;
  }
  function show(msg) { if (message) message.textContent = msg || ""; }
  function makeUi() {
    if (overlay) return;
    var style = el("style");
    style.textContent = "#khan-auth-overlay{position:fixed;inset:0;z-index:2147483647;background:#07111f;color:#f8fafc;display:flex;align-items:center;justify-content:center;padding:22px;font:14px system-ui;box-sizing:border-box}#khan-auth-card{width:100%;max-width:390px;background:#111d30;border:1px solid #334155;border-radius:20px;padding:22px;box-sizing:border-box;box-shadow:0 20px 60px #0008}#khan-auth-card h2{font-size:22px;font-weight:900;margin:0 0 7px}#khan-auth-card p{color:#cbd5e1;font-size:12px;line-height:1.5;margin:0 0 16px}#khan-auth-card input{display:block;width:100%;box-sizing:border-box;margin:10px 0;padding:13px;border-radius:10px;border:1px solid #475569;background:#fff;color:#111827;font-size:16px}#khan-auth-card button{width:100%;padding:13px;margin-top:9px;border-radius:10px;background:#2563eb;color:#fff;font-weight:800}#khan-auth-msg{min-height:34px;color:#bfdbfe;font-size:12px;margin-top:12px;line-height:1.5}#khan-auth-logout{position:fixed;z-index:2147483000;top:32px;right:8px;padding:6px 9px;border-radius:8px;background:#111827;color:#fff;border:1px solid #64748b;font:700 10px system-ui;display:none}";
    document.head.appendChild(style);
    overlay = el("div", { id: "khan-auth-overlay" });
    var card = el("section", { id: "khan-auth-card" });
    card.appendChild(el("h2", {}, "KHAN AI TRADER"));
    card.appendChild(el("p", {}, "Sign in with your mobile number. Your paper account and trade history are stored separately for this account."));
    phone = el("input", { type: "tel", autocomplete: "tel", value: "+91", placeholder: "+91XXXXXXXXXX" });
    code = el("input", { type: "text", inputmode: "numeric", autocomplete: "one-time-code", maxlength: "6", placeholder: "Enter SMS OTP" });
    code.style.display = "none";
    sendBtn = el("button", { id: "khan-auth-send-otp", type: "button" }, "SEND OTP");
    verifyBtn = el("button", { id: "khan-auth-verify-otp", type: "button" }, "VERIFY OTP");
    verifyBtn.style.display = "none";
    message = el("div", { id: "khan-auth-msg" }, "Phone verification is required to open your account.");
    retryBtn = el("button", { id: "khan-auth-retry", type: "button" }, "RETRY CLOUD ACCOUNT LOAD");
    retryBtn.style.display = "none";
    retryBtn.onclick = function () {
      retryBtn.disabled = true;
      show("Retrying your private cloud account load…");
      bridge.loadCloudState();
    };
    card.appendChild(phone); card.appendChild(code); card.appendChild(sendBtn); card.appendChild(verifyBtn); card.appendChild(message); card.appendChild(retryBtn);
    overlay.appendChild(card); document.body.appendChild(overlay);
    logoutBtn = el("button", { id: "khan-auth-logout", type: "button" }, "SIGN OUT");
    document.body.appendChild(logoutBtn);
    sendBtn.onclick = function () {
      var value = phone.value.trim().replace(/[\s()-]/g, "");
      if (!/^\+[1-9][0-9]{7,14}$/.test(value)) { show("Enter the full mobile number with country code, e.g. +91XXXXXXXXXX."); return; }
      sendBtn.disabled = true; show("Requesting SMS verification…");
      bridge.sendOtp(value);
    };
    verifyBtn.onclick = function () {
      var value = code.value.trim();
      if (!/^\d{6}$/.test(value)) { show("Enter the 6-digit OTP."); return; }
      verifyBtn.disabled = true; show("Verifying OTP…");
      bridge.verifyOtp(value);
    };
    logoutBtn.onclick = function () {
      if (!confirm("Sign out of this KHAN AI TRADER account? Your cloud data will be saved first.")) return;
      logoutBtn.disabled = true;
      show("Saving account data and signing out…");
      bridge.signOut(JSON.stringify(snapshot()));
    };
  }

  function restore(payload) {
    var data;
    try { data = JSON.parse(payload || "{}"); } catch (_) { data = null; }
    if (!data || typeof data !== "object" || Array.isArray(data)) { show("Cloud backup could not be read. Local data has not been changed."); retryBtn.style.display = "block"; retryBtn.disabled = false; return; }
    var current = snapshot(), same = JSON.stringify(current) === JSON.stringify(data);
    if (!same) {
      syncing = true;
      try {
        original.clear.call(localStorage);
        Object.keys(data).forEach(function (k) { if (typeof data[k] === "string") original.setItem.call(localStorage, k, data[k]); });
      } finally { syncing = false; }
      location.reload();
      return;
    }
    ready = true; retryBtn.style.display = "none"; overlay.style.display = "none"; logoutBtn.style.display = "block";
  }

  window.khanCloudStateLoaded = function (payload) { restore(payload); };
  window.khanCloudStateMissing = function () {
    var old = snapshot(), hasData = Object.keys(old).some(function (k) { return k.indexOf("khan_") === 0; });
    if (hasData && confirm("This account has no cloud backup yet. Do you want to attach this device's existing KHAN AI TRADER data to this mobile number? Choose Cancel to start this account with empty app data.")) {
      attachingExistingData = true;
      show("Saving this device's existing data to your phone account…");
      bridge.saveCloudState(JSON.stringify(old));
      return;
    } else if (hasData) {
      syncing = true; try { original.clear.call(localStorage); } finally { syncing = false; }
      location.reload(); return;
    }
    ready = true; overlay.style.display = "none"; logoutBtn.style.display = "block";
    syncCloud();
  };
  window.khanCloudStateSaved = function () {
    if (!attachingExistingData) return;
    attachingExistingData = false;
    ready = true;
    overlay.style.display = "none";
    logoutBtn.style.display = "block";
    show("Your existing paper account data is now saved to this phone account.");
    syncCloud();
  };
  window.khanAuthOtpSent = function () {
    code.style.display = "block"; verifyBtn.style.display = "block"; sendBtn.style.display = "none";
    show("OTP sent. Enter the code received by SMS.");
  };
  window.khanAuthSignedIn = function () {
    show("Phone verified. Loading your private cloud account…");
    bridge.loadCloudState();
  };
  window.khanAuthError = function (msg) {
    sendBtn.disabled = false; sendBtn.style.display = "block"; verifyBtn.disabled = false;
    if (code.style.display !== "none") verifyBtn.style.display = "block";
    show(String(msg || "Authentication failed. Please try again.").slice(0, 220));
  };
  window.khanAuthSignedOut = function () {
    syncing = true; try { original.clear.call(localStorage); } finally { syncing = false; }
    location.reload();
  };
  window.khanCloudLoadError = function (msg) {
    show("Cloud account load error: " + String(msg || "unknown"));
    retryBtn.style.display = "block";
    retryBtn.disabled = false;
  };
  window.khanCloudSaveError = function (msg) {
    attachingExistingData = false;
    show("Cloud backup error: " + String(msg || "unknown"));
  };

  makeUi();
  var uid = "";
  try { uid = bridge.getUid() || ""; } catch (_) {}
  if (uid) {
    show("Loading your private cloud account…");
    bridge.loadCloudState();
  } else {
    overlay.style.display = "flex";
    logoutBtn.style.display = "none";
  }
  window.KHAN_AUTH_UI = { signOut: function () { logoutBtn.click(); } };
})();