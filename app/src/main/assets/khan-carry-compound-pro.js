/* KHAN AI TRADER — CARRY & COMPOUND PRO
 * Delivery-only, FYERS-verified, local paper execution signals.
 * No broker order endpoints are called by this module.
 */
(function (w) {
  "use strict";
  if (w.KHAN_CARRY_COMPOUND_PRO) return;

  const CFG = Object.freeze({
    minNetProfit: 250,
    settlementDays: 2,
    maxQuoteAgeMs: 5000,
    sampleEveryMs: 10000,
    scanEveryMs: 15000,
    historySamples: 18,
    maxEntryDrawdownPct: 0.012,
    minRecoveryPct: 0.004,
    maxTargetPct: 0.08,
    maxSymbols: 100
  });
  const AUTO_UNIVERSE = [
    "RELIANCE","TCS","HDFCBANK","ICICIBANK","SBIN","INFY","ITC","LT",
    "AXISBANK","KOTAKBANK","BHARTIARTL","BAJFINANCE","MARUTI","SUNPHARMA",
    "TATAMOTORS","TATASTEEL","HINDALCO","NTPC","POWERGRID","ONGC",
    "COALINDIA","BEL","HAL","DLF","ULTRACEMCO","ASIANPAINT","WIPRO",
    "HCLTECH","TECHM","TITAN","TRENT","ADANIPORTS","JSWSTEEL","INDUSINDBK",
    "BAJAJFINSV","GRASIM","CIPLA","DRREDDY","EICHERMOT","HEROMOTOCO",
    "APOLLOHOSP","DIVISLAB","NESTLEIND","BRITANNIA","HINDUNILVR",
    "TATACONSUM","M&M","BPCL","IOC","GAIL","SUZLON","RBLBANK"
  ];
  const state = {
    running:false, entriesEnabled:false, busy:false, mode:"AUTO", symbols:AUTO_UNIVERSE.slice(),
    capital:0, quantity:1, histories:Object.create(null),
    openPositions:[], lastScanAt:0, lastStatus:"STOPPED",
    timer:null, sampleTimer:null, listeners:new Set()
  };

  function emit(type, detail) {
    const payload=Object.assign({type,at:Date.now(),algo:"CARRY_COMPOUND_PRO"},detail||{});
    state.listeners.forEach(fn=>{try{fn(payload)}catch(_){}});
    try{w.dispatchEvent(new CustomEvent("khan-carry-compound-pro",{detail:payload}))}catch(_){}
  }
  function status(message,code) {
    state.lastStatus=code||"SCANNING";
    emit("status",{message:String(message||""),code:state.lastStatus});
  }
  function num(v){const n=Number(v);return Number.isFinite(n)?n:NaN}
  function quoteFor(symbol) {
    try {
      const fn=w.KHAN_GET_LIVE_PRICE;
      if(typeof fn!=="function")return null;
      const q=fn("NSE:"+String(symbol).toUpperCase()+"-EQ",CFG.maxQuoteAgeMs);
      if(!q||!(num(q.lp)>0))return null;
      const at=num(q.receivedAt),age=Date.now()-at;
      if(!Number.isFinite(at)||age<0||age>CFG.maxQuoteAgeMs||
        !/^FYERS_(WEBSOCKET|REST)$/.test(String(q.source||"")))return null;
      return {symbol:String(symbol).toUpperCase(),price:num(q.lp),receivedAt:at,source:q.source,changePct:num(q.chp)};
    } catch(_){return null}
  }
  function remember() {
    const now=Date.now();
    state.symbols.slice(0,CFG.maxSymbols).forEach(symbol=>{
      const q=quoteFor(symbol);if(!q)return;
      const h=state.histories[symbol]||(state.histories[symbol]=[]);
      if(!h.length||h[h.length-1].receivedAt!==q.receivedAt)h.push(q);
      while(h.length>60||h.length&&now-h[0].receivedAt>30*60*1000)h.shift();
    });
  }
  function charges(turnover,side) {
    if(typeof w.KHAN_CCP_CHARGES==="function") {
      const c=w.KHAN_CCP_CHARGES(turnover,side);
      if(Number.isFinite(num(c)))return Math.max(0,num(c));
    }
    if(typeof w.KHAN_ESTIMATE_CHARGES==="function") {
      const c=w.KHAN_ESTIMATE_CHARGES(turnover,"Delivery",side);
      if(c&&Number.isFinite(num(c.total)))return Math.max(0,num(c.total));
    }
    if(typeof w.khanDeliveryCharges==="function") {
      const c=w.khanDeliveryCharges(turnover,side);
      if(c&&Number.isFinite(num(c.total)))return Math.max(0,num(c.total));
    }
    // Fallback mirrors the app's delivery charge schedule (brokerage + sell STT,
    // exchange/SEBI/GST + buy stamp duty); keep conservative.
    const brokerage=turnover*0.001, stt=side==="SELL"?turnover*0.001:0;
    const txn=turnover*0.0000322, sebi=turnover*0.000001;
    const stamp=side==="BUY"?turnover*0.00015:0;
    return brokerage+stt+txn+sebi+stamp+0.18*(txn+sebi);
  }
  function netAt(entry,exit,qty) {
    const buy=entry*qty,sell=exit*qty;
    return (exit-entry)*qty-charges(buy,"BUY")-charges(sell,"SELL");
  }
  function targetFor(entry,qty) {
    let lo=entry,hi=entry*1.25;
    if(netAt(entry,hi,qty)<CFG.minNetProfit)return null;
    for(let i=0;i<50;i++){
      const mid=(lo+hi)/2;
      if(netAt(entry,mid,qty)>=CFG.minNetProfit)hi=mid;else lo=mid;
    }
    const target=+hi.toFixed(2);
    return target<=entry*(1+CFG.maxTargetPct)?target:null;
  }
  function evaluate(symbol) {
    const q=quoteFor(symbol),h=state.histories[symbol]||[];
    if(!q||h.length<CFG.historySamples)return null;
    const prices=h.map(x=>x.price),recent=prices.slice(-CFG.historySamples);
    const high=Math.max.apply(null,recent),low=Math.min.apply(null,recent);
    if(!(high>0&&low>0))return null;
    const drawdown=(high-q.price)/high,recovery=(q.price-low)/low;
    const short=recent.slice(-5).reduce((a,b)=>a+b,0)/Math.min(5,recent.length);
    const prior=recent[recent.length-6]||recent[0];
    const momentum=prior>0?(q.price-prior)/prior:0;
    // Buy only after a meaningful pullback and a confirmed rebound; never catch
    // a falling knife or use stale/reference prices.
    if(drawdown<CFG.maxEntryDrawdownPct||recovery<CFG.minRecoveryPct||
       q.price<short||momentum<=0)return null;
    const qty=Math.max(1,Math.floor(state.quantity));
    const entry=q.price,target=targetFor(entry,qty);
    if(!target)return null;
    const buyCost=entry*qty+charges(entry*qty,"BUY");
    if(buyCost>state.capital)return null;
    return {symbol,entry,target,qty,buyCost,estimatedNetAtTarget:netAt(entry,target,qty),
      drawdownPct:drawdown*100,recoveryPct:recovery*100,
      quote:{...q,verified:true,mode:"PAPER_ONLY"},
      deliveryEligibleAt:Date.now()+CFG.settlementDays*24*60*60*1000,
      status:"PENDING_BUY",strategy:"PULLBACK_REBOUND",stopLoss:null};
  }
  function scan() {
    if(!state.running||!state.entriesEnabled||state.busy||Date.now()-state.lastScanAt<CFG.scanEveryMs)return null;
    state.lastScanAt=Date.now();state.busy=true;
    try {
      if(!w.KHAN_FYERS||typeof w.KHAN_FYERS.hasToken!=="function"||!w.KHAN_FYERS.hasToken()){
        status("FYERS token required. CARRY & COMPOUND PRO will not use reference prices.","TOKEN_REQUIRED");return null;
      }
      const feed=w.KHAN_LIVE_FEED_STATUS;
      if(!feed||!["STREAMING","REST_SNAPSHOT","PARTIAL_SNAPSHOT"].includes(feed.state)){
        status("Waiting for verified FYERS live feed. No paper BUY placed.","FEED_WAIT");return null;
      }
      remember();
      const held=new Set(state.openPositions.filter(p=>p.status==="OPEN").map(p=>p.symbol));
      const pool=state.mode==="MANUAL"?state.symbols: AUTO_UNIVERSE;
      const candidates=pool.filter(s=>!held.has(s)).map(evaluate).filter(Boolean)
        .sort((a,b)=>b.estimatedNetAtTarget-a.estimatedNetAtTarget);
      if(!candidates.length){status("No stock passed live pullback, rebound, capital and ₹200 net-profit checks. No trade placed.","NO_SIGNAL");return null}
      const candidate=candidates[0];
      emit("buy-candidate",{candidate});
      status("Verified delivery candidate ready for paper BUY: "+candidate.symbol,"BUY_CANDIDATE");
      return candidate;
    } finally {state.busy=false}
  }
  function registerBuy(position) {
    if(!position||!position.symbol||!position.quote||position.quote.verified!==true||
      Date.now()-num(position.quote.receivedAt)>CFG.maxQuoteAgeMs||
      position.status!=="PENDING_BUY")return false;
    if(state.openPositions.some(p=>p.id===position.id||p.symbol===position.symbol&&p.status==="OPEN"))return false;
    const p=Object.assign({},position,{id:position.id||"CCP"+Date.now(),status:"OPEN",
      boughtAt:Date.now(),deliveryEligibleAt:Date.now()+CFG.settlementDays*86400000,
      settlementDays:CFG.settlementDays,stopLoss:null,highestPrice:position.entry});
    state.openPositions.push(p);emit("position-opened",{position:p});return p;
  }
  function evaluateExits() {
    const exits=[];
    state.openPositions.forEach(p=>{
      if(p.status!=="OPEN")return;
      const q=quoteFor(p.symbol);if(!q)return;
      p.lastPrice=q.price;p.lastQuoteAt=q.receivedAt;p.highestPrice=Math.max(num(p.highestPrice)||p.entry,q.price);
      if(Date.now()<num(p.deliveryEligibleAt))return;
      const net=netAt(p.entry,q.price,p.qty);
      if(net<CFG.minNetProfit)return;
      const h=state.histories[p.symbol]||[];
      const prices=h.slice(-5).map(x=>x.price);
      const weakening=prices.length>=4&&prices[prices.length-1]<prices[0];
      if(q.price>=p.target||weakening){
        const exit={id:p.id,symbol:p.symbol,qty:p.qty,entry:p.entry,exitPrice:q.price,
          grossProfit:(q.price-p.entry)*p.qty,
          buyCharges:charges(p.entry*p.qty,"BUY"),sellCharges:charges(q.price*p.qty,"SELL"),
          netProfit:net,reason:q.price>=p.target?"NET_TARGET_REACHED":"MOMENTUM_WEAKENED",
          quote:{...q,verified:true,mode:"PAPER_ONLY"},status:"PENDING_SELL"};
        exits.push(exit);emit("sell-candidate",{exit});
      }
    });
    return exits;
  }
  function registerSell(exit) {
    const p=state.openPositions.find(x=>x.id===exit.id&&x.status==="OPEN");
    if(!p||!exit.quote||exit.quote.verified!==true||
      Date.now()-num(exit.quote.receivedAt)>CFG.maxQuoteAgeMs||
      netAt(p.entry,exit.exitPrice,p.qty)<CFG.minNetProfit)return false;
    p.status="EXITED";p.exitPrice=exit.exitPrice;p.netProfit=netAt(p.entry,exit.exitPrice,p.qty);
    p.exitReason=exit.reason;p.exitedAt=Date.now();
    emit("position-closed",{position:p});return p;
  }
  function restorePositions(positions) {
    state.openPositions=Array.isArray(positions)?positions.filter(p=>p&&p.status==="OPEN"&&p.symbol&&num(p.entry)>0&&num(p.qty)>0).map(p=>Object.assign({},p,{stopLoss:null})):[];
    return state.openPositions.length;
  }
  function start(options) {
    const o=options||{};
    state.mode=o.mode==="MANUAL"?"MANUAL":"AUTO";
    state.symbols=(Array.isArray(o.symbols)&&o.symbols.length?o.symbols:AUTO_UNIVERSE)
      .map(x=>String(x).toUpperCase().replace(/[^A-Z0-9&.-]/g,"")).filter(Boolean).slice(0,CFG.maxSymbols);
    state.capital=Math.max(0,num(o.capital)||0);
    if(Array.isArray(o.positions))restorePositions(o.positions);
    state.quantity=Math.max(1,Math.floor(num(o.quantity)||1));
    if(!state.capital){status("Set available paper capital before starting.","CAPITAL_REQUIRED");return false}
    state.entriesEnabled=o.entriesEnabled!==false;
    state.running=true;
    if(state.sampleTimer)clearInterval(state.sampleTimer);
    if(state.timer)clearInterval(state.timer);
    state.sampleTimer=setInterval(remember,CFG.sampleEveryMs);
    state.timer=setInterval(()=>{scan();evaluateExits()},CFG.scanEveryMs);
    remember();status("CARRY & COMPOUND PRO armed — delivery-only live paper scanner.","ARMED");
    return true;
  }
  function stop() {
    state.running=false;
    state.entriesEnabled=false;
    if(state.timer)clearInterval(state.timer);
    if(state.sampleTimer)clearInterval(state.sampleTimer);
    state.timer=state.sampleTimer=null;
    status("New entries stopped. Existing delivery positions remain monitored when restarted.","STOPPED");
  }
  function setEntriesEnabled(enabled){state.entriesEnabled=!!enabled;status(state.entriesEnabled?"New delivery entries enabled.":"New delivery entries paused; open positions are retained.",state.entriesEnabled?"ENTRIES_ENABLED":"ENTRIES_PAUSED");return state.entriesEnabled}
  function on(fn){if(typeof fn!=="function")return()=>{};state.listeners.add(fn);return()=>state.listeners.delete(fn)}
  w.KHAN_CARRY_COMPOUND_PRO=Object.freeze({
    config:CFG,autoUniverse:AUTO_UNIVERSE.slice(),start,stop,scan,remember,restorePositions,
    evaluateExits,registerBuy,registerSell,setEntriesEnabled,on,
    getState:()=>({running:state.running,entriesEnabled:state.entriesEnabled,busy:state.busy,mode:state.mode,
      symbols:state.symbols.slice(),capital:state.capital,quantity:state.quantity,
      openPositions:state.openPositions.map(p=>({...p})),lastScanAt:state.lastScanAt,lastStatus:state.lastStatus}),
    estimateNet:netAt,paperOnly:true,version:"1.0.0"
  });
})(window);
