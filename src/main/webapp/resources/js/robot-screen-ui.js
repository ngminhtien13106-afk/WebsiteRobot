/* =========================================================
   LINGOPREP — ROBOT SCREEN UI CONTROLLER (PURE PRESENTATION)
   - Natural eye-blink cycle for OLED Robot Face Visor (respects reduced motion)
   - /interview Live Studio: Robot Focus (Fullscreen) Mode, Transcript drawer toggle,
     expandable text composer toggle
   - /chat: Synchronizes Mini OLED Visor state via passive DOM observation + Focus Mode
   Zero modifications to interview/chat business logic or API calls.
========================================================= */
(function () {
  "use strict";

  var REDUCED_MOTION_QUERY = window.matchMedia
    ? window.matchMedia("(prefers-reduced-motion: reduce)")
    : null;

  function prefersReducedMotion() {
    return Boolean(REDUCED_MOTION_QUERY && REDUCED_MOTION_QUERY.matches);
  }

  /* ---------------------------------------------------------
     1. NATURAL PERIODIC BLINKING FOR ROBOT VISOR EYES
  --------------------------------------------------------- */
  function attachBlinkLoop(visorEl) {
    if (!visorEl) return;
    var blinkTimeout = null;
    var unblinkTimeout = null;

    function scheduleNextBlink() {
      if (blinkTimeout) window.clearTimeout(blinkTimeout);
      // Natural interval: 3.4s – 6.2s
      var delay = 3400 + Math.floor(Math.random() * 2800);
      blinkTimeout = window.setTimeout(function () {
        var state = visorEl.getAttribute("data-state") || "ready";
        // Avoid blinking during active speech smile or reduced motion
        if (!prefersReducedMotion() && (state === "ready" || state === "listening")) {
          visorEl.classList.add("is-blinking");
          if (unblinkTimeout) window.clearTimeout(unblinkTimeout);
          unblinkTimeout = window.setTimeout(function () {
            visorEl.classList.remove("is-blinking");
          }, 145);
        }
        scheduleNextBlink();
      }, delay);
    }

    scheduleNextBlink();
  }

  /* ---------------------------------------------------------
     2. FULLSCREEN FOCUS MODE HELPER (SAFE FALLBACK)
  --------------------------------------------------------- */
  function createFocusController(toggleBtn, options) {
    if (!toggleBtn) return null;
    var opts = options || {};
    var isFocus = false;

    function syncButtonUi() {
      var labelSpan = toggleBtn.querySelector("span");
      var iconEl = toggleBtn.querySelector("i");
      if (isFocus) {
        toggleBtn.classList.add("is-active");
        toggleBtn.setAttribute("aria-pressed", "true");
        toggleBtn.setAttribute("title", "Thoát chế độ màn hình Robot (Esc)");
        toggleBtn.setAttribute("aria-label", "Thoát chế độ màn hình Robot");
        if (labelSpan) labelSpan.textContent = "Thoát màn hình Robot";
        if (iconEl) iconEl.className = "bi bi-fullscreen-exit";
      } else {
        toggleBtn.classList.remove("is-active");
        toggleBtn.setAttribute("aria-pressed", "false");
        toggleBtn.setAttribute("title", "Bật chế độ màn hình Robot toàn màn hình");
        toggleBtn.setAttribute("aria-label", "Chế độ màn hình Robot");
        if (labelSpan) labelSpan.textContent = "Màn hình Robot";
        if (iconEl) iconEl.className = "bi bi-display";
      }
    }

    function enterFocus() {
      if (isFocus) return;
      isFocus = true;
      document.body.classList.add("rs-focus-mode");
      syncButtonUi();
      if (typeof opts.onEnter === "function") opts.onEnter();

      var root = document.documentElement;
      if (root && typeof root.requestFullscreen === "function" && !document.fullscreenElement) {
        try {
          var req = root.requestFullscreen();
          if (req && typeof req.catch === "function") {
            req.catch(function () {
              // Fullscreen API may be blocked in embedded/headless views; CSS Focus Mode still works.
            });
          }
        } catch (_) {
          // Graceful fallback to CSS Focus Mode.
        }
      }
    }

    function exitFocus() {
      if (!isFocus) return;
      isFocus = false;
      document.body.classList.remove("rs-focus-mode");
      syncButtonUi();
      if (typeof opts.onExit === "function") opts.onExit();

      if (document.fullscreenElement && typeof document.exitFullscreen === "function") {
        try {
          var ex = document.exitFullscreen();
          if (ex && typeof ex.catch === "function") {
            ex.catch(function () {});
          }
        } catch (_) {}
      }
    }

    toggleBtn.addEventListener("click", function () {
      if (isFocus) exitFocus();
      else enterFocus();
    });

    document.addEventListener("keydown", function (event) {
      if (event.key === "Escape" && isFocus) {
        exitFocus();
      }
    });

    document.addEventListener("fullscreenchange", function () {
      if (!document.fullscreenElement && isFocus) {
        // Keep sync when user exits native fullscreen via browser Esc
        isFocus = false;
        document.body.classList.remove("rs-focus-mode");
        syncButtonUi();
        if (typeof opts.onExit === "function") opts.onExit();
      }
    });

    syncButtonUi();
    return {
      enter: enterFocus,
      exit: exitFocus,
      isActive: function () { return isFocus; }
    };
  }

  /* ---------------------------------------------------------
     3. /interview LIVE STUDIO CONTROLLER
  --------------------------------------------------------- */
  function initInterviewScreen() {
    var roomView = document.getElementById("ivRoomView");
    if (!roomView) return;

    var visorBox = document.getElementById("ivRobotBox");
    var roomGrid = roomView.querySelector(".iv-room-grid");
    var toggleLogBtn = document.getElementById("rsToggleLogBtn");
    var closeLogBtn = document.getElementById("rsCloseLogBtn");
    var focusBtn = document.getElementById("rsFocusModeBtn");
    var textModeBtn = document.getElementById("ivToggleTextModeBtn");
    var answerComposer = roomView.querySelector(".iv-answer-composer");
    var answerInput = document.getElementById("ivAnswerInput");

    attachBlinkLoop(visorBox);

    // Track when #ivRoomView is visible to activate 100dvh Stage Layout without affecting #ivSetupView or #ivReportView
    function syncRoomBodyClass() {
      var isRoomVisible = !roomView.classList.contains("iv-hidden");
      document.body.classList.toggle("rs-room-active", isRoomVisible);
      if (!isRoomVisible && focusCtrl && focusCtrl.isActive()) {
        focusCtrl.exit();
      }
    }

    // Collapsible Transcript Drawer (auto-collapsed on compact screens <= 1120px so robot face dominates)
    function setLogOpen(open) {
      if (!roomGrid) return;
      roomGrid.classList.toggle("is-log-collapsed", !open);
      if (toggleLogBtn) {
        toggleLogBtn.classList.toggle("is-active", open);
        toggleLogBtn.setAttribute("aria-expanded", open ? "true" : "false");
        toggleLogBtn.setAttribute("title", open ? "Ẩn cột diễn biến" : "Hiện cột diễn biến");
      }
    }

    var defaultLogOpen = window.innerWidth > 1120;
    setLogOpen(defaultLogOpen);

    if (toggleLogBtn) {
      toggleLogBtn.addEventListener("click", function () {
        if (!roomGrid) return;
        var currentlyOpen = !roomGrid.classList.contains("is-log-collapsed");
        setLogOpen(!currentlyOpen);
      });
    }

    if (closeLogBtn) {
      closeLogBtn.addEventListener("click", function () {
        setLogOpen(false);
      });
    }

    // Focus Mode controller: collapse transcript drawer on compact screens when entering focus mode
    var focusCtrl = createFocusController(focusBtn, {
      onEnter: function () {
        if (window.innerWidth <= 1280) {
          setLogOpen(false);
        }
      }
    });

    // Expandable text composer toggle when clicking existing "Gõ văn bản" button
    if (textModeBtn && answerComposer) {
      textModeBtn.addEventListener("click", function () {
        var expanded = answerComposer.classList.toggle("is-text-expanded");
        textModeBtn.classList.toggle("is-active", expanded);
        if (expanded && answerInput) {
          window.setTimeout(function () {
            answerInput.focus();
          }, 20);
        }
      });
    }

    // Observe #ivRoomView class changes from interview-studio.js showStage()
    var roomObserver = new MutationObserver(syncRoomBodyClass);
    roomObserver.observe(roomView, { attributes: true, attributeFilter: ["class"] });
    syncRoomBodyClass();
  }

  /* ---------------------------------------------------------
     4. /chat MINI ROBOT VISOR + FOCUS MODE
  --------------------------------------------------------- */
  function initChatScreen() {
    var chatVisor = document.getElementById("chatRobotVisor");
    if (!chatVisor) return;

    attachBlinkLoop(chatVisor);

    var focusBtn = document.getElementById("chatRobotFocusBtn");
    createFocusController(focusBtn);

    var micButton = document.getElementById("mic-button");
    var sendButton = document.getElementById("btnSendChat");
    var chatDisplay = document.getElementById("chatDisplayBox");
    var statusTextEl = document.getElementById("chatVisorStatusText");

    var STATE_COPY = {
      ready: "Trò chuyện tự do đa ngôn ngữ, tự động tra cứu kho tri thức khi cần",
      listening: "Đang lắng nghe giọng nói của bạn...",
      analyzing: "Đang phân tích câu hỏi và tra cứu tri thức...",
      speaking: "Đang đọc phản hồi bằng giọng nói..."
    };

    function computeChatVisorState() {
      // 1. Listening via Mic
      if (micButton && micButton.classList.contains("recording")) {
        return "listening";
      }
      // 2. Processing Whisper STT or waiting for Ollama/Web Search response
      if (
        (micButton && micButton.disabled && /nhận diện/i.test(micButton.title || "")) ||
        (sendButton && sendButton.classList.contains("sending")) ||
        document.getElementById("robotTypingIndicator")
      ) {
        return "analyzing";
      }
      // 3. Speaking TTS (replay or auto-speak active button shows bi-stop-circle)
      if (chatDisplay && chatDisplay.querySelector(".btn-speak .bi-stop-circle")) {
        return "speaking";
      }
      return "ready";
    }

    function syncChatVisorState() {
      var nextState = computeChatVisorState();
      if (chatVisor.getAttribute("data-state") !== nextState) {
        chatVisor.setAttribute("data-state", nextState);
        if (statusTextEl && STATE_COPY[nextState]) {
          statusTextEl.textContent = STATE_COPY[nextState];
        }
      }
    }

    var observer = new MutationObserver(syncChatVisorState);
    if (micButton) {
      observer.observe(micButton, { attributes: true, attributeFilter: ["class", "disabled", "title", "aria-pressed"] });
    }
    if (sendButton) {
      observer.observe(sendButton, { attributes: true, attributeFilter: ["class", "disabled"] });
    }
    if (chatDisplay) {
      observer.observe(chatDisplay, { childList: true, subtree: true, attributes: true, attributeFilter: ["class", "title"] });
    }

    syncChatVisorState();
  }

  document.addEventListener("DOMContentLoaded", function () {
    initInterviewScreen();
    initChatScreen();
  });
})();
