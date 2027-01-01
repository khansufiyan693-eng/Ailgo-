const fs = require('fs');
const assert = require('assert');
const html = fs.readFileSync('app/src/main/assets/index.html', 'utf8');
const css = html.match(/<style id="khan-dhan-inspired-ux-v1">([\s\S]*?)<\/style>/);
assert(css, 'Shared mobile UX stylesheet must be embedded');
assert(html.includes('id="khan-standard-light-ui-v1"'), 'Unified light theme stylesheet must be embedded');
const allCss = html.split('<style').slice(1).map(block => block.slice(block.indexOf('>') + 1, block.indexOf('</style>'))).join('\n');
for (const token of [
  '#root main{width:100%;max-width:900px',
  '.khan-algo-hub{background:linear-gradient',
  '#root nav[aria-label="Trading navigation"]',
  '#root .khan-algo-screen input',
  ':focus-visible',
  'prefers-reduced-motion'
]) assert(css[1].includes(token), 'Missing UX rule: ' + token);
for (const tab of ['HOME','WATCHLIST','ALGO','ORDERS','PORTFOLIO','ACCOUNT']) {
  assert(html.includes('label:"' + tab + '"'), 'Missing bottom navigation tab: ' + tab);
}
for (const route of ['l==="HOME"','l==="WATCHLIST"','l==="ORDERS"','l==="PORTFOLIO"','l==="ACCOUNT"','f==="algoHub"','f==="tradeChart"']) {
  assert(html.includes(route), 'Missing primary screen route: ' + route);
}
for (const id of ['algo1-start-control','algo2-start-control','algo3-start-control']) {
  assert(html.includes('id:"' + id + '"'), 'Missing Algo start control: ' + id);
}
for (const screen of ['khan-dhan-watchlist','khan-dhan-orders','khan-dhan-portfolio','khan-dhan-account']) {
  assert(html.includes(screen), 'Missing unified Dhan-style screen: ' + screen);
}
for (const token of [
  'Unified Dhan-style dark trading workspace',
  '#root main>.khan-dhan-screen{display:block!important;visibility:visible!important;opacity:1!important;min-height:calc(100dvh - 126px)',
  '#root main>.khan-dhan-screen input:not([type=checkbox])',
  '#root main>.khan-dhan-watchlist>label:first-child',
  '#root main>.khan-dhan-screen button:focus-visible',
  '#root nav[aria-label="Trading navigation"]{background:rgba(7,19,41,.97)!important;border-top:'
]) assert(allCss.includes(token), 'Missing shared screen UX rule: ' + token);
assert(html.includes('aria-label":"App screen brightness"'), 'App brightness slider missing');
assert(html.includes('khan_ai_trader_brightness'), 'Brightness preference must persist');
assert(html.includes('id="khan-primary-screens-and-home-contrast-v2"'), 'Primary screen and Home contrast hardening missing');
assert(allCss.includes('#root .khan-dhan-screen'), 'Primary screens must be visible independent of wrapper depth');
const lightStart = html.indexOf('<style id="khan-standard-light-ui-v1">');
const lightEnd = html.indexOf('</style>', lightStart);
const lightCss = html.slice(lightStart, lightEnd);
for (const token of ['#root .khan-home-dark,#root main .khan-home-dark{background:#f8fafc!important;color:#142033!important', '#root .khan-algo-hub{background:#f8fafc!important;color:#142033!important', '#root main>.khan-dhan-screen,#root .khan-dhan-screen{background:#f8fafc!important;color:#142033!important', '#root nav[aria-label="Trading navigation"]{background:rgba(255,255,255,.98)!important']) {
  assert(lightCss.includes(token), 'Unified light theme missing rule: ' + token);
}
assert(!lightCss.includes('background:#071329!important'), 'Final light theme must not reintroduce dark screen backgrounds');
assert(html.includes('--khan-screen-brightness'), 'Brightness variable must be applied to app UI');
assert(allCss.includes('#root main>.khan-dhan-screen{display:block!important;visibility:visible!important;opacity:1!important;'), 'Primary destination visibility fallback missing');
assert(allCss.includes('#root .khan-algo-hub>div:nth-child(3)>div:nth-child(2){display:none!important;}'), 'Repeated Algo quick-link row must be suppressed');
const watchlistStart = html.indexOf('l==="WATCHLIST"&&i("section"');
const watchlistEnd = html.indexOf('l==="ORDERS"&&i("section"', watchlistStart);
assert(watchlistStart >= 0 && watchlistEnd > watchlistStart, 'Watchlist route bounds missing');
assert(!html.slice(watchlistStart, watchlistEnd).includes('children:nv'), 'Repeated Home market ticker must not render again in Watchlist');
assert(html.includes('PAPER TRADING ONLY • NO REAL ORDERS'), 'Paper-only safety label missing');
console.log('Mobile UX contract passed: six fixed destinations, Algo controls, chart route, touch styles and unified light theme.');
