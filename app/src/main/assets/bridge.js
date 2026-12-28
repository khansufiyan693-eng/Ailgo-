window.KhanBridge={algoReady:function(){return !!(window.KhanAlgoFeed&&window.KhanAlgoStrategy&&window.KhanAlgoRisk);}};
document.addEventListener("DOMContentLoaded",function(){
 var st=document.createElement("style");
 st.textContent=":root{color-scheme:light dark}*{opacity:1!important}@media(prefers-color-scheme:light){html,body{background:#f8fafc!important;color:#0f172a!important}body div,body section,body article{background-color:#ffffff!important;color:#0f172a!important}}@media(prefers-color-scheme:dark){html,body{background:#0b1220!important;color:#f8fafc!important}body div,body section,body article{background-color:#111827!important;color:#f8fafc!important}}";
 document.head.appendChild(st);
 function clean(){
  document.querySelectorAll("button,a,div,span").forEach(function(el){
   var t=(el.innerText||"").trim().replace(/\s+/g," ").toUpperCase();
   var r=el.getBoundingClientRect();
   if(t==="LOG OUT"||t==="LOGOUT")el.style.display="none";
   if(t.indexOf("INSTALL KHAN AI TRADER")===0&&el.children.length<8)el.style.display="none";
   if(t.indexOf("OPEN ALGO 1, 2 & 3")>-1&&el.children.length<6)el.style.display="none";
  });
 }
 setInterval(clean,700);clean();
 function go(name){
  var keys={Home:["HOME"],Watchlist:["WATCHLIST"],Algo:["ALGORITHMS","ALGO"],Orders:["ORDERS"],Portfolio:["PORTFOLIO"],Account:["ACCOUNT"]}[name];
  var els=[].slice.call(document.querySelectorAll("button,a,div,span"));
  var el=els.find(function(e){
   if(e.closest("#khan-bottom-nav"))return false;
   var t=(e.innerText||"").trim().replace(/\s+/g," ").toUpperCase();
   return keys.some(function(k){return t===k||t.indexOf(k)===0;});
  });
  if(el){var old=el.style.display;el.style.display="";el.click();setTimeout(function(){el.style.display=old;},300);}else alert(name+" screen abhi app mein nahi mili");
 }
 var bar=document.createElement("div");bar.id="khan-bottom-nav";
 bar.style.cssText="position:fixed;left:0;right:0;bottom:0;z-index:99999;display:flex;background:Canvas;color:CanvasText;border-top:1px solid #888;padding:8px 0";
 ["Home","Watchlist","Algo","Orders","Portfolio","Account"].forEach(function(name){
  var b=document.createElement("button");b.textContent=name;
  b.style.cssText="flex:1;background:none;border:0;color:inherit;font-size:11px;padding:8px 1px"+(name==="Algo"?";font-weight:700":"");
  b.onclick=function(){go(name);};bar.appendChild(b);
 });
 document.body.appendChild(bar);document.body.style.paddingBottom="76px";
});
