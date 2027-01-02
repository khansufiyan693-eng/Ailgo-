"use strict";
const assert = require("node:assert/strict");
const fs = require("node:fs");
const vm = require("node:vm");
const html = fs.readFileSync("app/src/main/assets/index.html", "utf8");

// FYERS-style Home structure: documented tabs, account summary, and Home sections.
for (const marker of [
  '"Create Your Own Indicators"',
  '"Write / Paste Script"',
  '"Create with FIA"',
  '"Plot on Smart Charts"',
  '"Quick Access"',
  '"Investment Products"',
  '"Discover Opportunities"',
  '"Webinars & Product Tutorials"',
  '"View Webinars →"',
  '"Product Tutorials →"',
  '"https://fyers.in/webinars"',
  '"https://fyers.in/product-guide/"',
  '"Resources & Account Tools"',
  '"Scalper"',
  '"Strategy Builder"',
  '"Automate"',
  '"Order Flow"',
  '"Smart Scripts"',
  '"Pledge"',
  '"Option Analytics"',
  '"Wealth View"',
  '"Refer & Earn"',
  '"API Dashboard"',
  'range=BE({sym:label})',
  'item.high&&item.low?"High "+w(item.high)+" • Low "+w(item.low):item.badge',
  'stock.logo+" • High "+w(stock.high)+" • Low "+w(stock.low):stock.logo',
  '"Market Recap by FIA • Not connected"',
  '"CRUDE OIL"',
  '"GOLD"',
  '"SILVER"',
  '"Exact FYERS contract mapping unavailable"',
]) assert.ok(html.includes(marker), "missing FYERS Home feature: " + marker);
assert.ok(!html.includes('homeOverviewTab==="ETFs"'), "Home ETF feed is no longer hidden behind a tab");

assert.ok(html.includes('[homeOverviewTab,setHomeOverviewTab]=z.useState("Indices"),[ku,Zf]=z.useState("Overview")'),
  "Home opens on the FYERS-style Overview tab");
assert.ok(html.includes('l==="HOME"&&i(wn,{children:[') && html.includes('l==="WATCHLIST"&&i("section"'),
  "Home-only market content and Watchlist page are separate render branches");
assert.ok(!html.includes("Rewards and Offers") && !html.includes("Refer and Earn"),
  "dead legacy Rewards/Refer cards are removed from Home");
const homeHeaderStart = html.indexOf('f==="main"&&l==="HOME"?t("header"');
const homeSectionStart = html.indexOf('l==="HOME"&&i("section"', homeHeaderStart);
assert.ok(homeHeaderStart >= 0 && homeSectionStart > homeHeaderStart, "Home header region found");
assert.ok(!html.slice(homeHeaderStart, homeSectionStart).includes('title:"Open Algos"') &&
          !html.slice(homeHeaderStart, homeSectionStart).includes('"aria-label":"Products"'),
  "Home header has no duplicate Algo shortcut; bottom Algo navigation remains");
assert.ok(!html.includes('"data-khan-home-algo-entry":"true"'),
  "Algo entry is removed from Home; bottom Algo navigation remains the entry point");
assert.ok(html.includes('id="khan-standard-light-ui-v1"'), "unified light theme stylesheet is installed");
assert.ok(!html.includes('homeOverviewTab==="Global"'), "unsupported Forex/global market segment is removed");
assert.ok(html.includes('liveAll.slice(0,5)'), "continuous Home feed includes live Indian stocks");
assert.ok(html.includes('label:"CRUDE OIL"') && html.includes('label:"GOLD"') && html.includes('label:"SILVER"'), "continuous Home feed includes supported MCX contracts");
assert.ok(html.includes('Verified ETF market data is not connected yet'), "ETF section clearly withholds unverified data");
assert.ok(!html.includes('MTF — Borrowing'), "Portfolio contains no borrowing or loan product");
assert.ok(html.includes("onTrade:ur") && html.includes('children:"BUY"') && html.includes('children:"SELL"'), "Home stock cards expose manual paper BUY and SELL controls");
assert.ok(html.includes('onClick:()=>trade&&trade(n.s,"BUY")') && html.includes('onClick:()=>trade&&trade(n.s,"SELL")'), "manual Home controls route through the existing fresh-FYERS-quote guarded paper order flow");
assert.ok(!html.includes('"aria-label":"FYERS Markets"'), "Home has no duplicate market-category tab strip above the feed");
assert.ok(!html.includes('"aria-label":"Market Overview segments"'), "Home market feed is continuous, not split into market tabs");
for (const section of ['ku==="Overview"&&i("section"', 'i("div",{className:"mt-3 divide-y divide-[#3b3e52]"', 'i("div",{className:"mt-3 divide-y divide-[#3b3e52]"']) {
  assert.ok(html.includes(section), "Continuous market section missing: " + section);
}
for (const removed of ['"HOLDINGS"', '"POSITIONS"', '"PAPER FUNDS"', '"Get 360° View of Your Paper Portfolio →"'])
  assert.ok(!html.slice(html.indexOf('l==="HOME"&&i("section"'), html.indexOf('l==="WATCHLIST"&&i("section"')).includes(removed), "removed Home shortcut: " + removed);
