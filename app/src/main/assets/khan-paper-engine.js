/* KHAN AI TRADER — live-data paper execution engine.
 * This module NEVER submits broker orders. All executions are local paper events.
 */
(function (w) {
  "use strict";
  if (w.KHAN_PAPER_ENGINE) return;

  const MAX_QUOTE_AGE = 5000;
  const CHAIN_TIMEOUT = 12000;
  const LOT_TIMEOUT = 12000;
  const INDEXES = [
    { key: "NIFTY", symbol: "NSE:NIFTY50-INDEX", exchange: "NSE", weight: 1.00 },
    { key: "BANKNIFTY", symbol: "NSE:NIFTYBANK-INDEX", exchange: "NSE", weight: 0.95 },
    { key: "FINNIFTY", symbol: "NSE:FINNIFTY-INDEX", exchange: "NSE", weight: 0.85 },
    { key: "MIDCPNIFTY", symbol: "NSE:MIDCPNIFTY-INDEX", exchange: "NSE", weight: 0.75 },
    { key: "SENSEX", symbol: "BSE:SENSEX-INDEX", exchange: "BSE", weight: 0.95 },
    { key: "BANKEX", symbol: "BSE:BANKEX-INDEX", exchange: "BSE", weight: 0.75 }
  ];

  const state = {
    running: false, busy: false, lastScanAt: 0, requestNo: 0,
    quoteHistory: Object.create(null), lastStatus: "WAITING_FOR_FYERS",
    activeOptionSymbols: new Set(), listeners: new Set()
  };

  function emit(type, detail) {
    const payload = Object.assign({ type, at: Date.now() }, detail || {});
    state.listeners.forEach(fn => { try { fn(payload); } catch (_) {} });
    try { w.dispatchEvent(new CustomEvent("khan-paper-engine", { detail: payload })); } catch (_) {}
  }
  function status(message, code) {
    state.lastStatus = code || "SCANNING";
    emit("status", { message: String(message || ""), code: state.lastStatus });
  }
  function finite(v) { const n = Number(v); return Number.isFinite(n) ? n : NaN; }
  function liveQuote(symbol) {
    try {
      const q = w.KHAN_GET_LIVE_PRICE && w.KHAN_GET_LIVE_PRICE(symbol, MAX_QUOTE_AGE);
      if (!q || !(finite(q.lp) > 0) || !Number.isFinite(finite(q.receivedAt))) return null;
      const age = Date.now() - finite(q.receivedAt);
      if (age < 0 || age > MAX_QUOTE_AGE || !/^FYERS_(WEBSOCKET|REST)$/.test(String(q.source || ""))) return null;
      return q;
    } catch (_) { return null; }
  }
  function rememberQuotes(prices) {
    if (!prices) return;
    Object.keys(prices).forEach(symbol => {
      const q = prices[symbol], px = finite(q && q.lp), at = finite(q && q.receivedAt);
      if (!(px > 0) || !Number.isFinite(at)) return;
      const arr = state.quoteHistory[symbol] || (state.quoteHistory[symbol] = []);
      if (!arr.length || arr[arr.length - 1].at !== at) arr.push({ price: px, at });
      while (arr.length > 40 || (arr.length && Date.now() - arr[0].at > 180000)) arr.shift();
    });
  }
  function marketBias(index) {
    const q = liveQuote(index.symbol);
    if (!q) return null;
    const h = state.quoteHistory[index.symbol] || [];
    if (h.length < 5) return null;
    const prices = h.map(x => x.price);
    const fast = prices.slice(-4).reduce((a,b)=>a+b,0) / 4;
    const slow = prices.slice(-12).reduce((a,b)=>a+b,0) / Math.min(12, prices.length);
    const first = prices[Math.max(0, prices.length - 8)];
    const momentum = first > 0 ? (prices[prices.length - 1] - first) / first : 0;
    const changes = prices.slice(-15).slice(1).map((v, i) => v - prices.slice(-15)[i]);
    const gains = changes.filter(v => v > 0), losses = changes.filter(v => v < 0).map(v => Math.abs(v));
    const avgGain = gains.length ? gains.reduce((a,b)=>a+b,0) / changes.length : 0;
    const avgLoss = losses.length ? losses.reduce((a,b)=>a+b,0) / changes.length : 0;
    const rsi = avgLoss === 0 ? (avgGain === 0 ? 50 : 100) : 100 - 100 / (1 + avgGain / avgLoss);
    const change = finite(q.chp) / 100;
    const score = (fast > slow ? 1 : fast < slow ? -1 : 0) * 0.45 +
      (momentum > 0 ? 1 : momentum < 0 ? -1 : 0) * 0.35 +
      (change > 0 ? 1 : change < 0 ? -1 : 0) * 0.20;
    if (Math.abs(score) < 0.48 || (score > 0 && rsi < 50) || (score < 0 && rsi > 50))
      return { direction: "SIDEWAYS", score, rsi, quote: q };
    return { direction: score > 0 ? "CALL" : "PUT", score: Math.abs(score), rsi, quote: q };
  }
  function requestChain(index) {
    return new Promise(resolve => {
      const bridge = w.KHAN_FYERS;
      if (!bridge || typeof bridge.getOptionChain !== "function") return resolve(null);
      const id = "engine_chain_" + (++state.requestNo) + "_" + Date.now();
      let done = false;
      const finish = value => {
        if (done) return;
        done = true; clearTimeout(timer);
        w.removeEventListener("khan-fyers-chain", onChain);
        resolve(value);
      };
      const onChain = ev => {
        const d = ev && ev.detail;
        if (d && d.id === id) finish(d);
      };
      const timer = setTimeout(() => finish(null), CHAIN_TIMEOUT);
      w.addEventListener("khan-fyers-chain", onChain);
      try { bridge.getOptionChain(index.symbol, "50", "", id); }
      catch (_) { finish(null); }
    });
  }
  function waitForLiveQuote(symbol, timeoutMs) {
    return new Promise(resolve => {
      const started = Date.now(), limit = Math.max(1000, Number(timeoutMs) || 10000);
      const check = () => {
        const q = liveQuote(symbol);
        if (q) return resolve(q);
        if (Date.now() - started >= limit) return resolve(null);
        setTimeout(check, 250);
      };
      check();
    });
  }
  function requestLot(symbol) {
    return new Promise(resolve => {
      const bridge = w.KHAN_FYERS;
      if (!bridge || typeof bridge.getOptionLotSize !== "function") return resolve(0);
      const id = "engine_lot_" + (++state.requestNo) + "_" + Date.now();
      let done = false;
      const finish = value => {
        if (done) return;
        done = true; clearTimeout(timer);
        w.removeEventListener("khan-fyers-lot", onLot);
        resolve(Math.max(0, Math.floor(finite(value) || 0)));
      };
      const onLot = ev => {
        const d = ev && ev.detail;
        if (d && d.id === id && d.symbol === symbol) finish(d.lot);
      };
      const timer = setTimeout(() => finish(0), LOT_TIMEOUT);
      w.addEventListener("khan-fyers-lot", onLot);
      try { bridge.getOptionLotSize(symbol, id); }
      catch (_) { finish(0); }
    });
  }
  function contractSymbol(row, exchange) {
    const candidates = [row.symbol, row.sym, row.ex_symbol, row.tradingsymbol];
    for (const raw of candidates) {
      const value = String(raw || "").trim().toUpperCase();
      if (/^(NSE|BSE):[A-Z0-9&._-]+(?:CE|PE)$/.test(value)) return value;
      if (/^[A-Z0-9&._-]+(?:CE|PE)$/.test(value)) return exchange + ":" + value;
    }
    return "";
  }
  function unpackChain(raw) {
    try {
      const d = typeof raw === "string" ? JSON.parse(raw) : raw;
      if (!d || d.s !== "ok" || !d.data) return null;
      const data = d.data;
      const rows = data.optionsChain || data.rows || data.options_chain;
      if (!Array.isArray(rows)) return null;
      return { data, rows };
    } catch (_) { return null; }
  }
  function scoreOption(row, direction, index, bias) {
    let type = String(row.option_type || row.optionType || "").toUpperCase();
    if (type === "CALL") type = "CE";
    if (type === "PUT") type = "PE";
    if (type !== (direction === "CALL" ? "CE" : "PE")) return -1;
    const price = finite(row.ltp || row.lp || row.last_price);
    const oi = finite(row.oi), volume = finite(row.volume || row.vol);
    const greeks = row.greeks || {};
    const delta = finite(greeks.delta);
    if (!(price > 0) || !(oi > 0) || !(volume > 0)) return -1;
    if (Number.isFinite(delta) && (Math.abs(delta) < 0.25 ||
        (direction === "CALL" && delta <= 0) || (direction === "PUT" && delta >= 0))) return -1;
    const bid = finite(row.bid), ask = finite(row.ask);
    if (bid > 0 && ask > 0 && (ask < bid || (ask - bid) / ((ask + bid) / 2) > 0.08)) return -1;
    const chg = finite(row.oichp || row.oi_change_pct || 0);
    const score = Math.min(30, Math.log10(oi + 1) * 4) +
      Math.min(25, Math.log10(volume + 1) * 5) +
      Math.min(20, Math.abs(finite(row.chp || row.change_percent || 0)) * 2) +
      (Number.isFinite(delta) ? Math.min(15, Math.abs(delta) * 15) : 6) +
      Math.max(0, Math.min(10, chg / 10)) + bias.score * 10;
    return { score: score * index.weight, price, type, oi, volume };
  }
  async function scanNifty(options) {
    const opts = options || {};
    if (!state.running || state.busy || Date.now() - state.lastScanAt < 18000) return null;
    state.lastScanAt = Date.now();
    if (!w.KHAN_FYERS || !w.KHAN_FYERS.hasToken || !w.KHAN_FYERS.hasToken()) {
      status("FYERS token required. No simulated option will be bought.", "TOKEN_REQUIRED");
      return null;
    }
    if (!w.KHAN_LIVE_FEED_STATUS || !["STREAMING","REST_SNAPSHOT","PARTIAL_SNAPSHOT"].includes(w.KHAN_LIVE_FEED_STATUS.state)) {
      status("Waiting for FYERS live market feed.", "FEED_WAIT");
      return null;
    }
    state.busy = true;
    try {
      if (typeof w.KHAN_FYERS.startLiveStream === "function") w.KHAN_FYERS.startLiveStream();
      const candidates = [];
      for (const index of INDEXES) {
        const bias = marketBias(index);
        if (!bias || bias.direction === "SIDEWAYS") continue;
        const chainResult = await requestChain(index);
        if (!chainResult || !chainResult.raw || Date.now() - chainResult.receivedAt > MAX_QUOTE_AGE) continue;
        const chain = unpackChain(chainResult.raw);
        const freshUnderlying = liveQuote(index.symbol);
        if (!chain || !freshUnderlying) continue;
        const rows = chain.rows.filter(x => finite(x.strike_price) > 0);
        let best = null;
        rows.forEach(row => {
          const sc = scoreOption(row, bias.direction, index, bias);
          if (!sc || sc.score < 55) return;
          const symbol = contractSymbol(row, index.exchange);
          if (!symbol) return;
          const candidate = Object.assign({}, sc, {
            underlying: index.key, underlyingSymbol: index.symbol, symbol,
            strike: finite(row.strike_price), expiry: chain.data.expiry || "",
            expiryData: chain.data.expiryData || [], bias: bias.direction,
            underlyingPrice: finite(freshUnderlying.lp), quote: freshUnderlying,
            chainReceivedAt: chainResult.receivedAt
          });
          if (!best || candidate.score > best.score) best = candidate;
        });
        if (best) candidates.push(best);
      }
      candidates.sort((a,b)=>b.score-a.score);
      for (const c of candidates) {
        const lot = await requestLot(c.symbol);
        if (!(lot > 0)) continue;
        if (Date.now() - c.chainReceivedAt > MAX_QUOTE_AGE || !liveQuote(c.underlyingSymbol)) {
          const index = INDEXES.find(x => x.key === c.underlying);
          const freshResult = index && await requestChain(index);
          const freshChain = freshResult && Date.now() - freshResult.receivedAt <= MAX_QUOTE_AGE ? unpackChain(freshResult.raw) : null;
          const freshRow = freshChain && freshChain.rows.find(row => contractSymbol(row, index.exchange) === c.symbol);
          const freshUnderlying = index && liveQuote(index.symbol);
          if (!freshRow || !freshUnderlying || !(finite(freshRow.ltp || freshRow.lp) > 0)) continue;
          const refreshedIndex = INDEXES.find(x => x.key === c.underlying);
          const refreshedBias = refreshedIndex && marketBias(refreshedIndex);
          const refreshedScore = refreshedBias && refreshedBias.direction === c.bias
            ? scoreOption(freshRow, c.bias, refreshedIndex, refreshedBias) : -1;
          if (!refreshedScore || refreshedScore.score < 55) continue;
          c.price = refreshedScore.price;
          c.chainReceivedAt = freshResult.receivedAt;
          c.quote = freshUnderlying;
          c.oi = refreshedScore.oi;
          c.volume = refreshedScore.volume;
        }
        const capital = Math.max(0, finite(opts.capital) || 0);
        const requestedLots = Math.max(1, Math.floor(finite(opts.lots) || 1));
        const affordableLots = Math.floor(capital / (c.price * lot * 1.02));
        const lots = Math.min(requestedLots, affordableLots);
        if (!(lots > 0)) continue;
        const qty = lots * lot;
        const finalIndex = INDEXES.find(x => x.key === c.underlying);
        const finalBias = finalIndex && marketBias(finalIndex);
        if (!finalBias || finalBias.direction !== c.bias) continue;
        const indicators = {
          trend: true, rsi: Number.isFinite(finalBias.rsi) && (c.bias === "CALL" ? finalBias.rsi >= 50 : finalBias.rsi <= 50), volume: c.volume > 0, oi: c.oi > 0,
          priceAction: c.score >= 65, marketRegime: true
        };
        ensureOptionSubscribed(c.symbol);
        const optionQuote = await waitForLiveQuote(c.symbol, 10000);
        if (!optionQuote || Math.abs(optionQuote.lp - c.price) / c.price > 0.07 ||
            !finalBias || finalBias.direction !== c.bias) continue;
        const entry = finite(optionQuote.lp);
        const stop = +(entry * 0.92).toFixed(2);
        const target = +(entry * 1.20).toFixed(2);
        const quote = {
          verified: true, source: "FYERS", timestamp: optionQuote.receivedAt,
          underlyingTimestamp: finalBias.quote.receivedAt, mode: "PAPER_ONLY"
        };
        const candidate = {
          symbol: c.underlying, contractSymbol: c.symbol, strike: c.strike,
          type: c.type === "CE" ? "CALL" : "PUT", price: entry,
          qty, lots, lot, target, stop, expiry: c.expiry,
          quote, indicators, score: c.score, selectionMode: "FYERS_AUTO_ALL_INDEXES",
          optionOi: c.oi, optionVolume: c.volume, underlyingPrice: finite(finalBias.quote.lp),
          bias: c.bias, source: "FYERS_LIVE_PAPER"
        };
        status("Auto-selected " + c.symbol + " from " + c.underlying + " • verifying live contract tick.", "CONTRACT_SELECTED");
        emit("candidate", { candidate });
        return candidate;
      }
      status("No option passed live trend, OI, volume, contract and capital checks. No trade placed.", "NO_SIGNAL");
      return null;
    } finally { state.busy = false; }
  }
  function trailPosition(position, quote) {
    if (!position || position.status !== "OPEN" || !quote) return { position, exit: null };
    const price = finite(quote.lp);
    if (!(price > 0) || Date.now() - finite(quote.receivedAt) > MAX_QUOTE_AGE) return { position, exit: null };
    const entry = finite(position.buyPrice);
    const initialStop = finite(position.initialSl || position.sl);
    if (!(entry > 0) || !(initialStop > 0)) return { position, exit: null };
    const risk = entry - initialStop;
    const peak = Math.max(entry, finite(position.peakLtp) || entry, price);
    const activated = peak >= entry + risk * 0.5;
    let nextStop = initialStop;
    if (activated) {
      const h = state.quoteHistory[position.contractSymbol || position.symbol] || [];
      const recent = h.slice(-12).map(x=>x.price);
      const ranges = [];
      for (let i=1;i<recent.length;i++) ranges.push(Math.abs(recent[i]-recent[i-1]));
      const atr = ranges.length ? ranges.reduce((a,b)=>a+b,0)/ranges.length : peak*0.025;
      const trailDistance = Math.max(atr*2.2, peak*0.055);
      nextStop = Math.max(initialStop, peak - trailDistance);
    }
    const updated = Object.assign({}, position, {
      peakLtp: peak, sl: +nextStop.toFixed(2), trailingActive: activated,
      trailDistance: +(peak-nextStop).toFixed(2), lastQuoteAt: quote.receivedAt,
      ltp: price
    });
    let exit = null;
    if (price <= nextStop) exit = { reason: activated ? "Trailing Stop Loss Hit" : "Initial Stop Loss Hit", price };
    else if (finite(position.target) > 0 && price >= finite(position.target)) exit = { reason: "Target Hit", price };
    return { position: updated, exit };
  }
  function ensureOptionSubscribed(symbol) {
    const value = String(symbol || "");
    if (!/^(NSE|BSE):[A-Z0-9&._-]{3,40}(CE|PE)$/.test(value)) return false;
    if (Array.isArray(w.KHAN_LIVE_SYMBOLS) && !w.KHAN_LIVE_SYMBOLS.includes(value)) w.KHAN_LIVE_SYMBOLS.push(value);
    if (!state.activeOptionSymbols.has(value) && w.KHAN_FYERS && typeof w.KHAN_FYERS.subscribeSymbols === "function") {
      try { w.KHAN_FYERS.subscribeSymbols(value, 100); state.activeOptionSymbols.add(value); }
      catch (_) { return false; }
    }
    return true;
  }
  function releaseOption(symbol) {
    const value = String(symbol || "");
    if (!/^(NSE|BSE):[A-Z0-9&._-]{3,40}(CE|PE)$/.test(value)) return;
    state.activeOptionSymbols.delete(value);
    delete state.quoteHistory[value];
    if (Array.isArray(w.KHAN_LIVE_SYMBOLS)) w.KHAN_LIVE_SYMBOLS = w.KHAN_LIVE_SYMBOLS.filter(x => x !== value);
    if (w.KHAN_LIVE_PRICES) delete w.KHAN_LIVE_PRICES[value];
    try { if (w.KHAN_FYERS && typeof w.KHAN_FYERS.unsubscribeSymbols === "function") w.KHAN_FYERS.unsubscribeSymbols(value); } catch (_) {}
  }
  function start() { state.running = true; status("Paper engine armed — waiting for valid FYERS signals.", "ARMED"); }
  function stop() { state.running = false; status("New entries stopped. Existing paper positions still require exit monitoring.", "STOPPED"); }
  function on(fn) { if (typeof fn !== "function") return function(){}; state.listeners.add(fn); return ()=>state.listeners.delete(fn); }

  if (typeof w.KHAN_ON_LIVE_PRICES === "function") {
    w.KHAN_ON_LIVE_PRICES(prices => rememberQuotes(prices));
  }
  w.addEventListener("khan-fyers-chain", ev => {
    const d = ev && ev.detail;
    if (d && d.raw) emit("chain", { id: d.id });
  });
  w.KHAN_PAPER_ENGINE = Object.freeze({
    indexes: INDEXES.map(x=>({key:x.key,symbol:x.symbol})),
    start, stop, on, scanNifty, liveQuote, marketBias, trailPosition, ensureOptionSubscribed, releaseOption,
    getState: () => ({ running:state.running,busy:state.busy,lastStatus:state.lastStatus,lastScanAt:state.lastScanAt,activeOptionSymbols:Array.from(state.activeOptionSymbols) }),
    paperOnly: true,
    version: "1.0.0"
  });
})(window);
