(function () {
  "use strict";
  function decide(capital, options) {
    var feed = window.KhanAlgoFeed;
    if (!feed || typeof feed.selectedOption !== "function") return { ok: false, reason: "FYERS feed module is unavailable." };
    var selected = feed.selectedOption();
    if (!selected.ok) return selected;
    var s = selected.data, cfg = options || {};
    var funds = Number(capital), lots = Math.max(1, Math.floor(Number(cfg.lots) || 1));
    var lot = Number(s.lotSize), price = Number(s.price);
    var qty = lots * lot;
    var targetPct = Number(cfg.targetPct) > 0 ? Number(cfg.targetPct) : 12;
    var stopPct = Number(cfg.stopPct) > 0 ? Number(cfg.stopPct) : 5;
    var target = +(price * (1 + targetPct / 100)).toFixed(2);
    var stop = +(price * (1 - stopPct / 100)).toFixed(2);
    if (!(funds > 0) || !(lot > 0) || !(price > 0) || !Number.isFinite(qty)) return { ok: false, reason: "Algo capital, lot size or quote is invalid." };
    if (price * qty > funds) return { ok: false, reason: "Algo entry value exceeds the allocated paper balance." };
    return { ok: true, symbol: s.index, contractSymbol: s.symbol, strike: Number(s.strike), type: s.type,
      price: price, lots: lots, lot: lot, qty: qty, target: target, stop: stop,
      quote: { verified: true, source: "FYERS", timestamp: Number(s.timestamp) } };
  }
  window.KhanAlgoStrategy = { decide: decide };
})();