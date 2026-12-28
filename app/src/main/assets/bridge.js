(function () {
  "use strict";

  // The primary React navigation already lives in index.html.
  // Do not inject a second navigation bar or intercept its click events.
  // Keep only the readiness bridge used by the existing Algo integration.
  window.KhanBridge = {
    algoReady: function () {
      return !!(
        window.KhanAlgoFeed &&
        window.KhanAlgoStrategy &&
        window.KhanAlgoRisk
      );
    }
  };
})();
