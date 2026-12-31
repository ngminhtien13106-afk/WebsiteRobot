/* Navbar Light / Dark mode toggle & cross-tab synchronization. */
(function () {
  "use strict";

  var STORAGE_KEY = "lingoprep-theme";
  var TRANSITION_CLASS = "lp-theme-transitioning";
  var TRANSITION_DURATION_MS = 180;
  var transitionTimer = null;

  function readStoredTheme() {
    try {
      return window.localStorage.getItem(STORAGE_KEY) === "dark" ? "dark" : "light";
    } catch (_) {
      return document.documentElement.getAttribute("data-theme") === "dark" ? "dark" : "light";
    }
  }

  function writeStoredTheme(theme) {
    try {
      window.localStorage.setItem(STORAGE_KEY, theme);
    } catch (_) {
      // Ignore quota / restricted storage errors.
    }
  }

  function syncToggleButtons(theme) {
    var isDark = theme === "dark";
    var label = isDark ? "Chuyển sang nền sáng" : "Chuyển sang nền tối";
    var buttons = document.querySelectorAll("#lpThemeToggle, [data-lp-theme-toggle]");
    buttons.forEach(function (btn) {
      btn.setAttribute("aria-label", label);
      btn.setAttribute("title", label);
      btn.setAttribute("aria-pressed", isDark ? "true" : "false");
    });
  }

  function applyTheme(theme, withTransition) {
    var root = document.documentElement;
    var isDark = theme === "dark";

    if (withTransition) {
      root.classList.add(TRANSITION_CLASS);
      if (transitionTimer) {
        window.clearTimeout(transitionTimer);
      }
      transitionTimer = window.setTimeout(function () {
        root.classList.remove(TRANSITION_CLASS);
        transitionTimer = null;
      }, TRANSITION_DURATION_MS);
    }

    if (isDark) {
      root.setAttribute("data-theme", "dark");
    } else {
      root.removeAttribute("data-theme");
    }

    syncToggleButtons(theme);
  }

  document.addEventListener("DOMContentLoaded", function () {
    // Re-sync after all page scripts register/run DOMContentLoaded handlers.
    var initialTheme = readStoredTheme();
    applyTheme(initialTheme, false);

    var buttons = document.querySelectorAll("#lpThemeToggle, [data-lp-theme-toggle]");
    buttons.forEach(function (btn) {
      btn.addEventListener("click", function () {
        var current = document.documentElement.getAttribute("data-theme") === "dark" ? "dark" : "light";
        var next = current === "dark" ? "light" : "dark";
        writeStoredTheme(next);
        applyTheme(next, true);
      });
    });
  });

  window.addEventListener("storage", function (event) {
    if (event.key !== STORAGE_KEY && event.key !== null) {
      return;
    }
    var next = event.newValue === "dark" ? "dark" : "light";
    applyTheme(next, true);
  });
})();
