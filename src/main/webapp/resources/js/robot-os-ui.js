/* =========================================================
   LINGOPREP OS — UI CONTROLLER (CLOCK, VISOR EYES, FULLSCREEN, DRAWERS)
   Purely presentational: zero modifications to backend APIs or app state machines.
========================================================= */
(function () {
  "use strict";

  var REDUCED_MOTION = window.matchMedia
    ? window.matchMedia("(prefers-reduced-motion: reduce)")
    : null;

  function isReducedMotion() {
    return Boolean(REDUCED_MOTION && REDUCED_MOTION.matches);
  }

  /* ---------------------------------------------------------
     1. TOP STATUS BAR: REAL-TIME CLOCK, MODE LABEL, ACTIVE DOCK & FULLSCREEN
  --------------------------------------------------------- */
  function initStatusBarAndDock() {
    var clockEl = document.getElementById("rosClock");
    if (clockEl) {
      var updateClock = function () {
        var now = new Date();
        var hh = String(now.getHours()).padStart(2, "0");
        var mm = String(now.getMinutes()).padStart(2, "0");
        clockEl.textContent = hh + ":" + mm;
      };
      updateClock();
      window.setInterval(updateClock, 15000);
    }

    var path = window.location.pathname || "/";
    var modeTitleEl = document.getElementById("rosModeTitle");
    if (modeTitleEl) {
      if (path === "/" || path === "") {
        modeTitleEl.textContent = "Màn hình chờ";
      } else if (path.indexOf("/chat") === 0 || path.indexOf("/page/conversation/view/") === 0) {
        modeTitleEl.textContent = "Hội thoại trực tiếp";
      } else if (path.indexOf("/interview") === 0) {
        modeTitleEl.textContent = "Phỏng vấn trực tiếp";
      } else if (path.indexOf("/history") === 0 || path.indexOf("/page/conversation") === 0) {
        modeTitleEl.textContent = "Nhật ký phiên";
      }
    }

    // Ensure /history also highlights the Lịch sử dock button (main.js checks exact href)
    var navMenu = document.getElementById("lpNavMenu");
    if (navMenu && path === "/history") {
      navMenu.querySelectorAll("a.lp-nav-item").forEach(function (link) {
        var href = link.getAttribute("href");
        if (href === "/page/conversation" || href === "/history") {
          link.classList.add("is-active");
        }
      });
    }

    // Global Fullscreen button on Status Bar
    var fsBtn = document.getElementById("rosFullscreenBtn");
    if (fsBtn) {
      var syncFsIcon = function () {
        var active = Boolean(document.fullscreenElement);
        fsBtn.classList.toggle("is-active", active);
        fsBtn.setAttribute("aria-pressed", active ? "true" : "false");
        fsBtn.setAttribute("title", active ? "Thoát toàn màn hình" : "Toàn màn hình");
        fsBtn.setAttribute("aria-label", active ? "Thoát toàn màn hình" : "Toàn màn hình");
        var icon = fsBtn.querySelector("i");
        if (icon) {
          icon.className = active ? "bi bi-fullscreen-exit" : "bi bi-fullscreen";
        }
      };

      fsBtn.addEventListener("click", function () {
        if (!document.fullscreenElement) {
          var root = document.documentElement;
          if (root && typeof root.requestFullscreen === "function") {
            try {
              var p = root.requestFullscreen();
              if (p && typeof p.catch === "function") p.catch(function () {});
            } catch (_) {}
          }
        } else if (typeof document.exitFullscreen === "function") {
          try {
            var e = document.exitFullscreen();
            if (e && typeof e.catch === "function") e.catch(function () {});
          } catch (_) {}
        }
      });

      document.addEventListener("fullscreenchange", syncFsIcon);
      syncFsIcon();
    }
  }

  /* ---------------------------------------------------------
     2. SHARED NATURAL EYE BLINKING FOR ANY OLED VISOR
  --------------------------------------------------------- */
  function attachBlinkLoop(visorEl) {
    if (!visorEl) return;
    var timer = null;
    var resetTimer = null;

    function nextBlink() {
      if (timer) window.clearTimeout(timer);
      var wait = 3200 + Math.floor(Math.random() * 2800);
      timer = window.setTimeout(function () {
        var state = visorEl.getAttribute("data-state") || "ready";
        if (!isReducedMotion() && (state === "ready" || state === "listening")) {
          visorEl.classList.add("is-blinking");
          if (resetTimer) window.clearTimeout(resetTimer);
          resetTimer = window.setTimeout(function () {
            visorEl.classList.remove("is-blinking");
          }, 145);
        }
        nextBlink();
      }, wait);
    }

    nextBlink();
  }

  /* ---------------------------------------------------------
     3. STANDBY CONSOLE (/): EYE TRACKING, TAP REACTION & ROTATING GREETING
  --------------------------------------------------------- */
  function initStandbyConsole() {
    var visor = document.getElementById("rosStandbyVisor");
    if (!visor) return;

    attachBlinkLoop(visor);

    // Subtle pointer eye tracking inside visor bounds
    if (!isReducedMotion()) {
      document.addEventListener("pointermove", function (event) {
        var rect = visor.getBoundingClientRect();
        if (rect.width === 0 || rect.height === 0) return;
        var cx = rect.left + rect.width / 2;
        var cy = rect.top + rect.height / 2;
        var dx = (event.clientX - cx) / (window.innerWidth * 0.5);
        var dy = (event.clientY - cy) / (window.innerHeight * 0.5);
        var clampedX = Math.max(-1, Math.min(1, dx)) * 10;
        var clampedY = Math.max(-1, Math.min(1, dy)) * 6;
        visor.style.setProperty("--ros-look-x", clampedX.toFixed(1) + "px");
        visor.style.setProperty("--ros-look-y", clampedY.toFixed(1) + "px");
      }, { passive: true });
    }

    // Rotating greeting without repeating the last greeting
    var greetingEl = document.getElementById("rosStandbyGreeting");
    var greetings = [
      "Chào bạn. Chọn Phỏng vấn để luyện 4 câu theo khung STAR hoặc Trò chuyện nhanh để hỏi đáp ngay.",
      "Sẵn sàng luyện nói bằng Tiếng Việt, English, 日本語 hoặc 한국어.",
      "Bạn có thể chụp ảnh hoặc tải file CV trong Phòng phỏng vấn để robot hỏi sát dự án thực tế.",
      "Bấm vào ô Trò chuyện nhanh để hỏi đáp AI kết hợp tìm kiếm web theo thời gian thực.",
      "Mỗi câu trả lời phỏng vấn nên gọn dưới 2 phút rưỡi, có bối cảnh, hành động và kết quả rõ ràng."
    ];

    function pickNextGreeting() {
      var lastIdx = -1;
      try {
        lastIdx = Number(window.localStorage.getItem("lingoprep_standby_greeting_idx"));
      } catch (_) {}
      var candidates = [];
      for (var i = 0; i < greetings.length; i++) {
        if (i !== lastIdx) candidates.push(i);
      }
      var chosen = candidates[Math.floor(Math.random() * candidates.length)] || 0;
      try {
        window.localStorage.setItem("lingoprep_standby_greeting_idx", String(chosen));
      } catch (_) {}
      return greetings[chosen];
    }

    if (greetingEl) {
      greetingEl.textContent = pickNextGreeting();
    }

    // Friendly tap reaction on visor
    var tapTimer = null;
    visor.addEventListener("click", function () {
      visor.classList.add("is-happy-tap");
      if (greetingEl) {
        greetingEl.textContent = pickNextGreeting();
      }
      if (tapTimer) window.clearTimeout(tapTimer);
      tapTimer = window.setTimeout(function () {
        visor.classList.remove("is-happy-tap");
      }, 650);
    });
  }

  /* ---------------------------------------------------------
     4. CHAT CONSOLE (/chat): PASSIVE MINI VISOR SYNC + MOBILE DRAWER
  --------------------------------------------------------- */
  function initChatConsole() {
    var visor = document.getElementById("chatRobotVisor");
    var layout = document.getElementById("rosChatLayout");
    var drawerBtn = document.getElementById("rosChatDrawerBtn");

    if (drawerBtn && layout) {
      drawerBtn.addEventListener("click", function () {
        var open = layout.classList.toggle("is-drawer-open");
        drawerBtn.setAttribute("aria-expanded", open ? "true" : "false");
      });

      document.addEventListener("keydown", function (event) {
        if (event.key === "Escape" && layout.classList.contains("is-drawer-open")) {
          layout.classList.remove("is-drawer-open");
          drawerBtn.setAttribute("aria-expanded", "false");
        }
      });
    }

    if (!visor) return;
    attachBlinkLoop(visor);

    var micButton = document.getElementById("mic-button");
    var sendButton = document.getElementById("btnSendChat");
    var chatDisplay = document.getElementById("chatDisplayBox");
    var statusTextEl = document.getElementById("chatVisorStatusText");

    var LABELS = {
      ready: "Sẵn sàng hội thoại",
      listening: "Đang nghe giọng nói...",
      analyzing: "Đang suy nghĩ...",
      speaking: "Đang đọc phản hồi..."
    };

    function computeState() {
      if (micButton && micButton.classList.contains("recording")) {
        return "listening";
      }
      if (
        (micButton && micButton.disabled && /nhận diện/i.test(micButton.title || "")) ||
        (sendButton && sendButton.classList.contains("sending")) ||
        document.getElementById("robotTypingIndicator")
      ) {
        return "analyzing";
      }
      if (chatDisplay && chatDisplay.querySelector(".btn-speak .bi-stop-circle")) {
        return "speaking";
      }
      return "ready";
    }

    function syncState() {
      var next = computeState();
      if (visor.getAttribute("data-state") !== next) {
        visor.setAttribute("data-state", next);
        if (statusTextEl && LABELS[next]) {
          statusTextEl.textContent = LABELS[next];
        }
      }
    }

    var obs = new MutationObserver(syncState);
    if (micButton) {
      obs.observe(micButton, { attributes: true, attributeFilter: ["class", "disabled", "title", "aria-pressed"] });
    }
    if (sendButton) {
      obs.observe(sendButton, { attributes: true, attributeFilter: ["class", "disabled"] });
    }
    if (chatDisplay) {
      obs.observe(chatDisplay, { childList: true, subtree: true, attributes: true, attributeFilter: ["class", "title"] });
    }
    syncState();
  }

  /* ---------------------------------------------------------
     5. INTERVIEW CONSOLE (/interview): VISOR, DRAWER, FOCUS MODE & REPORT KPIs
  --------------------------------------------------------- */
  function initInterviewConsole() {
    var roomView = document.getElementById("ivRoomView");
    var reportView = document.getElementById("ivReportView");
    if (!roomView) return;

    var visor = document.getElementById("ivRobotBox");
    var roomGrid = roomView.querySelector(".iv-room-grid");
    var toggleLogBtn = document.getElementById("rsToggleLogBtn");
    var closeLogBtn = document.getElementById("rsCloseLogBtn");
    var focusBtn = document.getElementById("rsFocusModeBtn");
    var textModeBtn = document.getElementById("ivToggleTextModeBtn");
    var answerComposer = roomView.querySelector(".iv-answer-composer");
    var answerInput = document.getElementById("ivAnswerInput");

    attachBlinkLoop(visor);

    // Transcript drawer: visible side-by-side on >= 1280px, collapsed slide-over on smaller screens (1024x600)
    function setLogOpen(open) {
      if (!roomGrid) return;
      roomGrid.classList.toggle("is-log-collapsed", !open);
      if (toggleLogBtn) {
        toggleLogBtn.classList.toggle("is-active", open);
        toggleLogBtn.setAttribute("aria-expanded", open ? "true" : "false");
      }
    }

    setLogOpen(window.innerWidth >= 1280);

    if (toggleLogBtn) {
      toggleLogBtn.addEventListener("click", function () {
        if (!roomGrid) return;
        setLogOpen(roomGrid.classList.contains("is-log-collapsed"));
      });
    }

    if (closeLogBtn) {
      closeLogBtn.addEventListener("click", function () {
        setLogOpen(false);
      });
    }

    // Focus Mode for Live Studio
    var isFocus = false;
    function syncFocusUi() {
      if (!focusBtn) return;
      var span = focusBtn.querySelector("span");
      var icon = focusBtn.querySelector("i");
      focusBtn.setAttribute("aria-pressed", isFocus ? "true" : "false");
      if (span) span.textContent = isFocus ? "Thoát màn hình Robot" : "Màn hình Robot";
      if (icon) icon.className = isFocus ? "bi bi-fullscreen-exit" : "bi bi-display";
    }

    function setFocus(next) {
      isFocus = Boolean(next);
      document.body.classList.toggle("ros-focus-mode", isFocus);
      if (isFocus && window.innerWidth <= 1280) {
        setLogOpen(false);
      }
      syncFocusUi();
      if (isFocus && !document.fullscreenElement && document.documentElement.requestFullscreen) {
        try {
          var p = document.documentElement.requestFullscreen();
          if (p && p.catch) p.catch(function () {});
        } catch (_) {}
      } else if (!isFocus && document.fullscreenElement && document.exitFullscreen) {
        try {
          var e = document.exitFullscreen();
          if (e && e.catch) e.catch(function () {});
        } catch (_) {}
      }
    }

    if (focusBtn) {
      focusBtn.addEventListener("click", function () {
        setFocus(!isFocus);
      });
      syncFocusUi();
    }

    document.addEventListener("keydown", function (event) {
      if (event.key === "Escape" && isFocus) {
        setFocus(false);
      }
    });

    // Exit Focus Mode automatically if interview-studio.js switches from Live Studio to Report/Setup
    var stageObserver = new MutationObserver(function () {
      if (roomView.classList.contains("iv-hidden") && isFocus) {
        setFocus(false);
      }
    });
    stageObserver.observe(roomView, { attributes: true, attributeFilter: ["class"] });

    // Expandable text composer toggle
    if (textModeBtn && answerComposer) {
      textModeBtn.addEventListener("click", function () {
        var expanded = answerComposer.classList.toggle("is-text-expanded");
        textModeBtn.classList.toggle("is-active", expanded);
        if (expanded && answerInput) {
          window.setTimeout(function () { answerInput.focus(); }, 20);
        }
      });
    }

    // Passive sync of Report Telemetry KPI cards from interview-studio.js rendered DOM
    if (reportView) {
      var kpiFluency = document.getElementById("rosKpiFluency");
      var kpiWpm = document.getElementById("rosKpiWpm");
      var kpiFillers = document.getElementById("rosKpiFillers");
      var metricsSummary = document.getElementById("ivReportMetricsSummary");
      var starBars = document.getElementById("ivStarBars");

      function syncReportKpis() {
        if (metricsSummary) {
          var txt = metricsSummary.textContent || "";
          var wpmMatch = txt.match(/(\d+)\s*WPM/i);
          var fillerMatch = txt.match(/Từ đệm[^:]*:\s*(\d+)/i);
          if (kpiWpm && wpmMatch) kpiWpm.textContent = wpmMatch[1] + " WPM";
          if (kpiFillers && fillerMatch) kpiFillers.textContent = fillerMatch[1] + " lần";
        }
        if (starBars && kpiFluency) {
          var rows = starBars.querySelectorAll(".iv-bar-row");
          rows.forEach(function (row) {
            if (/trôi chảy/i.test(row.textContent || "")) {
              var val = row.querySelector(".iv-mono");
              if (val) kpiFluency.textContent = val.textContent;
            }
          });
        }
      }

      var repObs = new MutationObserver(syncReportKpis);
      if (metricsSummary) repObs.observe(metricsSummary, { childList: true, characterData: true, subtree: true });
      if (starBars) repObs.observe(starBars, { childList: true, subtree: true });
    }
  }

  document.addEventListener("DOMContentLoaded", function () {
    initStatusBarAndDock();
    initStandbyConsole();
    initChatConsole();
    initInterviewConsole();
  });
})();
