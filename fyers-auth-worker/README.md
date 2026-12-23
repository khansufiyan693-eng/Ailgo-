# KHAN AI TRADER — FYERS daily login worker

This small Cloudflare Worker completes the secure OAuth **code-to-token exchange**.
The daily FYERS login and 2FA still require the account owner. It does not automate
or bypass the daily login requirement. Once login is completed, the worker sends
the access token back to the Android app through the `khanaitrader://fyers-auth`
deep link.

## One-time setup

1. Create a Cloudflare Worker (free plan is sufficient for this basic callback).
2. Deploy `worker.js`.
3. In Worker Settings, add:
   - `FYERS_APP_ID`: the FYERS Client/App ID (the public ID ending in `-100`).
   - `FYERS_APP_ID_HASH`: SHA-256 hex of `APP_ID:APP_SECRET`. Generate it locally; do not send the App Secret or hash in chat and do not commit either value.
4. Copy the Worker URL, for example `https://your-worker.your-account.workers.dev`.
5. In the FYERS API Dashboard, set the app Redirect URL to exactly:
   `https://your-worker.your-account.workers.dev/callback`
6. The Android app must be configured with the Worker `/login` URL before the daily-login button can be enabled.

## Daily use

Open KHAN AI TRADER, tap FYERS daily login, sign in to FYERS and complete 2FA.
FYERS returns to the Worker callback; the Worker exchanges the one-time auth code,
then redirects to the app. The app stores the token privately and reconnects quotes
and the market-data stream.

## Security

- Never place the FYERS App Secret in Android, JavaScript, GitHub, or chat.
- Keep `FYERS_APP_ID_HASH` as a Cloudflare Worker secret.
- Never share access tokens, OTPs, PINs, or TOTP secrets.
- Access tokens expire daily at 6:30 AM IST. Login must be completed again each
  trading day after 6:30 AM.
- This worker handles market-data token setup only; it does not add real order
  placement to KHAN AI TRADER.
