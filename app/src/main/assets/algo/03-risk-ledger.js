(function () {
  "use strict";
  function check(balance, trade) {
    var funds = Number(balance), price = Number(trade && trade.price), qty = Number(trade && trade.qty);
    var target = Number(trade && trade.target), stop = Number(trade && trade.stop);
    var quote = trade && trade.quote, stamp = Number(quote && quote.timestamp);
    if (!quote || quote.verified !== true || quote.source !== "FYERS" ||
        !Number.isFinite(stamp) || Date.now() - stamp < 0 || Date.now() - stamp > 5000) {
      return { ok: false, reason: "BUY blocked: a fresh verified FYERS quote is required." };
    }
    if (![funds, price, qty, target, stop].every(Number.isFinite) ||
        funds <= 0 || price <= 0 || qty <= 0 || target <= price || stop <= 0 || stop >= price) {
      return { ok: false, reason: "BUY blocked: invalid capital, quantity, entry, target or stop." };
    }
    var cost = price * qty + Math.max(0, Number(trade.buyFee) || 0);
    if (cost > funds) return { ok: false, cost: cost, reason: "Insufficient allocated Algo balance." };
    return { ok: true, cost: cost, risk: (price - stop) * qty, reward: (target - price) * qty };
  }
  window.KhanAlgoRisk = { check: check };
})();