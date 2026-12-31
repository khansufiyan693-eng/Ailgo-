"use strict";
const assert = require("node:assert/strict");
const fs = require("node:fs");
const vm = require("node:vm");
const authJs = fs.readFileSync("app/src/main/assets/khan-auth.js", "utf8");
const bridgeJava = fs.readFileSync("app/src/main/java/com/khanaitrader/app/KhanAuthBridge.java", "utf8");
const rules = fs.readFileSync("firestore.rules", "utf8");
new vm.Script(authJs, { filename: "khan-auth.js" });

function boot({ initialData = true, confirmValue = true } = {}) {
  const values = new Map();
  if (initialData) values.set("khan_ai_trader_main_state_v1", JSON.stringify({ balance: 50000 }));
  class FakeStorage {
    get length() { return values.size; }
    key(i) { return Array.from(values.keys())[i] ?? null; }
    getItem(k) { return values.has(String(k)) ? values.get(String(k)) : null; }
    setItem(k, v) { values.set(String(k), String(v)); }
    removeItem(k) { values.delete(String(k)); }
    clear() { values.clear(); }
  }
  const nodes = {};
  function element(tag) {
    return {
      tagName: tag, style: {}, children: [], attributes: {}, textContent: "", value: "",
      appendChild(child) { this.children.push(child); return child; },
      setAttribute(k, v) { this.attributes[k] = String(v); if (k === "id") nodes[String(v)] = this; },
      click() { if (typeof this.onclick === "function") this.onclick(); }
    };
  }
  const document = {
    head: element("head"), body: element("body"),
    createElement: element
  };
  let savedPayload = null;
  const bridge = {
    getUid: () => "",
    saveCloudState: payload => { savedPayload = payload; },
    sendOtp() {}, verifyOtp() {}, signOut() {}, loadCloudState() { this.loadAttempts = (this.loadAttempts || 0) + 1; }
  };
  const window = { KHAN_AUTH: bridge };
  const context = {
    window, document, localStorage: new FakeStorage(), Storage: FakeStorage,
    location: { reload() { context.reloads = (context.reloads || 0) + 1; } },
    confirm: () => confirmValue,
    setTimeout: () => 1, clearTimeout() {},
    JSON, Object, Array, String, Math, Date, RegExp
  };
  context.localStorage = new FakeStorage();
  vm.runInNewContext(authJs, context, { filename: "khan-auth.js" });
  return { context, nodes, values, get savedPayload() { return savedPayload; } };
}

const attached = boot({ initialData: true, confirmValue: true });
assert.equal(attached.nodes["khan-auth-overlay"].style.display, "flex", "phone auth overlay starts visible");
attached.context.window.khanCloudStateMissing();
assert.ok(attached.savedPayload, "existing local account snapshot is sent to Firestore");
assert.equal(attached.nodes["khan-auth-overlay"].style.display, "flex", "overlay stays visible until Firestore confirms the save");
attached.context.window.khanCloudStateSaved();
assert.equal(attached.nodes["khan-auth-overlay"].style.display, "none", "successful first-time attach unlocks the app");
assert.equal(attached.nodes["khan-auth-logout"].style.display, "block", "account sign-out control appears after save");
assert.equal(JSON.parse(attached.savedPayload).khan_ai_trader_main_state_v1.includes("50000"), true, "existing paper balance is included in the first backup");

const failed = boot({ initialData: true, confirmValue: true });
failed.context.window.khanCloudStateMissing();
failed.context.window.khanCloudSaveError("Firestore permission denied");
assert.equal(failed.nodes["khan-auth-overlay"].style.display, "flex", "failed cloud save does not unlock an unbacked account");
assert.match(failed.nodes["khan-auth-msg"].textContent, /Firestore permission denied/, "cloud save failure is shown to the user");

const empty = boot({ initialData: false });
empty.context.window.khanCloudStateMissing();
assert.equal(empty.nodes["khan-auth-overlay"].style.display, "none", "new empty account can continue without an initial import");
assert.equal(empty.nodes["khan-auth-logout"].style.display, "block", "new empty account receives sign-out control");

const otpRetry = boot({ initialData: false });
otpRetry.context.window.khanAuthOtpSent();
assert.equal(otpRetry.nodes["khan-auth-send-otp"].style.display, "none", "send button hides after an OTP is sent");
otpRetry.context.window.khanAuthError("OTP expired");
assert.equal(otpRetry.nodes["khan-auth-send-otp"].style.display, "block", "OTP error restores the resend button");
assert.equal(otpRetry.nodes["khan-auth-verify-otp"].style.display, "block", "OTP error keeps verification available");

const retry = boot({ initialData: false });
retry.context.window.khanCloudLoadError("network unavailable");
assert.equal(retry.nodes["khan-auth-overlay"].style.display, "flex", "cloud load failure keeps account protected behind the auth overlay");
assert.equal(retry.nodes["khan-auth-retry"].style.display, "block", "cloud load failure exposes a retry control");
retry.nodes["khan-auth-retry"].click();
assert.equal(retry.context.window.KHAN_AUTH.loadAttempts, 1, "retry control requests the cloud account again");
assert.equal(retry.nodes["khan-auth-retry"].disabled, true, "retry control prevents duplicate concurrent requests");
retry.context.window.khanCloudLoadError("still offline");
assert.equal(retry.nodes["khan-auth-retry"].disabled, false, "retry becomes available again after another load failure");

assert.match(bridgeJava, /window\.khanCloudLoadError&&window\.khanCloudLoadError/, "native cloud-load failures enable the retry path");
assert.match(bridgeJava, /\.addOnSuccessListener\(unused -> callback\("window\.khanCloudStateSaved&&window\.khanCloudStateSaved\(\)"\)\)/,
  "native Firestore save reports success to the WebView");
assert.match(bridgeJava, /\.document\(user\.getUid\(\)\)/, "cloud records are scoped to the authenticated Firebase UID");
assert.match(rules, /request\.auth\.uid\s*==\s*userId/, "Firestore rules enforce per-user UID isolation");
assert.match(rules, /allow read, write: if false/, "all other Firestore paths are denied");
console.log("Phone-auth and cloud-account regression tests passed: first backup success/failure, empty account, and UID isolation.");
