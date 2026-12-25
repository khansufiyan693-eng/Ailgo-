/**
 * KHAN AI TRADER - FYERS daily OAuth callback.
 * Set FYERS_APP_ID as a plain Worker variable and FYERS_APP_SECRET
 * as a Worker secret. The app secret stays on Cloudflare, never Android or Git.
 */
const APP_SCHEME = "khanaitrader://fyers-auth";

function cookieValue(request, name) {
  const raw = request.headers.get("Cookie") || "";
  const item = raw.split(";").map(v => v.trim()).find(v => v.startsWith(name + "="));
  return item ? decodeURIComponent(item.slice(name.length + 1)) : "";
}

async function sha256Hex(value) {
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(value));
  return [...new Uint8Array(digest)].map(b => b.toString(16).padStart(2, "0")).join("");
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (!env.FYERS_APP_ID || !env.FYERS_APP_SECRET) {
      return new Response("Worker configuration missing FYERS_APP_ID / FYERS_APP_SECRET", { status: 500 });
    }

    if (url.pathname === "/login") {
      const stateBytes = crypto.getRandomValues(new Uint8Array(24));
      const state = [...stateBytes].map(b => b.toString(16).padStart(2, "0")).join("");
      const redirectUri = url.origin + "/callback";
      const login = new URL("https://api-t1.fyers.in/api/v3/generate-authcode");
      login.searchParams.set("client_id", env.FYERS_APP_ID);
      login.searchParams.set("redirect_uri", redirectUri);
      login.searchParams.set("response_type", "code");
      login.searchParams.set("state", state);
      return new Response(null, { status: 302, headers: {
        "Location": login.toString(),
        "Set-Cookie": "khan_fyers_state=" + encodeURIComponent(state) + "; HttpOnly; Secure; SameSite=Lax; Path=/; Max-Age=600",
        "Cache-Control": "no-store"
      }});
    }

    if (url.pathname === "/callback") {
      const code = url.searchParams.get("auth_code") || "";
      const state = url.searchParams.get("state") || "";
      const savedState = cookieValue(request, "khan_fyers_state");
      if (!code || !state || !savedState || state !== savedState) {
        return new Response("FYERS login state check failed. Return to KHAN AI TRADER and retry.", { status: 400 });
      }

      const appIdHash = await sha256Hex(env.FYERS_APP_ID + ":" + env.FYERS_APP_SECRET);
      const response = await fetch("https://api-t1.fyers.in/api/v3/validate-authcode", {
        method: "POST",
        headers: { "Content-Type": "application/json", "Accept": "application/json" },
        body: JSON.stringify({ grant_type: "authorization_code", appIdHash, code })
      });
      const data = await response.json().catch(() => ({}));
      if (!response.ok || data.s !== "ok" || !data.access_token) {
        return new Response("FYERS token exchange failed. Please retry the daily login.", { status: 502 });
      }

      const appReturn = new URL(APP_SCHEME);
      appReturn.searchParams.set("access_token", data.access_token);
      appReturn.searchParams.set("state", state);
      return new Response(null, {
        status: 302,
        headers: {
          "Location": appReturn.toString(),
          "Cache-Control": "no-store",
          "Set-Cookie": "khan_fyers_state=; HttpOnly; Secure; SameSite=Lax; Path=/; Max-Age=0"
        }
      });
    }

    return new Response("KHAN AI TRADER FYERS OAuth Worker. Open /login to begin.", {
      headers: { "Content-Type": "text/plain; charset=utf-8" }
    });
  }
};
