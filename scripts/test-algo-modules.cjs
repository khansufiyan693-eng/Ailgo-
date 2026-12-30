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
const navStart = appHtml.indexOf("khanOpenMainTab=(tab)=>{");
const navEnd = appHtml.indexOf("},eu=({label:e", navStart);
assert.ok(navStart >= 0 && navEnd > navStart, "dedicated main-tab navigation handler exists");
const navSource = appHtml.slice(navStart, navEnd);
for (const tab of ["HOME", "WATCHLIST", "ORDERS", "PORTFOLIO", "ACCOUNT"]) {
  assert.ok(navSource.includes('"'+tab+'"'), "main-tab navigation allows "+tab);
}
assert.match(navSource, /r\(target\);setScreenState\("main"\)/, "main-tab navigation explicitly selects requested page and main screen");
assert.match(appHtml.slice(navEnd, navEnd+1200), /khanHandleNavPress\(e,event\)/, "bottom navigation routes taps through guarded pointer/click handler");
const navPressStart = appHtml.indexOf("khanHandleNavPress=(tab,event)=>", navStart);
const navPressEnd = appHtml.indexOf(",eu=({label:e", navPressStart);
assert.ok(navPressStart > navStart && navPressEnd > navPressStart, "guarded navigation event handler exists");
assert.match(appHtml.slice(navPressStart, navPressEnd), /khanOpenMainTab\(tab\)/, "guarded navigation handler routes regular tabs to the main-tab router");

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

const manualStart = appHtml.indexOf("m_=()=>{");
const manualOpen = appHtml.indexOf("{", manualStart);
const manualEnd = appHtml.indexOf("},yn=", manualStart);
assert.ok(manualStart >= 0 && manualOpen > manualStart && manualEnd > manualOpen, "manual option paper-order handler source found");
const manualSource = "function manualOptionOrder(){" + appHtml.slice(manualOpen + 1, manualEnd) + "}";
function runManualOptionOrder({ side = "BUY", balance = 3000, positions = [], chainAge = 0 } = {}) {
  const messages = [], orders = [];
  let currentBalance = balance, currentPositions = positions.slice();
  const symbol = "NSE:NIFTY26DEC100CE";
  const sandbox = {
    k: { sym: "NIFTY", strike: 100, type: "CALL", price: 100, expiry: "30 DEC 2026" },
    O: 1, B: side, U: "MARKET", a: "100", nl: balance, Ln: false, Vu: "", sl: false, ml: "",
    Qn: positions.slice(),
    window: {
      KHAN_FYERS_OPTION_CHAIN_DATA: {
        receivedAt: Date.now() - chainAge,
        rows: [{ strike_price: 100, option_type: "CE", symbol, ltp: side === "SELL" ? 110 : 100 }]
      },
      KHAN_FYERS_SELECTED_OPTION: {
        symbol, strike: 100, type: "CALL", lotSize: 25,
        timestamp: Date.now(), verified: true, source: "FYERS"
      },
      scrollTo: () => {}
    },
    s4: () => ({ total: 10 }), V: message => messages.push(message),
    pn: update => orders.push(...update(orders)),
    mn: update => { currentPositions = update(currentPositions); },
    nu: update => { currentBalance = Number(update(currentBalance)); },
    Uu: () => {}, r: () => {}, o: () => {}, Hu: () => "30 Dec 2026",
    w: value => String(value), Date, Number, Math, String, Object, Array
  };
  vm.createContext(sandbox);
  vm.runInContext(manualSource, sandbox, { filename: "manual-option-order.js" });
  sandbox.manualOptionOrder();
  return { balance: currentBalance, positions: currentPositions, orders, messages };
}
let manual = runManualOptionOrder();
assert.equal(manual.balance, 490, "manual option BUY deducts premium and charges from Main Balance");
assert.equal(manual.positions[0].qty, 25, "manual option BUY creates the verified lot-size position");
assert.equal(manual.orders.length, 1, "manual option BUY records one paper order");
manual = runManualOptionOrder({ balance: 2000 });
assert.equal(manual.orders.length, 0, "manual option BUY is blocked when funds including charges are insufficient");
manual = runManualOptionOrder({ side: "SELL", positions: [] });
assert.equal(manual.orders.length, 0, "manual option SELL is blocked without a matching paper position");
manual = runManualOptionOrder({
  side: "SELL", balance: 1000,
  positions: [{ id: "P1", instrument: "NIFTY", kind: "Options", strike: 100, optType: "CALL", expiry: "30 DEC 2026", qty: 50, avg: 100 }]
});
assert.equal(manual.balance, 3740, "manual option SELL credits proceeds after charges");
assert.equal(manual.positions[0].qty, 25, "manual option partial SELL reduces only the filled paper quantity");
assert.equal(manual.positions[0].avg, 100, "manual option partial SELL preserves the remaining cost basis");
manual = runManualOptionOrder({ chainAge: 6000 });
assert.equal(manual.orders.length, 0, "manual option order is blocked on a stale chain snapshot");

