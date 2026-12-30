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

const appHtml = fs.readFileSync(path.join(__dirname, "../app/src/main/assets/index.html"), "utf8");
const gateStart = appHtml.indexOf("function khanAiEvaluateTrade(");
const gateEnd = appHtml.indexOf("function id(){", gateStart);
assert.ok(gateStart >= 0 && gateEnd > gateStart, "app AI trade gate source found");
const gateSandbox = {
  KHAN_AI_RULES: {
    maxQuoteAgeMs: 5000, maxOpenAlgoPositions: 3, minSignalScore: 80,
    minNetProfit: 250, minRewardRisk: 1.8, maxRiskPerTradePct: 1
  },
  s4: () => ({ total: 5 }),
  Date, Number, Math, String, Object
};
vm.createContext(gateSandbox);
vm.runInContext(appHtml.slice(gateStart, gateEnd), gateSandbox, { filename: "app-trade-gate.js" });
const evaluate = gateSandbox.khanAiEvaluateTrade;
const gateInput = {
  entry: 100, target: 120, stop: 95, qty: 20, product: "Options",
  capital: 15000,
  quote: { verified: true, source: "FYERS", timestamp: Date.now() },
  indicators: { trend: true, volume: true, oi: true, priceAction: true, marketRegime: true }
};
assert.equal(evaluate(gateInput).ok, true, "app AI gate accepts a funded valid paper trade");
assert.match(evaluate({ ...gateInput, capital: 2000 }).reason, /allocated paper balance/, "app AI gate blocks over-budget entry including charges");
assert.match(evaluate({ ...gateInput, quote: { ...gateInput.quote, timestamp: Date.now() + 2000 } }).reason, /stale or timestamp/, "app AI gate blocks future-dated quote");
assert.match(evaluate({ ...gateInput, quote: { ...gateInput.quote, timestamp: Date.now() - 6000 } }).reason, /stale or timestamp/, "app AI gate blocks stale quote");
assert.match(evaluate({ ...gateInput, quote: { verified: true, source: "SIMULATED_PAPER", mode: "PAPER_ONLY", timestamp: Date.now() } }).reason, /verified quote source/, "app AI gate requires real FYERS source");

const chainStart = appHtml.indexOf("function b4(");
const chainEnd = appHtml.indexOf("function Hu(", chainStart);
assert.ok(chainStart >= 0 && chainEnd > chainStart, "option-chain row normalizer source found");
const chainSandbox = { window: { KHAN_GET_LIVE_PRICE: () => ({ lp: 100 }) }, Date, Number, Math, String, Object };
vm.createContext(chainSandbox);
vm.runInContext(appHtml.slice(chainStart, chainEnd), chainSandbox, { filename: "option-chain-normalizer.js" });
chainSandbox.window.KHAN_FYERS_OPTION_CHAIN_DATA = {
  symbol: "NSE:NIFTY50-INDEX", receivedAt: Date.now(),
  rows: [
    { strike_price: 100, option_type: "CE", ltp: 10, volume: 100, symbol: "NSE:TESTCE" },
    { strike_price: 100, option_type: "PE", ltp: 9, volume: 100, symbol: "NSE:TESTPE" }
  ]
};
assert.equal(chainSandbox.b4("NIFTY").length, 1, "complete CALL/PUT pair renders one strike");
chainSandbox.window.KHAN_FYERS_OPTION_CHAIN_DATA.rows.pop();
assert.equal(chainSandbox.b4("NIFTY").length, 0, "one-sided option chain is filtered instead of dereferencing missing CALL/PUT");
chainSandbox.window.KHAN_FYERS_OPTION_CHAIN_DATA.receivedAt = Date.now() - 61000;
assert.equal(chainSandbox.b4("NIFTY").length, 0, "expired option chain is filtered");
console.log("PASS: 17 Algo, quote, capital and option-chain regression assertions.");

