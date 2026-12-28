window.KhanBridge={algoReady:function(){return !!(window.KhanAlgoFeed&&window.KhanAlgoStrategy&&window.KhanAlgoRisk);}};
(function(){
  var st=document.createElement("style");
  st.textContent=":root{color-scheme:light dark}html,body{margin:0;min-height:100%}@media(prefers-color-scheme:dark){html,body{background:#0b1220!important;color:#f8fafc!important}}@media(prefers-color-scheme:light){html,body{background:#ffffff!important;color:#0f172a!important}}";
  document.head.appendChild(st);
  function clean(){
    document.querySelectorAll("button,a,div,span").forEach(function(el){
      var t=(el.innerText||"").trim();
      var r=el.getBoundingClientRect();
      if((t==="Logout"||t==="Log out")&&r.top<140) el.style.display="none";
      if((t==="Light"||t==="Dark"||t==="Theme"||t==="Light / Dark")&&r.top<200) el.style.display="none";
    });
  }
  setInterval(clean,800); clean();
})();
