(function () {
  "use strict";
  var MAX_AGE = 5000;
  function quote(symbol) {
    var q = (window.KHAN_LIVE_PRICES || {})[String(symbol || "").toUpperCase()];
    if (!q) return null;
    var age = Date.now() - Number(q.receivedAt);
    if (!["FYERS_WEBSOCKET", "FYERS_REST"].includes(q.source) ||
        !Number.isFinite(age) || age < 0 || age > MAX_AGE ||
        !(Number(q.lp) > 0)) return null;
    return q;
  }
  function selectedOption() {
    var s = window.KHAN_FYERS_SELECTED_OPTION;
    var raw = window.KHAN_FYERS_OPTION_CHAIN_DATA;
    if (!s || s.verified !== true || s.source !== "FYERS" ||
        s.mode !== "PAPER_ONLY") return { ok: false, reason: "FYERS option contract is not verified." };
    if (!raw || !Array.isArray(raw.rows) ||
        Date.now() - Number(raw.receivedAt) < 0 ||
        Date.now() - Number(raw.receivedAt) > MAX_AGE) return { ok: false, reason: "FYERS option chain is stale." };
    var row = raw.rows.find(function (x) {
      return String(x.symbol || "") === String(s.symbol || "") &&
        Number(x.strike_price) === Number(s.strike);
    });
    if (!row) return { ok: false, reason: "Exact FYERS option contract is missing from the current chain." };
    var live = quote(s.symbol);
    var price = live ? Number(live.lp) : Number(row.ltp);
    var stamp = live ? Number(live.receivedAt) : Number(raw.receivedAt);
    if (!(price > 0) || Date.now() - stamp < 0 || Date.now() - stamp > MAX_AGE) {
      return { ok: false, reason: "FYERS option quote is not fresh." };
    }
    if (!(Number(s.lotSize) > 0)) return { ok: false, reason: "Official FYERS lot size is not verified." };
    return { ok: true, data: Object.assign({}, s, { price: price, timestamp: stamp, lotSize: Number(s.lotSize) }) };
  }
  window.KhanAlgoFeed = { quote: quote, selectedOption: selectedOption, maxAgeMs: MAX_AGE };
})();