const firestoreRules = fs.readFileSync(path.join(__dirname, "../firestore.rules"), "utf8");
const androidManifest = fs.readFileSync(path.join(__dirname, "../app/src/main/AndroidManifest.xml"), "utf8");
const backupRules = fs.readFileSync(path.join(__dirname, "../app/src/main/res/xml/backup_rules.xml"), "utf8");
const extractionRules = fs.readFileSync(path.join(__dirname, "../app/src/main/res/xml/data_extraction_rules.xml"), "utf8");
assert.match(firestoreRules, /request\.auth\.uid\s*==\s*userId/, "Firestore cloud state is isolated by authenticated UID");
assert.match(firestoreRules, /allow read, write: if false/, "all non-user Firestore paths are denied");
assert.match(androidManifest, /android:dataExtractionRules="@xml\/data_extraction_rules"/, "Android cloud and device-transfer rules are wired");
assert.match(backupRules, /domain="sharedpref" path="fyers_private\.xml"/, "legacy Android backup excludes the FYERS access token");
assert.match(extractionRules, /domain="sharedpref" path="fyers_private\.xml"/, "cloud backup and device transfer exclude the FYERS access token");

const accountHelperStart = appHtml.indexOf("const KHAN_ACCOUNT_STORAGE_KEYS=");
const accountHelperEnd = appHtml.indexOf("function khanMarketSessionOpen", accountHelperStart);
assert.ok(accountHelperStart >= 0 && accountHelperEnd > accountHelperStart, "phone-account storage helpers found");
const storage = new Map();
const storageSandbox = {
  localStorage: {
    getItem: key => storage.has(key) ? storage.get(key) : null,
    setItem: (key, value) => storage.set(key, String(value)),
    removeItem: key => storage.delete(key)
  }
};
vm.createContext(storageSandbox);
vm.runInContext(appHtml.slice(accountHelperStart, accountHelperEnd), storageSandbox, { filename: "account-storage.js" });
storage.set("khan_ai_trader_subscription_NIFTY", '{"plan":"NIFTY"}');
storage.set("khan_ai_trader_free_cycle_DELIVERY", "used");
storage.set("khan_ai_trader_price_alerts_v1", "[{\"symbol\":\"NIFTY\"}]");
storage.set("khan_ai_trader_main_state_v1", '{"balance":50000}');
const accountSnapshot = storageSandbox.khanAccountStorageSnapshot();
assert.equal(accountSnapshot.khan_ai_trader_subscription_NIFTY, '{"plan":"NIFTY"}', "cloud snapshot includes NIFTY subscription");
assert.equal(accountSnapshot.khan_ai_trader_free_cycle_DELIVERY, "used", "cloud snapshot includes Delivery free-cycle state");
assert.equal(accountSnapshot.khan_ai_trader_price_alerts_v1, "[{\"symbol\":\"NIFTY\"}]", "cloud snapshot includes per-account price alerts");
storageSandbox.khanClearAccountStorage();
assert.equal(storage.size, 0, "switching phone accounts clears old account data and main state");
storageSandbox.khanRestoreAccountStorage({ khan_ai_trader_subscription_DELIVERY: '{"plan":"DELIVERY"}', unrelated_secret: "ignore" });
assert.equal(storage.get("khan_ai_trader_subscription_DELIVERY"), '{"plan":"DELIVERY"}', "cloud restore recovers only the selected phone's subscription");
assert.equal(storage.has("khan_ai_trader_subscription_NIFTY"), false, "cloud restore clears subscriptions absent from that account snapshot");
assert.equal(storage.has("unrelated_secret"), false, "cloud restore ignores non-account keys");

