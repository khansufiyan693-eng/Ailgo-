window.KhanBridge={algoReady:function(){return !!(window.KhanAlgoFeed&&window.KhanAlgoStrategy&&window.KhanAlgoRisk);}};
document.addEventListener("DOMContentLoaded",function(){
  var st=document.createElement("style");
  st.textContent=":root{color-scheme:light dark}@media(prefers-color-scheme:dark){html,body{background:#0b1220!important;color:#f8fafc!important}}@media(prefers-color-scheme:light){html,body{background:#ffffff!important;color:#0f172a!important}}";
  document.head.appendChild(st);
  function clean(){
    document.querySelectorAll("button,a,div,span").forEach(function(el){
      var t=(el.innerText||"").trim(),r=el.getBoundingClientRect();
      if((t==="Logout"||t==="Log out")&&r.top<140)el.style.display="none";
      if((t==="Light"||t==="Dark"||t==="Theme")&&r.top<200)el.style.display="none";
    });
  }
  setInterval(clean,800);clean();
  function go(name){
    var els=[].slice.call(document.querySelectorAll("button,a,div,span"));
    var el=els.find(function(e){return (e.innerText||"").trim().toLowerCase()===name.toLowerCase()&&!e.closest("#khan-bottom-nav");});
    if(el)el.click();else alert(name+" screen abhi app mein nahi mili");
  }
  var bar=document.createElement("div");bar.id="khan-bottom-nav";
  bar.style.cssText="position:fixed;left:0;right:0;bottom:0;z-index:99999;display:flex;background:Canvas;color:CanvasText;border-top:1px solid #888;padding:8px 0";
  ["Home","Watchlist","Algo","Orders","Account"].forEach(function(name){
    var b=document.createElement("button");b.textContent=name;
    b.style.cssText="flex:1;background:none;border:0;color:inherit;font-size:13px;padding:8px 2px"+(name==="Algo"?";font-weight:700":"");
    b.onclick=function(){go(name);};bar.appendChild(b);
  });
  document.body.appendChild(bar);document.body.style.paddingBottom="76px";
});
