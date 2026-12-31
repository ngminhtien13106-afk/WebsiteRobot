/* Synchronous theme initialization: runs in <head> before first paint to prevent FOUC. */
(function () {
  "use strict";
  try {
    var saved = window.localStorage.getItem("lingoprep-theme");
    if (saved === "dark") {
      document.documentElement.setAttribute("data-theme", "dark");
    } else {
      document.documentElement.removeAttribute("data-theme");
    }
  } catch (_) {
    // Ignore storage access errors in restricted browsing contexts.
  }
})();