const optionFnStart = appHtml.indexOf("function b4(");
const optionFnEnd = appHtml.indexOf("function Hu(", optionFnStart);
assert.ok(optionFnStart >= 0 && optionFnEnd > optionFnStart, "option-chain normalizer source found for freshness tests");
const optionSandbox = {
  window: { KHAN_GET_LIVE_PRICE: () => ({ lp: 100 }) },
  Date, Number, Math, String, Object, Array
};
vm.createContext(optionSandbox);
vm.runInContext(appHtml.slice(optionFnStart, optionFnEnd), optionSandbox, { filename: "option-chain-freshness.js" });
const validChain = () => ({
  symbol: "NSE:NIFTY50-INDEX", receivedAt: Date.now(),
  rows: [
    { strike_price: 100, option_type: "CE", ltp: 10, symbol: "NSE:TESTCE" },
    { strike_price: 100, option_type: "PE", ltp: 9, symbol: "NSE:TESTPE" }
  ]
});
optionSandbox.window.KHAN_FYERS_OPTION_CHAIN_DATA = validChain();
assert.equal(optionSandbox.b4("NIFTY").length, 1, "fresh CALL/PUT pair appears in the option chain");
optionSandbox.window.KHAN_FYERS_OPTION_CHAIN_DATA.receivedAt = Date.now() - 5001;
assert.equal(optionSandbox.b4("NIFTY").length, 0, "option chain is hidden after the five-second freshness limit");
optionSandbox.window.KHAN_FYERS_OPTION_CHAIN_DATA = validChain();
optionSandbox.window.KHAN_FYERS_OPTION_CHAIN_DATA.receivedAt = Date.now() + 1000;
assert.equal(optionSandbox.b4("NIFTY").length, 0, "future-dated option-chain snapshots are rejected");
optionSandbox.window.KHAN_FYERS_OPTION_CHAIN_DATA = validChain();
optionSandbox.window.KHAN_FYERS_OPTION_CHAIN_DATA.rows.pop();
assert.equal(optionSandbox.b4("NIFTY").length, 0, "one-sided option-chain rows are not displayed as a complete strike");

