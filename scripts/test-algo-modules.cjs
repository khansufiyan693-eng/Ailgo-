"use strict";
const assert = require("node:assert/strict");
const fs = require("node:fs");
const vm = require("node:vm");
const path = require("node:path");
const sandbox = { window: {}, Date, Math, Number, String, Array, Object, JSON, console };
vm.createContext(sandbox);
for (const file of ["01-feed.js", "02-strategy.js", "03-risk-ledger.js"]) {
  const source = fs.readFileSync(path.join(__dirname, "../app/src/main/assets/algo", file), "utf8");
  vm.runInContext(source, sandbox, { filename: file });
}
const w = sandbox.window;
const now = Date.now();
w.KHAN_LIVE_PRICES = {
  "NSE:TESTCE": { source: "FYERS_WEBSOCKET", receivedAt: now, lp: 100 }
};
assert.equal(w.KhanAlgoFeed.quote("NSE:TESTCE").lp, 100, "fresh FYERS quote accepted");
w.KHAN_LIVE_PRICES["NSE:TESTCE"].receivedAt = now - 6000;
assert.equal(w.KhanAlgoFeed.quote("NSE:TESTCE"), null, "stale quote rejected");
w.KHAN_LIVE_PRICES["NSE:TESTCE"].receivedAt = now + 2000;
assert.equal(w.KhanAlgoFeed.quote("NSE:TESTCE"), null, "future quote rejected");
w.KHAN_LIVE_PRICES["NSE:TESTCE"].receivedAt = Date.now();
w.KHAN_FYERS_SELECTED_OPTION = {
  verified: true, source: "FYERS", mode: "PAPER_ONLY",
  symbol: "NSE:TESTCE", strike: 100, lotSize: 25, index: "NIFTY", type: "CALL"
};
w.KHAN_FYERS_OPTION_CHAIN_DATA = {
  receivedAt: Date.now(), rows: [{ symbol: "NSE:TESTCE", strike_price: 100, ltp: 100 }]
};
const selected = w.KhanAlgoFeed.selectedOption();
assert.equal(selected.ok, true, "exact fresh verified option accepted");
const tooExpensive = w.KhanAlgoStrategy.decide(1000, { lots: 1 });
assert.equal(tooExpensive.ok, false, "strategy blocks option exceeding allocation");
assert.match(tooExpensive.reason, /allocated paper balance/);
const affordable = w.KhanAlgoStrategy.decide(5000, { lots: 1 });
assert.equal(affordable.ok, true, "strategy accepts affordable option");
const trade = {
  price: 100, qty: 25, target: 112, stop: 95,
  quote: { verified: true, source: "FYERS", timestamp: Date.now() },
  buyFee: 10
};
assert.equal(w.KhanAlgoRisk.check(2500, trade).ok, false, "risk ledger includes buy fee in affordability");
assert.equal(w.KhanAlgoRisk.check(3000, trade).ok, true, "risk ledger accepts funded fresh trade");
trade.quote.timestamp = Date.now() - 6000;
assert.equal(w.KhanAlgoRisk.check(3000, trade).ok, false, "risk ledger blocks stale quote");
console.log("PASS: 9 Algo feed, strategy and risk regression assertions.");
