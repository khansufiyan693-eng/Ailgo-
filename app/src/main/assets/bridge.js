window.KhanBridge={algoReady:function(){return !!(window.KhanAlgoFeed&&window.KhanAlgoStrategy&&window.KhanAlgoRisk);}};
document.addEventListener("DOMContentLoaded",function(){
 var st=document.createElement("style");
 st.textContent=":root{color-scheme:light dark}*{opacity:1!important}@media(prefers-color-scheme:light){html,body{background:#f8fafc!important;color:#0f172a!important}}@media(prefers-color-scheme:dark){html,body{background:#0b1220!important;color:#f8fafc!important}}";
 document.head.appendChild(st);
 function clean(){
  document.querySelectorAll("button,a,div,span").forEach(function(el){
   var t=(el.innerText||"").trim().replace(/\s+/g," ").toUpperCase();
   var r=el.getBoundingClientRect();
   if(t==="LOG OUT"||t==="LOGOUT")el.style.display="none";
   if(t.indexOf("INSTALL KHAN AI TRADER")===0&&t.length<220&&r.height>0&&r.height<260)el.style.display="none";
   if(t.indexOf("OPEN ALGO 1, 2 & 3")>-1&&t.length<80&&r.height>0&&r.height<220)el.style.display="none";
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

/*KHAN_PAGES_V1*/
(function(){
function dk(){return matchMedia("(prefers-color-scheme: dark)").matches}
function page(t,b){
 var o=document.getElementById("khan-page");
 if(o)o.remove();
 var d=document.createElement("div");
 d.id="khan-page";
 d.style.cssText="position:fixed;left:0;right:0;top:0;bottom:64px;z-index:99990;overflow:auto;padding:18px;font-family:sans-serif;background:"+(dk()?"#111827":"#f8fafc")+";color:"+(dk()?"#fff":"#111");
 d.innerHTML="<h1>"+t+"</h1><div style='background:"+(dk()?"#1f2937":"#fff")+";border-radius:14px;padding:16px;margin-top:14px'>"+b+"</div>";
 document.body.appendChild(d);
}
function data(words){
 var h="";
 try{
  for(var i=0;i<localStorage.length;i++){
   var k=localStorage.key(i);
   for(var j=0;j<words.length;j++){
    if(k.toLowerCase().indexOf(words[j])>-1){
     h+="<p><b>"+k+"</b><br>"+String(localStorage.getItem(k)).slice(0,800)+"</p>";
     break;
    }
   }
  }
 }catch(e){}
 return h;
}
function open(n){
 if(n==="Home"){
  var o=document.getElementById("khan-page");
  if(o)o.remove();
  var e=document.querySelectorAll("button,a,div");
  for(var i=0;i<e.length;i++){
   var t=(e[i].innerText||"").trim();
   if(t.indexOf("Back to Home")>-1&&t.length<20){e[i].click();return}
  }
  window.scrollTo(0,0);return;
 }
 if(n==="Watchlist")page("Watchlist",data(["watch"])||"<p>Watchlist abhi khali hai.</p><p><b>NIFTY, BANKNIFTY, RELIANCE, TCS, INFY</b></p><p>Live price ke liye Fyers connect zaroori hai.</p>");
 if(n==="Orders")page("Orders",data(["order","trade"])||"<p>Abhi koi order nahi hai.</p>");
 if(n==="Portfolio")page("Portfolio",data(["position","holding","portfolio","pnl"])||"<p>Abhi koi open position ya holding nahi hai.</p>");
 if(n==="Account")page("Account",(data(["balance","wallet","fund"])||"<p>Available Balance yahan dikhega.</p>")+"<p>Fyers connect aur Logout sirf Account mein rahenge.</p>");
}
document.addEventListener("click",function(e){
 var b=e.target.closest?e.target.closest("#khan-bottom-nav button"):null;
 if(!b)return;
 var n=(b.innerText||"").trim();
 if(n==="Algo")return;
 e.preventDefault();e.stopPropagation();e.stopImmediatePropagation();
 open(n);
},true);
})();
