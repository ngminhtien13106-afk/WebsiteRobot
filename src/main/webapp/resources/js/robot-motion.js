/* =========================================================
   LINGOPREP OS — MOTION & MICRO-INTERACTIONS ENGINE
   Purely presentational layer: zero modifications to backend APIs,
   chat/interview state machines, pet companion, or microphone MediaRecorder.
========================================================= */
(function () {
  "use strict";

  var REDUCED_QUERY = window.matchMedia
    ? window.matchMedia("(prefers-reduced-motion: reduce)")
    : null;

  function isReducedMotion() {
    return Boolean(REDUCED_QUERY && REDUCED_QUERY.matches);
  }

  function isTabHidden() {
    return Boolean(document.hidden);
  }

  /* ---------------------------------------------------------
     1. VISIBILITY AUTO-PAUSE (8GB RAM CPU SAVING)
  --------------------------------------------------------- */
  function syncVisibilityPause() {
    document.documentElement.classList.toggle("rmo-paused", isTabHidden());
  }

  document.addEventListener("visibilitychange", syncVisibilityPause);
  syncVisibilityPause();

  /* ---------------------------------------------------------
     2. VISOR PRESENCE: SMOOTH rAF LERP EYES + ORGANIC BLINK + STATE SYNC
  --------------------------------------------------------- */
  function initVisorPresence() {
    var visorNodes = Array.prototype.slice.call(
      document.querySelectorAll(".ros-visor-screen")
    );
    if (visorNodes.length === 0) return;

    var visors = visorNodes.map(function (el) {
      var isCompact = el.id === "chatRobotVisor";
      var bezel = el.closest(".ros-visor-bezel");
      return {
        el: el,
        bezel: bezel,
        curX: 0,
        curY: 0,
        targetX: 0,
        targetY: 0,
        maxX: isCompact ? 5 : 7.5,
        maxY: isCompact ? 3.5 : 4.5,
        wasBlinking: el.classList.contains("is-blinking"),
        lastBlinkAt: Date.now(),
        doubleBlinkTimer: null,
        doubleBlinkClear: null
      };
    });

    function syncBezelState(item) {
      if (!item.bezel) return;
      var st = item.el.getAttribute("data-state") || "ready";
      if (item.bezel.getAttribute("data-visor-state") !== st) {
        item.bezel.setAttribute("data-visor-state", st);
      }
      if (st === "analyzing") {
        item.targetX = 0;
        item.targetY = 0;
      }
    }

    function triggerOrganicBlink(item, allowDouble) {
      if (isReducedMotion() || isTabHidden()) return;
      var state = item.el.getAttribute("data-state") || "ready";
      if (state !== "ready" && state !== "listening") return;
      if (item.el.classList.contains("is-blinking") || item.el.classList.contains("rmo-blink")) {
        return;
      }
      item.el.classList.add("rmo-blink");
      item.lastBlinkAt = Date.now();
      if (item.doubleBlinkClear) window.clearTimeout(item.doubleBlinkClear);
      item.doubleBlinkClear = window.setTimeout(function () {
        item.el.classList.remove("rmo-blink");
        if (allowDouble && Math.random() < 0.28) {
          scheduleFollowUpBlink(item);
        }
      }, 110);
    }

    function scheduleFollowUpBlink(item) {
      if (isReducedMotion() || isTabHidden()) return;
      if (item.doubleBlinkTimer) window.clearTimeout(item.doubleBlinkTimer);
      item.doubleBlinkTimer = window.setTimeout(function () {
        var state = item.el.getAttribute("data-state") || "ready";
        if ((state === "ready" || state === "listening") && !item.el.classList.contains("is-blinking")) {
          item.el.classList.add("rmo-blink");
          item.lastBlinkAt = Date.now();
          if (item.doubleBlinkClear) window.clearTimeout(item.doubleBlinkClear);
          item.doubleBlinkClear = window.setTimeout(function () {
            item.el.classList.remove("rmo-blink");
          }, 105);
        }
      }, 125);
    }

    // Observe data-state (for bezel sync) and .is-blinking (to add natural double-blinks)
    visors.forEach(function (item) {
      syncBezelState(item);
      item.el.style.setProperty("--eye-x", "0px");
      item.el.style.setProperty("--eye-y", "0px");

      var obs = new MutationObserver(function () {
        syncBezelState(item);
        var nowBlinking = item.el.classList.contains("is-blinking");
        if (nowBlinking) {
          item.lastBlinkAt = Date.now();
        } else if (item.wasBlinking && !nowBlinking) {
          // ~30% chance of a natural quick double-blink right after single blink
          if (!isReducedMotion() && !isTabHidden() && Math.random() < 0.30) {
            scheduleFollowUpBlink(item);
          }
        }
        item.wasBlinking = nowBlinking;
      });
      obs.observe(item.el, { attributes: true, attributeFilter: ["data-state", "class"] });

      // Gentle fallback blink timer if robot-os-ui.js didn't blink within 6.2s
      function fallbackCheck() {
        var wait = 3800 + Math.floor(Math.random() * 2400);
        window.setTimeout(function () {
          if (!isTabHidden() && Date.now() - item.lastBlinkAt > 6200) {
            triggerOrganicBlink(item, true);
          }
          fallbackCheck();
        }, wait);
      }
      fallbackCheck();
    });

    // Smooth linear interpolation via rAF — ONLY active while pointer moves or settles
    var rafId = null;

    function tickEyes() {
      rafId = null;
      if (isTabHidden() || isReducedMotion()) return;

      var stillMoving = false;
      for (var i = 0; i < visors.length; i++) {
        var v = visors[i];
        var dx = v.targetX - v.curX;
        var dy = v.targetY - v.curY;
        if (Math.abs(dx) > 0.04 || Math.abs(dy) > 0.04) {
          v.curX += dx * 0.14;
          v.curY += dy * 0.14;
          stillMoving = true;
        } else {
          v.curX = v.targetX;
          v.curY = v.targetY;
        }
        v.el.style.setProperty("--eye-x", v.curX.toFixed(2) + "px");
        v.el.style.setProperty("--eye-y", v.curY.toFixed(2) + "px");
      }

      if (stillMoving) {
        rafId = window.requestAnimationFrame(tickEyes);
      }
    }

    function ensureEyeLoop() {
      if (rafId === null && !isReducedMotion() && !isTabHidden()) {
        rafId = window.requestAnimationFrame(tickEyes);
      }
    }

    function updateTargetsFromPoint(clientX, clientY) {
      if (isReducedMotion() || isTabHidden()) return;
      var vw = window.innerWidth || 1;
      var vh = window.innerHeight || 1;

      for (var i = 0; i < visors.length; i++) {
        var v = visors[i];
        var state = v.el.getAttribute("data-state") || "ready";
        if (state === "analyzing") continue;
        var rect = v.el.getBoundingClientRect();
        if (rect.width === 0 || rect.height === 0) continue;

        var cx = rect.left + rect.width * 0.5;
        var cy = rect.top + rect.height * 0.5;
        var nx = Math.max(-1, Math.min(1, (clientX - cx) / (vw * 0.48)));
        var ny = Math.max(-1, Math.min(1, (clientY - cy) / (vh * 0.48)));

        v.targetX = nx * v.maxX;
        v.targetY = ny * v.maxY;
      }

      ensureEyeLoop();
    }

    document.addEventListener(
      "pointermove",
      function (event) {
        updateTargetsFromPoint(event.clientX, event.clientY);
      },
      { passive: true }
    );

    document.addEventListener(
      "pointerdown",
      function (event) {
        updateTargetsFromPoint(event.clientX, event.clientY);
      },
      { passive: true }
    );

    document.documentElement.addEventListener("pointerleave", function () {
      for (var i = 0; i < visors.length; i++) {
        visors[i].targetX = 0;
        visors[i].targetY = 0;
      }
      ensureEyeLoop();
    });
  }

  /* ---------------------------------------------------------
     3. TACTILE TOUCH RIPPLE (AUTO-CLEANED AFTER 450ms)
  --------------------------------------------------------- */
  var RIPPLE_SELECTOR = [
    ".ros-dock-item",
    ".ros-status-btn",
    ".lp-theme-toggle",
    ".ros-tile-primary",
    ".ros-tile-secondary",
    "a.ros-tile-compact",
    ".iv-choice-btn",
    ".language-option",
    ".language-option-speak",
    ".iv-btn-primary",
    ".iv-btn-outline",
    ".iv-btn-warn",
    ".ros-topbar-btn",
    ".iv-mic-main-btn",
    ".btn-send-chat",
    ".btn-new-chat",
    ".mic-button",
    ".btn-speak",
    ".web-search-toggle",
    ".cv-plus-btn",
    ".cv-popover-item",
    ".cv-chip-btn",
    ".rm-btn-view",
    ".rm-btn-delete",
    ".ros-drawer-toggle-btn",
    ".ros-log-close-btn",
    ".rm-sidebar-pagination .page-link"
  ].join(", ");

  function initTouchRipples() {
    document.addEventListener(
      "pointerdown",
      function (event) {
        if (isReducedMotion() || isTabHidden()) return;
        if (typeof event.button === "number" && event.button > 0) return;

        var target = event.target && event.target.closest
          ? event.target.closest(RIPPLE_SELECTOR)
          : null;
        if (!target) return;
        if (
          target.disabled ||
          target.classList.contains("disabled") ||
          target.classList.contains("is-disabled") ||
          target.getAttribute("aria-disabled") === "true"
        ) {
          return;
        }

        var rect = target.getBoundingClientRect();
        if (rect.width === 0 || rect.height === 0) return;

        var pos = window.getComputedStyle(target).position;
        if (pos === "static") {
          target.classList.add("rmo-rel");
        }

        var x = event.clientX - rect.left;
        var y = event.clientY - rect.top;
        var maxDistX = Math.max(x, rect.width - x);
        var maxDistY = Math.max(y, rect.height - y);
        var diameter = Math.ceil(Math.hypot(maxDistX, maxDistY) * 2.15);

        var clip = document.createElement("span");
        clip.className = "rmo-ripple-clip";
        clip.setAttribute("aria-hidden", "true");

        var wave = document.createElement("span");
        wave.className = "rmo-ripple-wave";
        wave.style.left = x.toFixed(1) + "px";
        wave.style.top = y.toFixed(1) + "px";
        wave.style.width = diameter + "px";
        wave.style.height = diameter + "px";

        clip.appendChild(wave);
        target.appendChild(clip);

        window.setTimeout(function () {
          if (clip.parentNode) {
            clip.parentNode.removeChild(clip);
          }
        }, 450);
      },
      { passive: true }
    );

    // Close mobile chat drawer smoothly when tapping outside backdrop scrim
    var chatLayout = document.getElementById("rosChatLayout");
    var drawerBtn = document.getElementById("rosChatDrawerBtn");
    if (chatLayout && drawerBtn) {
      chatLayout.addEventListener("click", function (event) {
        if (
          chatLayout.classList.contains("is-drawer-open") &&
          event.target === chatLayout
        ) {
          chatLayout.classList.remove("is-drawer-open");
          drawerBtn.setAttribute("aria-expanded", "false");
        }
      });
    }
  }

  /* ---------------------------------------------------------
     4. MESSAGE BUBBLES & RAG/WEB SOURCE CHIPS OBSERVER
  --------------------------------------------------------- */
  function animateNodeOnce(el, className, durationMs) {
    if (!el || isReducedMotion()) return;
    el.classList.remove(className);
    el.classList.add(className);
    window.setTimeout(function () {
      el.classList.remove(className);
    }, durationMs || 320);
  }

  function initMessageObservers() {
    var chatDisplay = document.getElementById("chatDisplayBox");
    if (chatDisplay) {
      var chatObs = new MutationObserver(function (mutations) {
        if (isReducedMotion()) return;
        for (var i = 0; i < mutations.length; i++) {
          var added = mutations[i].addedNodes;
          for (var j = 0; j < added.length; j++) {
            var node = added[j];
            if (!node || node.nodeType !== 1) continue;

            if (
              node.classList.contains("chat-message") ||
              node.classList.contains("message-row")
            ) {
              animateNodeOnce(node, "rmo-msg-enter", 300);
            } else if (
              node.classList.contains("chat-web-source-chip") ||
              node.classList.contains("chat-rag-badge") ||
              node.classList.contains("chat-web-note") ||
              node.classList.contains("chat-timing-pill")
            ) {
              var siblings = node.parentElement ? node.parentElement.children.length : 1;
              var delay = Math.min(3, Math.max(0, siblings - 1)) * 35;
              node.style.setProperty("--rmo-chip-delay", delay + "ms");
              animateNodeOnce(node, "rmo-chip-enter", 320 + delay);
            } else if (node.classList.contains("chat-meta-row")) {
              var chips = node.children;
              for (var k = 0; k < chips.length; k++) {
                var cDelay = Math.min(4, k) * 35;
                chips[k].style.setProperty("--rmo-chip-delay", cDelay + "ms");
                animateNodeOnce(chips[k], "rmo-chip-enter", 320 + cDelay);
              }
            }
          }
        }
      });
      chatObs.observe(chatDisplay, { childList: true, subtree: true });
    }

    var logBody = document.getElementById("ivLogBody");
    if (logBody) {
      var logObs = new MutationObserver(function (mutations) {
        if (isReducedMotion()) return;
        for (var i = 0; i < mutations.length; i++) {
          var added = mutations[i].addedNodes;
          for (var j = 0; j < added.length; j++) {
            var node = added[j];
            if (node && node.nodeType === 1 && node.classList.contains("iv-log-entry")) {
              animateNodeOnce(node, "rmo-msg-enter", 300);
            }
          }
        }
      });
      logObs.observe(logBody, { childList: true });
    }
  }

  /* ---------------------------------------------------------
     5. TELEMETRY COUNT-UP HELPER (0 -> ACTUAL, ~500ms)
  --------------------------------------------------------- */
  var activeCounters = new WeakMap();

  function cancelCounter(el) {
    var prev = activeCounters.get(el);
    if (prev) {
      window.cancelAnimationFrame(prev);
      activeCounters.delete(el);
    }
  }

  function animateNumericValue(el, targetNum, decimals, formatter, durationMs) {
    if (!el || !isFinite(targetNum)) return;
    cancelCounter(el);

    if (isReducedMotion() || targetNum === 0) {
      el.textContent = formatter(targetNum);
      return;
    }

    var duration = durationMs || 500;
    var startTime = null;

    function step(now) {
      if (startTime === null) startTime = now;
      var progress = Math.min(1, (now - startTime) / duration);
      var eased = 1 - Math.pow(1 - progress, 3);
      var val = targetNum * eased;
      var shown = decimals > 0
        ? Number(val.toFixed(decimals))
        : Math.round(val);
      el.textContent = formatter(progress >= 1 ? targetNum : shown);

      if (progress < 1) {
        activeCounters.set(el, window.requestAnimationFrame(step));
      } else {
        activeCounters.delete(el);
      }
    }

    el.textContent = formatter(0);
    activeCounters.set(el, window.requestAnimationFrame(step));
  }

  /* ---------------------------------------------------------
     6. INTERVIEW LIVE STUDIO & REPORT MOTION (/interview)
  --------------------------------------------------------- */
  function initInterviewMotion() {
    var roomView = document.getElementById("ivRoomView");
    var reportView = document.getElementById("ivReportView");
    if (!roomView) return;

    // 6A. Inject 3-wave AI thinking indicator inside #ivStateLabel
    var stateLabel = document.getElementById("ivStateLabel");
    if (stateLabel && !stateLabel.querySelector(".rmo-wait-wave")) {
      var wave = document.createElement("span");
      wave.className = "rmo-wait-wave";
      wave.setAttribute("aria-hidden", "true");
      wave.innerHTML = "<i></i><i></i><i></i>";
      stateLabel.appendChild(wave);
    }

    // 6B. Inject GPU scaleX progress bar pinned to bottom of .iv-room-topbar
    var topbar = roomView.querySelector(".iv-room-topbar");
    var progressPill = document.getElementById("ivProgressPill");
    var completedBanner = document.getElementById("ivCompletedBanner");
    var progressFill = null;

    if (topbar && !topbar.querySelector(".rmo-progress-track")) {
      var track = document.createElement("div");
      track.className = "rmo-progress-track";
      track.setAttribute("aria-hidden", "true");
      progressFill = document.createElement("div");
      progressFill.className = "rmo-progress-fill";
      track.appendChild(progressFill);
      topbar.appendChild(track);
    } else if (topbar) {
      progressFill = topbar.querySelector(".rmo-progress-fill");
    }

    function syncQuestionProgress() {
      if (!progressFill || !progressPill) return;
      var completed = Boolean(
        completedBanner && !completedBanner.classList.contains("iv-hidden")
      );
      if (completed) {
        progressFill.style.setProperty("--rmo-progress", "1");
        return;
      }
      var match = (progressPill.textContent || "").match(/(\d+)\s*\/\s*(\d+)/);
      if (match) {
        var cur = Number(match[1]);
        var total = Math.max(1, Number(match[2]));
        var ratio = Math.max(0.08, Math.min(1, cur / total));
        progressFill.style.setProperty("--rmo-progress", ratio.toFixed(4));
      }
    }

    if (progressPill) {
      new MutationObserver(syncQuestionProgress).observe(progressPill, {
        childList: true,
        characterData: true,
        subtree: true
      });
    }
    if (completedBanner) {
      new MutationObserver(syncQuestionProgress).observe(completedBanner, {
        attributes: true,
        attributeFilter: ["class"]
      });
    }
    syncQuestionProgress();

    // 6C. Live question swap animation (fade + 6px vertical glide)
    var questionEl = document.getElementById("ivQuestionText");
    if (questionEl) {
      var lastQuestionText = (questionEl.textContent || "").trim();
      var qTimer = null;
      new MutationObserver(function () {
        var nextText = (questionEl.textContent || "").trim();
        if (!nextText || nextText === lastQuestionText) return;
        lastQuestionText = nextText;
        if (isReducedMotion() || roomView.classList.contains("iv-hidden")) return;

        questionEl.classList.remove("rmo-question-swap");
        void questionEl.offsetWidth;
        questionEl.classList.add("rmo-question-swap");
        if (qTimer) window.clearTimeout(qTimer);
        qTimer = window.setTimeout(function () {
          questionEl.classList.remove("rmo-question-swap");
        }, 300);
      }).observe(questionEl, {
        childList: true,
        characterData: true,
        subtree: true
      });
    }

    // 6D. Dynamic stage reveal when Room becomes visible
    var roomWasHidden = roomView.classList.contains("iv-hidden");
    new MutationObserver(function () {
      var nowHidden = roomView.classList.contains("iv-hidden");
      if (roomWasHidden && !nowHidden) {
        syncQuestionProgress();
        if (!isReducedMotion()) {
          roomView.classList.add("rmo-stage-enter");
          window.setTimeout(function () {
            roomView.classList.remove("rmo-stage-enter");
          }, 420);
        }
      }
      roomWasHidden = nowHidden;
    }).observe(roomView, { attributes: true, attributeFilter: ["class"] });

    // 6E. Report Telemetry Count-up & STAR Bar Fill Animation
    if (!reportView) return;

    var reportOverall = document.getElementById("ivReportOverall");
    var kpiFluency = document.getElementById("rosKpiFluency");
    var kpiWpm = document.getElementById("rosKpiWpm");
    var kpiFillers = document.getElementById("rosKpiFillers");
    var starBars = document.getElementById("ivStarBars");
    var reportWasHidden = reportView.classList.contains("iv-hidden");
    var lastReportSig = "";

    function runReportAnimations(force) {
      if (reportView.classList.contains("iv-hidden")) return;

      // Delay 1 frame so robot-os-ui.js MutationObserver finishes syncing KPI values
      window.requestAnimationFrame(function () {
        var overallRaw = reportOverall ? (reportOverall.textContent || "").trim() : "";
        var fluencyRaw = kpiFluency ? (kpiFluency.textContent || "").trim() : "";
        var wpmRaw = kpiWpm ? (kpiWpm.textContent || "").trim() : "";
        var fillersRaw = kpiFillers ? (kpiFillers.textContent || "").trim() : "";

        var sig = [overallRaw, fluencyRaw, wpmRaw, fillersRaw].join("|");
        if (!force && sig === lastReportSig) return;
        lastReportSig = sig;

        // Overall STAR score (0 -> X/100)
        var overallMatch = overallRaw.match(/^(\d+(?:\.\d+)?)\s*\/\s*(\d+)$/);
        if (reportOverall && overallMatch) {
          var overallTarget = Number(overallMatch[1]);
          var overallMax = overallMatch[2];
          var overallDec = overallMatch[1].indexOf(".") >= 0 ? 1 : 0;
          animateNumericValue(
            reportOverall,
            overallTarget,
            overallDec,
            function (v) { return v + "/" + overallMax; },
            520
          );
        }

        // Fluency KPI (0 -> X/10)
        var fluencyMatch = fluencyRaw.match(/^(\d+(?:\.\d+)?)\s*\/\s*(\d+)$/);
        if (kpiFluency && fluencyMatch) {
          var flTarget = Number(fluencyMatch[1]);
          var flMax = fluencyMatch[2];
          var flDec = fluencyMatch[1].indexOf(".") >= 0 ? 1 : 0;
          animateNumericValue(
            kpiFluency,
            flTarget,
            flDec,
            function (v) { return v + "/" + flMax; },
            480
          );
        }

        // WPM KPI (0 -> X WPM)
        var wpmMatch = wpmRaw.match(/^(\d+)\s*WPM$/i);
        if (kpiWpm && wpmMatch) {
          animateNumericValue(
            kpiWpm,
            Number(wpmMatch[1]),
            0,
            function (v) { return v + " WPM"; },
            500
          );
        }

        // Fillers KPI (0 -> X lần)
        var fillerMatch = fillersRaw.match(/^(\d+)\s*lần$/i);
        if (kpiFillers && fillerMatch) {
          animateNumericValue(
            kpiFillers,
            Number(fillerMatch[1]),
            0,
            function (v) { return v + " lần"; },
            460
          );
        }

        // STAR score bars GPU scaleX sweep
        if (starBars && !isReducedMotion()) {
          var fills = starBars.querySelectorAll(".iv-bar-fill");
          fills.forEach(function (bar, idx) {
            bar.style.setProperty("--rmo-bar-delay", (idx * 45) + "ms");
            bar.classList.remove("rmo-bar-animate");
            void bar.offsetWidth;
            bar.classList.add("rmo-bar-animate");
          });
        }
      });
    }

    // Trigger when #ivReportView transitions from hidden -> visible
    new MutationObserver(function () {
      var nowHidden = reportView.classList.contains("iv-hidden");
      if (reportWasHidden && !nowHidden) {
        if (!isReducedMotion()) {
          reportView.classList.add("rmo-stage-enter");
          window.setTimeout(function () {
            reportView.classList.remove("rmo-stage-enter");
          }, 420);
        }
        runReportAnimations(true);
      }
      reportWasHidden = nowHidden;
    }).observe(reportView, { attributes: true, attributeFilter: ["class"] });

    // Also re-animate if report is updated in-place (e.g. after single-question retry)
    if (starBars) {
      new MutationObserver(function () {
        if (!reportView.classList.contains("iv-hidden")) {
          runReportAnimations(false);
        }
      }).observe(starBars, { childList: true });
    }
  }

  /* ---------------------------------------------------------
     7. HISTORY SCORE CARDS COUNT-UP (/history & /page/conversation)
  --------------------------------------------------------- */
  function initHistoryMotion() {
    var listEl = document.getElementById("ivHistoryList");
    var summaryEl = document.getElementById("ivHistorySummary");
    if (!listEl) return;

    function animateHistoryCards() {
      var cards = listEl.querySelectorAll(".iv-history-item");
      if (cards.length === 0) return;

      cards.forEach(function (card, idx) {
        if (card.dataset.rmoAnimated === "1") return;
        card.dataset.rmoAnimated = "1";

        if (!isReducedMotion() && idx < 8) {
          card.style.setProperty("--rmo-chip-delay", (idx * 40) + "ms");
          animateNodeOnce(card, "rmo-chip-enter", 360 + idx * 40);
        }

        // Count up STAR score pill (e.g. "84/100")
        var pill = card.querySelector(".iv-progress-pill");
        if (pill) {
          var m = (pill.textContent || "").trim().match(/^(\d+(?:\.\d+)?)\s*\/\s*(\d+)$/);
          if (m) {
            var dec = m[1].indexOf(".") >= 0 ? 1 : 0;
            animateNumericValue(
              pill,
              Number(m[1]),
              dec,
              function (v) { return v + "/" + m[2]; },
              500
            );
          }
        }
      });

      // Count up latest & average scores in summary line if present
      if (summaryEl && summaryEl.dataset.rmoAnimated !== "1") {
        var raw = (summaryEl.textContent || "").trim();
        var sm = raw.match(/^(.*Điểm gần nhất:\s*)(\d+)(\/100\s*·\s*Trung bình:\s*)(\d+)(\/100.*)$/);
        if (sm) {
          summaryEl.dataset.rmoAnimated = "1";
          if (!isReducedMotion()) {
            var latestTarget = Number(sm[2]);
            var avgTarget = Number(sm[4]);
            var startTime = null;
            var dur = 500;
            var stepSummary = function (now) {
              if (startTime === null) startTime = now;
              var p = Math.min(1, (now - startTime) / dur);
              var eased = 1 - Math.pow(1 - p, 3);
              var lVal = p >= 1 ? latestTarget : Math.round(latestTarget * eased);
              var aVal = p >= 1 ? avgTarget : Math.round(avgTarget * eased);
              summaryEl.textContent = sm[1] + lVal + sm[3] + aVal + sm[5];
              if (p < 1) {
                window.requestAnimationFrame(stepSummary);
              }
            };
            window.requestAnimationFrame(stepSummary);
          }
        }
      }
    }

    var histObs = new MutationObserver(function () {
      if (summaryEl) delete summaryEl.dataset.rmoAnimated;
      animateHistoryCards();
    });
    histObs.observe(listEl, { childList: true });

    // Run once in case history-progress.js already populated cards before defer script ran
    animateHistoryCards();
  }

  /* ---------------------------------------------------------
     BOOTSTRAP
  --------------------------------------------------------- */
  function boot() {
    initVisorPresence();
    initTouchRipples();
    initMessageObservers();
    initInterviewMotion();
    initHistoryMotion();
  }

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", boot);
  } else {
    boot();
  }
})();