// FYERS-style Watchlist sections and documented personal-list capacity.
for (const marker of [
  '["mywatchlist","Readymade","Smart Watchlist","Options","Seen"]',
  'qe==="Readymade"',
  'qe==="Smart Watchlist"',
  '"My Screeners"',
  '"Portfolio"',
  '"☆ Pin"',
  '"★ Pinned"',
  '"Clear"',
  '"Delete"',
  '"Technicals"',
  '"Fundamentals"',
  '"Shareholdings"',
  '"Corporate Details"',
  '"News"',
  '"Market Depth • Not connected"',
  '"Baskets • Not connected"',
  '"Maximum 250 instruments per watchlist."',
  'Only fresh FYERS quotes are shown.',
  'No saved screeners yet'
]) assert.ok(html.includes(marker), "missing Watchlist feature: " + marker);
// Adding an instrument to My Watchlist must also request its FYERS live subscription.
const watchAddStart = html.indexOf('let liveSymbol=khanFyersSymbolForInstrument(x.s);');
const watchAddEnd = html.indexOf('setWatchAddSearch("")', watchAddStart);
assert.ok(watchAddStart >= 0 && watchAddEnd > watchAddStart, "My Watchlist add handler found");
assert.ok(html.slice(watchAddStart, watchAddEnd).includes('if(liveSymbol)khanSubscribeSymbol(liveSymbol)'),
  "newly added watchlist instruments are subscribed to the FYERS live feed");

// Verify each primary page has its own render branch and essential page controls.
for (const marker of [
  'l==="ORDERS"&&i("section"',
  '"All","Executed","Rejected","Pending","Cancelled"',
  'l==="PORTFOLIO"&&i("section"',
  '"AVAILABLE PAPER BALANCE"',
  '"HOLDINGS MARKET VALUE"',
  'R0=Nf.reduce((e,c)=>e+c.qty*(Number(khanQuoteForSymbol(c.symbol)?.lp)||Number(c.price)||0),0)',
  'khanFreshPositionPrice(b)||Number(b.price||0)',
  'children:w(Qn.reduce((a,b)=>a+((khanFreshPositionPrice(b)||Number(b.price||0))-Number(b.avg||0))*Number(b.qty||0),0))',
  'l==="ACCOUNT"&&i("section"',
  '"FYERS LIVE DATA TOKEN"',
  '"PASTE FYERS ACCESS TOKEN"',
  'f==="algoHub"&&i("section"',
  '"EASY ALGO SETUP"',
  '"Choose one Algo. Follow its 3 simple steps. Strategy rules remain unchanged."',
  '"Budget → Auto Scan / Manual Select → Lots → Start"',
  '"Choose product → Auto / Manual stocks → Budget + Quantity → Start"',
  '"Auto / Manual → Delivery stocks → Separate budget + Quantity → Start"',
  'Connect today\'s FYERS token in Account → FYERS LIVE DATA TOKEN.',
  'khanOpenMainTab("ACCOUNT")',
  'id:"algo1-budget"',
  'id:"algo1-selection"',
  'id:"algo1-settings"',
  'id:"algo2-product"',
  'id:"algo2-stocks"',
  'id:"algo2-budget"',
  'id:"algo3-budget"',
  'id:"algo3-stocks"',
  'id:"algo3-quantity"',
  'scrollIntoView({behavior:"smooth",block:"start"})',
  'id:"algo1-start-control"',
  'id:"algo2-start-control"',
  'id:"algo3-start-control"',
  'document.getElementById("algo1-start-control")?.scrollIntoView({behavior:"smooth",block:"start"})',
  'document.getElementById("algo2-start-control")?.scrollIntoView({behavior:"smooth",block:"start"})',
  'document.getElementById("algo3-start-control")?.scrollIntoView({behavior:"smooth",block:"start"})',
]) assert.ok(html.includes(marker), "missing primary page feature: " + marker);