const stockCatalogStart = appHtml.indexOf("HE=[");
const stockCatalogEnd = appHtml.indexOf("];var td", stockCatalogStart);
assert.ok(stockCatalogStart >= 0 && stockCatalogEnd > stockCatalogStart, "Algo stock catalog source found");
const stockCatalogSandbox = {};
vm.createContext(stockCatalogSandbox);
vm.runInContext("var " + appHtml.slice(stockCatalogStart, stockCatalogEnd + 1), stockCatalogSandbox, { filename: "algo-stock-catalog.js" });
assert.ok(stockCatalogSandbox.HE.length >= 30, "Algo stock catalog contains its eligible equity universe");
assert.ok(stockCatalogSandbox.HE.every(item => item.seg === "Stock"), "every Algo 2 and Algo 3 stock entry is explicitly tagged as Stock");
assert.ok(stockCatalogSandbox.HE.some(item => item.s === "RELIANCE" && item.seg === "Stock"), "default stock selection passes the equity eligibility filter");
assert.ok(stockCatalogSandbox.HE.some(item => item.s === "SUZLON" && item.seg === "Stock"), "manual stock selection passes the equity eligibility filter");
const stockUniverseStart = appHtml.indexOf("function khanAlgoStockUniverse(){");
const stockUniverseEnd = appHtml.indexOf("function id(){", stockUniverseStart);
assert.ok(stockUniverseStart >= 0 && stockUniverseEnd > stockUniverseStart, "dynamic FYERS NSE stock-universe helper found");
const universeSandbox = {
  HE: stockCatalogSandbox.HE,
  window: { KHAN_FYERS_SYMBOL_MASTER: ["NSE:RELIANCE-EQ", "NSE:ZOMATO-EQ", "NSE:ABC-EQ", "BSE:500112", "NSE:NIFTY26DEC-FUT", "NSE:BAD@-EQ"] },
  Map, Array, String, Number, Object
};
vm.createContext(universeSandbox);
vm.runInContext(appHtml.slice(stockUniverseStart, stockUniverseEnd), universeSandbox, { filename: "algo-dynamic-stock-universe.js" });
const dynamicUniverse = universeSandbox.khanAlgoStockUniverse();
assert.ok(dynamicUniverse.some(item => item.s === "ZOMATO" && item.exchange === "NSE"), "new active FYERS NSE equity is available to Algo stock search");
assert.ok(dynamicUniverse.some(item => item.s === "RELIANCE"), "dynamic NSE master merges with built-in stock catalog without duplicates");
assert.equal(dynamicUniverse.filter(item => item.s === "RELIANCE").length, 1, "duplicate built-in and live NSE symbols are deduplicated");
assert.equal(dynamicUniverse.some(item => item.s === "500112" || item.s === "NIFTY26DEC" || item.s === "BAD@"), false, "BSE, derivative and malformed symbols are excluded from NSE equity selection");
assert.equal(universeSandbox.khanIsAlgoStockSymbol("ZOMATO"), true, "dynamic NSE equity passes Algo eligibility validation");
assert.equal(universeSandbox.khanIsAlgoStockSymbol("BSE:500112"), false, "non-NSE symbols cannot enter NSE-only Algo stock selection");
assert.match(appHtml, /children:khanAlgoStockUniverse\(\)\.filter\(e=>\(String\(e\.s\|\|""\)/, "Algo 2 search renders from the dynamic NSE stock universe");
assert.match(appHtml, /let e=el,c=khanAlgoStockUniverse\(\)/, "Algo 3 search renders from the dynamic NSE stock universe");
assert.match(appHtml, /deliveryMode==="MANUAL"\?khanAlgoStockUniverse\(\)\.map\(x=>x\.s\):HE\.filter/, "Algo 3 manual scanning uses the full NSE universe while Auto stays bounded");


const supportedStart = appHtml.indexOf("function khanAlgoSupportedUnderlying(");
const supportedEnd = appHtml.indexOf("function khanAlgoCommoditySegment(", supportedStart);
assert.ok(supportedStart >= 0 && supportedEnd > supportedStart, "Algo 1 supported-underlying filter source found");
const supportedSandbox = { String };
vm.createContext(supportedSandbox);
vm.runInContext(appHtml.slice(supportedStart, supportedEnd), supportedSandbox, { filename: "algo1-supported-underlyings.js" });
const supported = supportedSandbox.khanAlgoSupportedUnderlying;
assert.equal(supported({ underlyingSymbol: "NSE:NIFTY50-INDEX", segment: "NSE_FO" }), true, "Algo 1 accepts NIFTY options");
assert.equal(supported({ underlyingSymbol: "NSE:NIFTYBANK-INDEX", segment: "NSE_FO" }), true, "Algo 1 accepts BANKNIFTY options");
assert.equal(supported({ underlyingSymbol: "BSE:SENSEX-INDEX", segment: "BSE_FO" }), true, "Algo 1 accepts SENSEX options");
assert.equal(supported({ underlyingSymbol: "MCX:CRUDEOILM", underlying: "CRUDE OIL", segment: "MCX_COM" }), true, "Algo 1 accepts active MCX CRUDE OIL option contracts");
assert.equal(supported({ underlyingSymbol: "NSE:RELIANCE-EQ", underlying: "RELIANCE", segment: "NSE_FO" }), false, "Algo 1 excludes individual stock options");
assert.equal(supported({ underlyingSymbol: "MCX:GOLD", underlying: "GOLD", segment: "MCX_COM" }), false, "Algo 1 excludes unrelated commodity contracts");
assert.equal(supported({ underlyingSymbol: "BSE:BANKEX-INDEX", underlying: "BANKEX", segment: "BSE_FO" }), false, "Algo 1 excludes unsupported BSE index options");
assert.match(appHtml, /universe\.filter\(x=>x&&x\.underlyingSymbol&&khanAlgoSupportedUnderlying\(x\)/, "Algo 1 automatic scanner filters the eligible underlyings");
assert.match(appHtml, /khanAlgoSupportedUnderlying\(x\)&&Number\(x\.lotSize\)>0/, "Algo 1 manual option universe excludes unsupported underlyings");
assert.match(appHtml, /!khanAlgoSupportedUnderlying\(row\)/, "Algo 1 manual selection blocks unsupported contracts");
assert.match(appHtml, /raw\.symbol!==under\|\|!khanAlgoSupportedUnderlying\(\{underlyingSymbol:under,underlying:sel\.index,segment:sel\.segment\}\)/, "Algo 1 verified BUY gate independently blocks unsupported underlyings");
assert.match(appHtml, /Auto scans NIFTY, BANKNIFTY and SENSEX options, plus CRUDE OIL only when FYERS provides an active MCX option chain/, "Algo 1 UI explains its supported trading universe");

console.log("PASS: 65 Algo 1 supported-underlying, dynamic NSE stock-universe, stock-catalog, option-chain freshness, paper-order, balance and account-isolation regression assertions.");