assert.ok(!html.includes("Maximum 5 watchlists allowed") &&
          !html.includes("Maximum 50 instruments per watchlist") &&
          !html.includes("saved.slice(0,5)"),
  "legacy watchlist caps are removed");
assert.ok(!html.includes("onPointerUp:(event)=>khanHandleNavPress(e,event)") &&
          html.includes("onClick:(event)=>khanHandleNavPress(e,event)"),
  "bottom navigation uses one click handler to avoid duplicate Android navigation events");
assert.ok(!html.includes("onClick:o0,onPointerDown:o0"),
  "Profile button uses one click handler");

// Execute the actual main-tab router with isolated state to verify each destination.
const start = html.indexOf("khanOpenMainTab=(tab)=>{");
const end = html.indexOf("},khanHandleNavPress=", start);
assert.ok(start >= 0 && end > start, "main-tab router source found");
const routerSource = html.slice(start, end + 1);
let selectedTab = "", selectedScreen = "", orderTab = "";
const navStackRef = { current: { stack: ["detail"], current: "detail" } };
const sandbox = {
  navStackRef,
  window: { scrollTo() {}, __KHAN_NAV_STACK__: null, __KHAN_SET_SCREEN__: null },
  setScreenState: value => { selectedScreen = value; },
  r: value => { selectedTab = value; },
  Pu: () => {},
  Uu: value => { orderTab = value; },
  String
};
vm.createContext(sandbox);
vm.runInContext("var " + routerSource + ";", sandbox);
for (const tab of ["HOME", "WATCHLIST", "ORDERS", "PORTFOLIO", "ACCOUNT"]) {
  selectedTab = ""; selectedScreen = "";
  sandbox.khanOpenMainTab(tab);
  assert.equal(selectedTab, tab, tab + " tab selected");
  assert.equal(selectedScreen, "main", tab + " main screen selected");
  assert.deepEqual(Array.from(navStackRef.current.stack), [], tab + " clears stale navigation stack");
  assert.equal(navStackRef.current.current, "main", tab + " resets navigation root");
}
assert.equal(orderTab, "ORDERS", "Orders opens on the Orders subtab");
selectedTab = "unchanged";
sandbox.khanOpenMainTab("NOT_A_TAB");
assert.equal(selectedTab, "unchanged", "unknown destinations are ignored");

assert.ok(html.includes('window.khanCloudLoadError=(m)=>{stopCloudWatchdog();setPhase("error");'), "Firestore read failures are handled immediately instead of waiting for the UI watchdog");
assert.ok(html.includes("window.khanCloudStateSaved=()=>{window.KHAN_CLOUD_SAVE_STATUS=\"saved\";}"), "successful Firestore saves are acknowledged by the WebView");
assert.ok(html.includes("window.khanCloudLoadError=null;window.khanCloudStateSaved=null;"), "cloud callbacks are cleaned up when the auth gate unmounts");
assert.ok(html.includes('if(!x||!x.n||!x.v||String(x.s||"").toLowerCase()!=="ok")return;'), "only FYERS per-symbol successful quote rows can update live prices");
assert.ok(html.includes('lastTradeTime:Number(x.v.tt)||0'), "FYERS exchange trade timestamp is retained separately from local receipt time");
assert.ok(html.includes('Number(quote.lastTradeTime)<=0)return;const stamp=Number(quote.lastTradeTime)'), "chart ticks never invent a timestamp when FYERS omits exchange trade time");
assert.ok(html.includes("scans eligible stocks and enters only after fresh FYERS quote, trend, volume and price-action checks pass."), "Algo 3 status describes its active signal-gated scanner");
assert.ok(html.includes("KHAN_IN_APP_UPDATER"), "in-app updater script exists");
assert.ok(html.includes('KHAN_REGISTER_ACCOUNT_PANEL("app-update",card)'), "updater mounts in Account");
console.log("FYERS Home, navigation and in-app updater checks passed.");
