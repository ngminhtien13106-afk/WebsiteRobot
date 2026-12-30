// =========================================================
// SHARED VOICE ENGINE (Tái sử dụng chung giữa /interview và /chat)
// =========================================================
(function (global) {
  "use strict";

  const SpeechRecognitionCtor =
    global.SpeechRecognition || global.webkitSpeechRecognition || null;

  const LANG_TO_BCP47 = {
    vi: "vi-VN",
    "vi-vn": "vi-VN",
    vietnamese: "vi-VN",
    en: "en-US",
    "en-us": "en-US",
    english: "en-US",
    ja: "ja-JP",
    "ja-jp": "ja-JP",
    japanese: "ja-JP",
    ko: "ko-KR",
    "ko-kr": "ko-KR",
    korean: "ko-KR",
    zh: "zh-CN",
    "zh-cn": "zh-CN",
    chinese: "zh-CN",
    na: "zh-CN"
  };

  function isRecognitionSupported() {
    return Boolean(SpeechRecognitionCtor);
  }

  function isSynthesisSupported() {
    return Boolean(
      "speechSynthesis" in global && typeof global.SpeechSynthesisUtterance !== "undefined"
    );
  }

  function toBcp47(lang, fallbackLang) {
    const raw = (lang || "").trim();
    const key = raw.toLowerCase();
    if (key && key !== "auto" && LANG_TO_BCP47[key]) {
      return LANG_TO_BCP47[key];
    }
    if (raw && key !== "auto" && /^[a-z]{2,3}-[A-Z]{2}$/.test(raw)) {
      return raw;
    }

    const fbRaw = (fallbackLang || "").trim();
    const fbKey = fbRaw.toLowerCase();
    if (fbKey && fbKey !== "auto" && LANG_TO_BCP47[fbKey]) {
      return LANG_TO_BCP47[fbKey];
    }
    if (fbRaw && fbKey !== "auto" && /^[a-z]{2,3}-[A-Z]{2}$/.test(fbRaw)) {
      return fbRaw;
    }

    const navLang = (global.navigator && global.navigator.language) || "";
    const navPrefix = navLang.slice(0, 2).toLowerCase();
    if (LANG_TO_BCP47[navPrefix]) {
      return LANG_TO_BCP47[navPrefix];
    }

    return "vi-VN";
  }

  function getRecognitionErrorMessage(errorCode) {
    switch (errorCode) {
      case "not-allowed":
      case "service-not-allowed":
        return "Bạn đã từ chối quyền truy cập microphone";
      case "audio-capture":
        return "Không tìm thấy thiết bị microphone";
      case "no-speech":
        return "Không nghe thấy giọng nói, hãy thử lại";
      case "network":
        return "Web Speech API cần kết nối mạng (hoặc chuyển sang FastAPI AI Gateway)";
      case "aborted":
        return "";
      default:
        return "Không thể nhận diện giọng nói qua Web Speech API";
    }
  }

  function startRecognition(options) {
    if (!SpeechRecognitionCtor) {
      throw new Error("Trình duyệt không hỗ trợ Web Speech API");
    }

    const opts = options || {};
    const recognition = new SpeechRecognitionCtor();
    recognition.lang = toBcp47(opts.lang, opts.fallbackLang);
    recognition.interimResults = opts.interimResults !== false;
    recognition.continuous = opts.continuous !== false;

    const trimmedBase = (opts.baseText || "").trim();
    let finalTranscript = trimmedBase ? `${trimmedBase} ` : "";
    let stoppedManually = false;

    recognition.onstart = function () {
      if (typeof opts.onStart === "function") {
        opts.onStart({ lang: recognition.lang });
      }
    };

    recognition.onresult = function (event) {
      let interim = "";
      for (let i = event.resultIndex; i < event.results.length; i++) {
        const piece = event.results[i][0].transcript;
        if (event.results[i].isFinal) {
          finalTranscript += piece.trim() + " ";
        } else {
          interim += piece;
        }
      }
      const combined = (finalTranscript + interim).trim();
      if (typeof opts.onTranscript === "function") {
        opts.onTranscript(combined, {
          finalText: finalTranscript.trim(),
          interimText: interim.trim()
        });
      }
    };

    recognition.onerror = function (event) {
      const code = event && event.error ? event.error : "unknown";
      if (typeof opts.onError === "function") {
        opts.onError(code, getRecognitionErrorMessage(code), event);
      }
    };

    recognition.onend = function () {
      if (typeof opts.onEnd === "function") {
        opts.onEnd({
          stoppedManually,
          transcript: finalTranscript.trim()
        });
      }
    };

    recognition.start();

    return {
      lang: recognition.lang,
      stop: function () {
        stoppedManually = true;
        try {
          recognition.stop();
        } catch (_) {
          // Bỏ qua nếu recognition đã dừng
        }
      },
      abort: function () {
        stoppedManually = true;
        try {
          recognition.abort();
        } catch (_) {
          // Bỏ qua nếu recognition đã dừng
        }
      }
    };
  }

  function stopSpeaking() {
    if (isSynthesisSupported()) {
      try {
        global.speechSynthesis.cancel();
      } catch (_) {
        // Bỏ qua lỗi khi hủy phát âm thanh
      }
    }
  }

  function speak(options) {
    const opts = options || {};
    const text = (opts.text || "").trim();

    if (!text || !isSynthesisSupported()) {
      if (typeof opts.onEnd === "function") opts.onEnd();
      return Promise.resolve(false);
    }

    return new Promise(function (resolve) {
      const bcp47 = toBcp47(opts.lang, opts.fallbackLang);
      const utter = new global.SpeechSynthesisUtterance(text);
      utter.lang = bcp47;
      utter.rate = typeof opts.rate === "number" ? opts.rate : 1.0;

      try {
        const voices = global.speechSynthesis.getVoices() || [];
        const prefix = bcp47.slice(0, 2).toLowerCase();
        const exact = voices.find(v => v.lang && v.lang.toLowerCase() === bcp47.toLowerCase());
        const matched = exact || voices.find(v => v.lang && v.lang.toLowerCase().startsWith(prefix));
        if (matched) {
          utter.voice = matched;
        }
      } catch (_) {
        // Dùng giọng mặc định hệ thống nếu getVoices lỗi
      }

      let settled = false;
      const done = function (ok) {
        if (settled) return;
        settled = true;
        if (ok && typeof opts.onEnd === "function") opts.onEnd();
        if (!ok && typeof opts.onError === "function") opts.onError();
        resolve(ok);
      };

      utter.onstart = function () {
        if (typeof opts.onStart === "function") opts.onStart();
      };
      utter.onend = function () {
        done(true);
      };
      utter.onerror = function () {
        done(false);
      };

      if (opts.cancelPrevious) {
        stopSpeaking();
      }

      global.speechSynthesis.speak(utter);
    });
  }

  function normalizeEngine(raw) {
    return raw === "gateway" ? "gateway" : "webspeech";
  }

  function bindVoiceEngineSelector(options) {
    const opts = options || {};
    const selector = opts.selector || "[data-voice-engine]";
    const storageKey = opts.storageKey || null;
    const buttons = Array.from(global.document.querySelectorAll(selector));

    let currentEngine = normalizeEngine(
      (storageKey && global.localStorage && global.localStorage.getItem(storageKey)) ||
      opts.defaultEngine ||
      "webspeech"
    );

    function syncUI(engine) {
      buttons.forEach(function (btn) {
        const isSelected = btn.getAttribute("data-voice-engine") === engine;
        btn.classList.toggle("is-selected", isSelected);
        btn.setAttribute("aria-pressed", isSelected ? "true" : "false");
      });
    }

    syncUI(currentEngine);

    buttons.forEach(function (btn) {
      btn.addEventListener("click", function () {
        const nextEngine = normalizeEngine(btn.getAttribute("data-voice-engine"));
        if (nextEngine === currentEngine) return;
        currentEngine = nextEngine;
        if (storageKey && global.localStorage) {
          global.localStorage.setItem(storageKey, currentEngine);
        }
        syncUI(currentEngine);
        if (typeof opts.onChange === "function") {
          opts.onChange(currentEngine);
        }
      });
    });

    return {
      getEngine: function () {
        const selectedBtn = buttons.find(b => b.classList.contains("is-selected"));
        if (selectedBtn) {
          return normalizeEngine(selectedBtn.getAttribute("data-voice-engine"));
        }
        return currentEngine;
      },
      setEngine: function (engine) {
        currentEngine = normalizeEngine(engine);
        if (storageKey && global.localStorage) {
          global.localStorage.setItem(storageKey, currentEngine);
        }
        syncUI(currentEngine);
      }
    };
  }

  global.InterviewVoiceEngine = {
    isRecognitionSupported,
    isSynthesisSupported,
    toBcp47,
    getRecognitionErrorMessage,
    startRecognition,
    speak,
    stopSpeaking,
    bindVoiceEngineSelector
  };
})(window);

document.addEventListener("DOMContentLoaded", function () {
  const setupView = document.getElementById("ivSetupView");
  const roomView = document.getElementById("ivRoomView");
  const reportView = document.getElementById("ivReportView");

  // Chỉ khởi chạy giao diện phòng phỏng vấn khi ở trang /interview
  if (!setupView || !roomView || !reportView) {
    return;
  }

  const HISTORY_STORAGE_KEY = "lingoprep_interview_history_v1";
  const THEME_STORAGE_KEY = "lingoprep_studio_theme";

  // =========================
  // STATE
  // =========================
  const config = {
    industry: "IT",
    level: "FRESHER",
    language: "vi-VN",
    personality: "STANDARD",
    speechRate: 1.0,
    bilingualMode: true,
    voiceEngine: "webspeech" // "webspeech" | "gateway"
  };

  const session = {
    sessionId: null,
    questionId: null,
    questionIndex: 0,
    totalQuestions: 4,
    currentQuestionText: "",
    currentTranslation: "",
    currentHints: [],
    completed: false,
    isSubmitting: false,
    isListening: false,
    answerStartTime: null,
    timerInterval: null,
    elapsedSeconds: 0,
    report: null
  };

  let recognition = null;
  let mediaRecorder = null;
  let audioChunks = [];
  let currentAudio = null;
  let currentAudioUrl = null;
  let retryRecognition = null;

  // =========================
  // DOM ELEMENTS
  // =========================

  const themeToggleBtn = document.getElementById("ivThemeToggle");
  const jdTextarea = document.getElementById("ivJdInput");
  const bilingualToggle = document.getElementById("ivBilingualToggle");
  const autoStopToggle = document.getElementById("ivAutoStopToggle");
  const startBtn = document.getElementById("ivStartBtn");

  // Room elements
  const progressPill = document.getElementById("ivProgressPill");
  const followUpPill = document.getElementById("ivFollowUpPill");
  const cvFocusPill = document.getElementById("ivCvFocusPill");
  const ragContextPill = document.getElementById("ivRagContextPill");
  const ragStatusLine = document.getElementById("ivRagStatusLine");
  const timerValue = document.getElementById("ivTimerValue");
  const timerWrap = document.getElementById("ivTimerWrap");
  const liveWpmValue = document.getElementById("ivLiveWpm");
  const liveFillerValue = document.getElementById("ivLiveFillers");
  const finishNowBtn = document.getElementById("ivFinishNowBtn");

  const robotBox = document.getElementById("ivRobotBox");
  const stateLabel = document.getElementById("ivStateLabel");
  const stateText = document.getElementById("ivStateText");
  const questionTextEl = document.getElementById("ivQuestionText");

  const subtitleToggleBtn = document.getElementById("ivToggleSubtitleBtn");
  const subtitleBox = document.getElementById("ivSubtitleBox");
  const hintToggleBtn = document.getElementById("ivToggleHintBtn");
  const hintBox = document.getElementById("ivHintBox");
  const hintList = document.getElementById("ivHintList");

  const micMainBtn = document.getElementById("ivMicMainBtn");
  const micBtnLabel = document.getElementById("ivMicBtnLabel");
  const repeatBtn = document.getElementById("ivRepeatBtn");
  const toggleTextModeBtn = document.getElementById("ivToggleTextModeBtn");
  const overtimeAlert = document.getElementById("ivOvertimeAlert");
  const completedBanner = document.getElementById("ivCompletedBanner");
  const completedEvaluateBtn = document.getElementById("ivCompletedEvaluateBtn");
  const answerInput = document.getElementById("ivAnswerInput");
  const submitAnswerBtn = document.getElementById("ivSubmitAnswerBtn");
  const logBody = document.getElementById("ivLogBody");

  // Report elements
  const reportOverall = document.getElementById("ivReportOverall");
  const reportMeta = document.getElementById("ivReportMeta");
  const reportModeBadge = document.getElementById("ivReportModeBadge");
  const starBarsContainer = document.getElementById("ivStarBars");
  const reportMetricsSummary = document.getElementById("ivReportMetricsSummary");
  const reportFillerChips = document.getElementById("ivReportFillerChips");
  const reportStyleNote = document.getElementById("ivReportStyleNote");
  const reportStrengths = document.getElementById("ivReportStrengths");
  const reportImprovements = document.getElementById("ivReportImprovements");
  const reportReviewsContainer = document.getElementById("ivReportReviews");
  const exportMdBtn = document.getElementById("ivExportMdBtn");
  const exportTxtBtn = document.getElementById("ivExportTxtBtn");
  const newSessionBtn = document.getElementById("ivNewSessionBtn");

  // =========================
  // THEME TOGGLE (Light #F6F6F2 / Dark #111316)
  // =========================
  function applyTheme(theme) {
    document.documentElement.setAttribute("data-theme", theme);
    localStorage.setItem(THEME_STORAGE_KEY, theme);
    if (themeToggleBtn) {
      themeToggleBtn.innerHTML = theme === "dark"
        ? '<i class="bi bi-sun"></i><span>Nền sáng</span>'
        : '<i class="bi bi-moon"></i><span>Nền tối dịu</span>';
    }
  }

  if (themeToggleBtn) {
    applyTheme(localStorage.getItem(THEME_STORAGE_KEY) || "light");
    themeToggleBtn.addEventListener("click", function () {
      const current = document.documentElement.getAttribute("data-theme") || "light";
      applyTheme(current === "dark" ? "light" : "dark");
    });
  } else {
    applyTheme("light");
  }

  // =========================
  // SETUP CHOICE BUTTONS + URL PRESETS
  // =========================
  function bindChoiceGroup(attrName, configKey, parser) {
    const buttons = document.querySelectorAll(`[data-${attrName}]`);
    buttons.forEach(function (btn) {
      btn.addEventListener("click", function () {
        const raw = btn.getAttribute(`data-${attrName}`);
        config[configKey] = parser ? parser(raw) : raw;
        buttons.forEach(function (b) {
          b.classList.toggle("is-selected", b === btn);
        });
      });
    });
  }

  bindChoiceGroup("industry", "industry");
  bindChoiceGroup("level", "level");
  bindChoiceGroup("language", "language");
  bindChoiceGroup("personality", "personality");
  bindChoiceGroup("rate", "speechRate", parseFloat);
  bindChoiceGroup("voice-engine", "voiceEngine");

  // Đọc preset nếu người dùng bấm "Luyện câu này" từ Trang chủ
  const params = new URLSearchParams(window.location.search);
  const presetIndustry = params.get("industry");
  const presetLang = params.get("lang");
  if (presetIndustry) {
    const btn = document.querySelector(`[data-industry="${presetIndustry}"]`);
    if (btn) btn.click();
  }
  if (presetLang) {
    const btn = document.querySelector(`[data-language="${presetLang}"]`);
    if (btn) btn.click();
  }

  // =========================
  // LOCAL RAG STATUS LINE
  // =========================
  async function loadRagStatus() {
    if (!ragStatusLine) return;
    try {
      const res = await fetch("/api/rag/status");
      if (!res.ok) return;
      const st = await res.json();
      if (!st || !st.enabled) {
        ragStatusLine.classList.add("iv-hidden");
        return;
      }
      const providerLabel = st.activeProvider === "onnx"
        ? "ONNX E5"
        : (st.activeProvider === "ollama" ? "Ollama" : "Chế độ từ khóa");
      let text = `RAG: ${providerLabel} · ${st.kbChunkCount} đoạn tri thức`;
      if (st.activeSessionChunks > 0) {
        text += ` · ${st.activeSessionChunks} đoạn CV`;
      }
      ragStatusLine.textContent = text;
      ragStatusLine.classList.remove("iv-hidden");
    } catch (_) {
      // Bỏ qua nếu server tạm chưa sẵn sàng
    }
  }

  loadRagStatus();
  window.addEventListener("lp:rag-refresh", loadRagStatus);

  // =========================
  // VIEW SWITCHER & ROBOT STATE
  // =========================
  function showStage(stageName) {
    setupView.classList.toggle("iv-hidden", stageName !== "setup");
    roomView.classList.toggle("iv-hidden", stageName !== "room");
    reportView.classList.toggle("iv-hidden", stageName !== "report");
    window.scrollTo({ top: 0, behavior: "smooth" });
  }

  const STATE_LABELS = {
    ready: "Sẵn sàng",
    speaking: "Đang hỏi",
    listening: "Đang nghe",
    analyzing: "Đang phân tích"
  };

  function setRobotState(state) {
    if (robotBox) robotBox.setAttribute("data-state", state);
    if (stateLabel) stateLabel.setAttribute("data-state", state);
    if (stateText) stateText.textContent = STATE_LABELS[state] || "Sẵn sàng";
  }

  // =========================
  // TIMER & LIVE WPM / FILLER COUNTER
  // =========================
  function formatTime(sec) {
    const m = String(Math.floor(sec / 60)).padStart(2, "0");
    const s = String(sec % 60).padStart(2, "0");
    return `${m}:${s}`;
  }

  function startAnswerTimer() {
    stopAnswerTimer();
    session.elapsedSeconds = 0;
    session.answerStartTime = Date.now();
    updateTimerDisplay();
    session.timerInterval = setInterval(function () {
      session.elapsedSeconds = Math.floor((Date.now() - session.answerStartTime) / 1000);
      updateTimerDisplay();
    }, 1000);
  }

  function stopAnswerTimer() {
    if (session.timerInterval) {
      clearInterval(session.timerInterval);
      session.timerInterval = null;
    }
  }

  function updateTimerDisplay() {
    if (timerValue) timerValue.textContent = formatTime(session.elapsedSeconds);
    const isOver = session.elapsedSeconds > 150;
    if (timerWrap) timerWrap.classList.toggle("is-overtime", isOver);
    if (overtimeAlert) overtimeAlert.classList.toggle("iv-hidden", !isOver);
    updateLiveMetrics(answerInput.value);
  }

  const CLIENT_FILLERS = {
    "vi-VN": ["kiểu như", "thì là", "nói chung là", "ừm", "ờm", "à", "ờ"],
    "en-US": ["you know", "kind of", "actually", "basically", "like", "um", "uh"],
    "ja-JP": ["えーと", "えっと", "あの", "まあ", "なんか"],
    "ko-KR": ["그러니까", "약간", "뭔가", "음", "어"]
  };

  function countWordsClient(text) {
    const trimmed = (text || "").trim();
    if (!trimmed) return 0;
    if (config.language === "ja-JP") {
      return Math.max(1, Math.round(trimmed.replace(/[\s、。！？,.!?]+/g, "").length / 2.3));
    }
    return trimmed.split(/\s+/).length;
  }

  function countFillersClient(text) {
    const lower = (text || "").toLowerCase();
    const list = CLIENT_FILLERS[config.language] || CLIENT_FILLERS["vi-VN"];
    let total = 0;
    for (const phrase of list) {
      const escaped = phrase.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
      const regex = config.language === "ja-JP"
        ? new RegExp(escaped, "g")
        : new RegExp(`(^|[\\s,.;:!?])${escaped}(?=$|[\\s,.;:!?])`, "gi");
      const matches = lower.match(regex);
      if (matches) total += matches.length;
    }
    return total;
  }

  function updateLiveMetrics(text) {
    const words = countWordsClient(text);
    const secs = Math.max(1, session.elapsedSeconds || 1);
    const wpm = words > 0 ? Math.round((words * 60) / secs) : 0;
    const fillers = countFillersClient(text);
    if (liveWpmValue) liveWpmValue.textContent = `${wpm} WPM`;
    if (liveFillerValue) liveFillerValue.textContent = `${fillers} từ đệm`;
  }

  answerInput.addEventListener("input", function () {
    if (!session.timerInterval && answerInput.value.trim().length > 0) {
      startAnswerTimer();
    }
    updateLiveMetrics(answerInput.value);
  });

  // =========================
  // TTS (Web Speech API + FastAPI Supertonic fallback/option)
  // =========================
  function stopSpeaking() {
    window.InterviewVoiceEngine.stopSpeaking();
    if (currentAudio) {
      currentAudio.pause();
      currentAudio = null;
    }
    if (currentAudioUrl) {
      URL.revokeObjectURL(currentAudioUrl);
      currentAudioUrl = null;
    }
  }

  function mapLangToGatewayCode(locale) {
    return { "vi-VN": "vi", "en-US": "en", "ja-JP": "ja", "ko-KR": "ko" }[locale] || "en";
  }

  async function speakQuestion(text) {
    stopSpeaking();
    if (!text) return;
    setRobotState("speaking");

    if (config.voiceEngine === "gateway") {
      try {
        const res = await fetch("/api/robot/tts", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            text: text,
            language: mapLangToGatewayCode(config.language),
            speed: config.speechRate
          })
        });
        if (res.ok && res.status !== 204) {
          const blob = await res.blob();
          currentAudioUrl = URL.createObjectURL(blob);
          currentAudio = new Audio(currentAudioUrl);
          currentAudio.onended = () => setRobotState("ready");
          currentAudio.onerror = () => setRobotState("ready");
          await currentAudio.play();
          return;
        }
      } catch (err) {
        console.warn("Gateway TTS không sẵn sàng, chuyển sang Web Speech API:", err);
      }
    }

    if (window.InterviewVoiceEngine.isSynthesisSupported()) {
      window.InterviewVoiceEngine.speak({
        text: text,
        lang: config.language,
        rate: config.speechRate,
        onEnd: () => setRobotState("ready"),
        onError: () => setRobotState("ready")
      });
    } else {
      setRobotState("ready");
    }
  }

  // =========================
  // STT (Web Speech API + Whisper fallback)
  // =========================
  const SpeechRecognitionCtor = window.SpeechRecognition || window.webkitSpeechRecognition;

  function setListeningUi(listening) {
    session.isListening = listening;
    micMainBtn.classList.toggle("is-listening", listening);
    micBtnLabel.textContent = listening ? "Đang nghe — bấm để dừng" : "Bấm để nói";
    setRobotState(listening ? "listening" : "ready");
  }

  async function toggleMicListening() {
    if (session.isListening) {
      stopListening();
      return;
    }

    stopSpeaking();
    if (!session.timerInterval) {
      startAnswerTimer();
    }

    if (config.voiceEngine === "webspeech" && window.InterviewVoiceEngine.isRecognitionSupported()) {
      recognition = window.InterviewVoiceEngine.startRecognition({
        lang: config.language,
        interimResults: true,
        continuous: !(autoStopToggle && autoStopToggle.checked),
        baseText: answerInput.value,
        onStart: function () {
          setListeningUi(true);
        },
        onTranscript: function (combined) {
          answerInput.value = combined;
          updateLiveMetrics(answerInput.value);
        },
        onError: function (code) {
          console.warn("Web Speech API error:", code);
          setListeningUi(false);
        },
        onEnd: function () {
          setListeningUi(false);
        }
      });
      return;
    }

    // Fallback sang ghi âm gửi /api/robot/stt (Whisper)
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
      audioChunks = [];
      mediaRecorder = new MediaRecorder(stream);
      mediaRecorder.ondataavailable = (e) => {
        if (e.data.size > 0) audioChunks.push(e.data);
      };
      mediaRecorder.onstop = async () => {
        stream.getTracks().forEach(t => t.stop());
        setListeningUi(false);
        setRobotState("analyzing");
        try {
          const blob = new Blob(audioChunks, { type: mediaRecorder.mimeType });
          const fd = new FormData();
          fd.append("audio", blob, "interview.webm");
          fd.append("language", mapLangToGatewayCode(config.language));
          const res = await fetch("/api/robot/stt", { method: "POST", body: fd });
          const data = await res.json();
          if (res.ok && data.transcript) {
            answerInput.value = (answerInput.value.trim() + " " + data.transcript.trim()).trim();
            updateLiveMetrics(answerInput.value);
          }
        } catch (err) {
          console.error("Lỗi nhận diện Whisper:", err);
        } finally {
          setRobotState("ready");
        }
      };
      mediaRecorder.start();
      setListeningUi(true);
    } catch (err) {
      alert("Không thể truy cập micro. Bạn có thể chuyển sang chế độ gõ văn bản.");
    }
  }

  function stopListening() {
    if (recognition) {
      try { recognition.stop(); } catch (_) {}
      recognition = null;
    }
    if (mediaRecorder && mediaRecorder.state === "recording") {
      mediaRecorder.stop();
    }
    setListeningUi(false);
  }

  // =========================
  // LOGGING & TURN RENDERING
  // =========================
  function appendLog(roleLabel, text, isUser) {
    const div = document.createElement("div");
    div.className = "iv-log-entry" + (isUser ? " is-user" : "");
    const strong = document.createElement("span");
    strong.className = "iv-log-role";
    strong.textContent = roleLabel;
    const p = document.createElement("div");
    p.textContent = text;
    div.appendChild(strong);
    div.appendChild(p);
    logBody.appendChild(div);
    logBody.scrollTop = logBody.scrollHeight;
  }

  function renderTurn(turn) {
    session.sessionId = turn.sessionId;
    session.questionId = turn.questionId;
    session.questionIndex = turn.questionIndex;
    session.totalQuestions = turn.totalQuestions;
    session.currentQuestionText = turn.robotMessage;
    session.currentTranslation = turn.vietnameseTranslation || "";
    session.currentHints = turn.hints || [];
    const isSessionDone = Boolean(turn.sessionCompleted || turn.completed);
    session.completed = isSessionDone;

    progressPill.textContent = `Câu ${turn.questionIndex + 1} / ${turn.totalQuestions}`;
    followUpPill.classList.toggle("iv-hidden", !turn.isFollowUp);
    if (cvFocusPill) {
      if (turn.cvFocusProject) {
        cvFocusPill.textContent = `Hỏi xoáy theo CV · Dự án: ${turn.cvFocusProject}`;
        cvFocusPill.classList.remove("iv-hidden");
      } else {
        cvFocusPill.textContent = "";
        cvFocusPill.classList.add("iv-hidden");
      }
    }
    if (ragContextPill) {
      if (turn.ragContextLabel) {
        ragContextPill.textContent = turn.ragContextLabel;
        ragContextPill.classList.remove("iv-hidden");
      } else {
        ragContextPill.textContent = "";
        ragContextPill.classList.add("iv-hidden");
      }
    }
    questionTextEl.textContent = turn.robotMessage;

    // Phụ đề 2 lớp có kiểm soát: mặc định ẨN bản dịch tiếng Việt
    subtitleBox.classList.add("iv-hidden");
    subtitleBox.textContent = session.currentTranslation;
    const canTranslate = config.bilingualMode && config.language !== "vi-VN";
    subtitleToggleBtn.classList.toggle("iv-hidden", !canTranslate);
    subtitleToggleBtn.textContent = "Hiện bản dịch tiếng Việt";

    // Phao cứu sinh: luôn ẩn mặc định cho câu mới
    hintBox.classList.add("iv-hidden");
    hintList.innerHTML = "";
    session.currentHints.forEach(function (h) {
      const li = document.createElement("li");
      li.textContent = h;
      hintList.appendChild(li);
    });
    hintToggleBtn.classList.toggle("iv-hidden", session.currentHints.length === 0);

    appendLog(turn.isFollowUp ? "LingoPrep (Hỏi xoáy)" : "LingoPrep", turn.robotMessage, false);

    // Reset ô nhập và đồng hồ cho câu mới
    stopAnswerTimer();
    session.elapsedSeconds = 0;
    answerInput.value = "";
    updateTimerDisplay();

    speakQuestion(turn.robotMessage);

    if (session.completed) {
      submitAnswerBtn.disabled = true;
      micMainBtn.disabled = true;
      answerInput.disabled = true;
      if (completedBanner) {
        completedBanner.classList.remove("iv-hidden");
      }
      finishNowBtn.textContent = "Kết thúc & chấm điểm";
      finishNowBtn.classList.add("is-highlighted");
    } else {
      submitAnswerBtn.disabled = false;
      micMainBtn.disabled = false;
      answerInput.disabled = false;
      if (completedBanner) {
        completedBanner.classList.add("iv-hidden");
      }
      finishNowBtn.classList.remove("is-highlighted");
    }
  }

  // =========================
  // API CALLS: START / ANSWER / TRANSLATE / EVALUATE / RETRY
  // =========================
  startBtn.addEventListener("click", async function () {
    config.bilingualMode = Boolean(bilingualToggle && bilingualToggle.checked);
    startBtn.disabled = true;
    startBtn.textContent = "Đang chuẩn bị phòng phỏng vấn...";

    try {
      const res = await fetch("/api/interview/start", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          industry: config.industry,
          level: config.level,
          language: config.language,
          personality: config.personality,
          speechRate: config.speechRate,
          bilingualMode: config.bilingualMode,
          jdSummary: jdTextarea ? jdTextarea.value.trim() : "",
          cvProfile: window.LingoPrepCvIntake ? window.LingoPrepCvIntake.getCvProfile() : null,
          cvSessionId: window.LingoPrepCvIntake ? window.LingoPrepCvIntake.getCvSessionId() : null
        })
      });

      if (!res.ok) throw new Error("HTTP " + res.status);
      const turn = await res.json();

      logBody.innerHTML = "";
      session.isSubmitting = false;
      session.completed = false;
      answerInput.disabled = false;
      if (completedBanner) {
        completedBanner.classList.add("iv-hidden");
      }
      finishNowBtn.textContent = "Kết thúc & chấm điểm";
      finishNowBtn.classList.remove("is-highlighted");
      showStage("room");
      renderTurn(turn);
    } catch (err) {
      alert("Không thể khởi tạo buổi phỏng vấn: " + err.message);
    } finally {
      startBtn.disabled = false;
      startBtn.innerHTML = '<i class="bi bi-play-fill"></i><span>Bắt đầu buổi phỏng vấn</span>';
    }
  });

  async function handleSubmitAnswer() {
    if (session.isSubmitting || session.completed || !session.sessionId) {
      return;
    }

    const text = answerInput.value.trim();
    if (!text) {
      answerInput.focus();
      return;
    }

    session.isSubmitting = true;
    stopListening();
    stopSpeaking();
    stopAnswerTimer();

    const duration = Math.max(1, session.elapsedSeconds || Math.max(5, Math.round(countWordsClient(text) / 2)));
    appendLog("Bạn", text, true);

    setRobotState("analyzing");
    submitAnswerBtn.disabled = true;
    submitAnswerBtn.innerHTML = '<i class="bi bi-hourglass-split"></i> Đang xử lý...';
    micMainBtn.disabled = true;
    answerInput.disabled = true;

    try {
      const res = await fetch("/api/interview/answer", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          sessionId: session.sessionId,
          answerText: text,
          durationSeconds: duration
        })
      });

      if (!res.ok) throw new Error("HTTP " + res.status);
      const nextTurn = await res.json();
      renderTurn(nextTurn);
    } catch (err) {
      alert("Không thể gửi câu trả lời: " + err.message);
      setRobotState("ready");
      if (!session.completed) {
        submitAnswerBtn.disabled = false;
        micMainBtn.disabled = false;
        answerInput.disabled = false;
      }
    } finally {
      session.isSubmitting = false;
      submitAnswerBtn.innerHTML = '<i class="bi bi-send-fill"></i> Gửi câu trả lời';
      if (session.completed) {
        submitAnswerBtn.disabled = true;
        micMainBtn.disabled = true;
        answerInput.disabled = true;
      }
    }
  }

  submitAnswerBtn.addEventListener("click", handleSubmitAnswer);
  micMainBtn.addEventListener("click", toggleMicListening);
  repeatBtn.addEventListener("click", () => speakQuestion(session.currentQuestionText));

  toggleTextModeBtn.addEventListener("click", function () {
    answerInput.focus();
    answerInput.scrollIntoView({ behavior: "smooth", block: "nearest" });
  });

  hintToggleBtn.addEventListener("click", function () {
    hintBox.classList.toggle("iv-hidden");
  });

  subtitleToggleBtn.addEventListener("click", async function () {
    const willShow = subtitleBox.classList.contains("iv-hidden");
    if (!willShow) {
      subtitleBox.classList.add("iv-hidden");
      subtitleToggleBtn.textContent = "Hiện bản dịch tiếng Việt";
      return;
    }

    if (!session.currentTranslation) {
      subtitleBox.textContent = "Đang dịch sang tiếng Việt...";
      subtitleBox.classList.remove("iv-hidden");
      try {
        const res = await fetch("/api/interview/translate", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            text: session.currentQuestionText,
            sourceLanguage: config.language
          })
        });
        const data = await res.json();
        session.currentTranslation = data.translation || "";
      } catch (_) {
        session.currentTranslation = "Không thể tải bản dịch lúc này.";
      }
    }

    subtitleBox.textContent = session.currentTranslation;
    subtitleBox.classList.remove("iv-hidden");
    subtitleToggleBtn.textContent = "Ẩn bản dịch tiếng Việt";
  });

  finishNowBtn.addEventListener("click", runEvaluation);
  if (completedEvaluateBtn) {
    completedEvaluateBtn.addEventListener("click", runEvaluation);
  }

  async function runEvaluation() {
    if (!session.sessionId) return;
    stopListening();
    stopSpeaking();
    stopAnswerTimer();
    setRobotState("analyzing");
    finishNowBtn.disabled = true;
    finishNowBtn.textContent = "Đang chấm điểm STAR...";
    if (completedEvaluateBtn) {
      completedEvaluateBtn.disabled = true;
    }

    try {
      const res = await fetch("/api/interview/evaluate", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ sessionId: session.sessionId })
      });
      if (!res.ok) throw new Error("HTTP " + res.status);
      const report = await res.json();
      session.report = report;
      saveReportToHistory(report);
      renderReport(report);
      showStage("report");
    } catch (err) {
      alert("Không thể tạo báo cáo chấm điểm: " + err.message);
    } finally {
      finishNowBtn.disabled = false;
      finishNowBtn.textContent = "Kết thúc & chấm điểm";
      if (completedEvaluateBtn) {
        completedEvaluateBtn.disabled = false;
      }
      setRobotState("ready");
    }
  }

  // =========================
  // RENDER REPORT + INLINE RETRY SINGLE QUESTION
  // =========================
  function highlightFillersHtml(text, fillerMap) {
    const escaped = (text || "")
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;");

    const keys = Object.keys(fillerMap || {}).sort((a, b) => b.length - a.length);
    if (keys.length === 0) return escaped;

    let result = escaped;
    for (const phrase of keys) {
      const safe = phrase.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
      const re = config.language === "ja-JP"
        ? new RegExp(`(${safe})`, "g")
        : new RegExp(`(^|[\\s,.;:!?])(${safe})(?=$|[\\s,.;:!?])`, "gi");
      result = config.language === "ja-JP"
        ? result.replace(re, '<mark class="iv-filler-mark">$1</mark>')
        : result.replace(re, '$1<mark class="iv-filler-mark">$2</mark>');
    }
    return result;
  }

  function renderReport(report) {
    reportOverall.textContent = `${report.overallScore}/100`;
    reportMeta.textContent = `${report.industry} · ${report.level} · ${report.language} · ${report.createdAt}`;
    reportModeBadge.textContent = report.evaluatedByAi
      ? "Chấm điểm bằng Ollama qwen3:1.7b (JSON)"
      : "Chấm điểm dự phòng nội bộ";

    const bars = [
      { label: "Situation", val: report.starScores.situation },
      { label: "Task", val: report.starScores.task },
      { label: "Action", val: report.starScores.action },
      { label: "Result", val: report.starScores.result },
      { label: "Bám sát", val: report.relevanceScore },
      { label: "Trôi chảy", val: report.fluencyScore }
    ];

    starBarsContainer.innerHTML = bars.map(b => `
      <div class="iv-bar-row">
        <span>${b.label}</span>
        <div class="iv-bar-track"><div class="iv-bar-fill" style="width:${b.val * 10}%"></div></div>
        <span class="iv-mono">${b.val}/10</span>
      </div>
    `).join("");

    reportMetricsSummary.textContent = `Tốc độ nói: ${report.averageWpm} WPM · Từ đệm lặp: ${report.totalFillerCount} lần`;
    reportStyleNote.textContent = report.languageStyleNote || "";

    reportFillerChips.innerHTML = "";
    const fillerEntries = Object.entries(report.fillerCounts || {});
    if (fillerEntries.length === 0) {
      reportFillerChips.innerHTML = '<span class="iv-help">Không phát hiện từ đệm lặp đáng kể.</span>';
    } else {
      fillerEntries.forEach(([word, count]) => {
        const chip = document.createElement("span");
        chip.className = "iv-filler-chip iv-mono";
        chip.textContent = `"${word}" × ${count}`;
        reportFillerChips.appendChild(chip);
      });
    }

    reportStrengths.innerHTML = "";
    (report.strengths || []).forEach(s => {
      const li = document.createElement("li");
      li.textContent = s;
      reportStrengths.appendChild(li);
    });

    reportImprovements.innerHTML = "";
    (report.improvements || []).forEach(s => {
      const li = document.createElement("li");
      li.textContent = s;
      reportImprovements.appendChild(li);
    });

    reportReviewsContainer.innerHTML = "";
    (report.questionReviews || []).forEach((rev, idx) => {
      const card = document.createElement("article");
      card.className = "iv-review-card";

      card.innerHTML = `
        <div class="iv-review-top">
          <h3 class="iv-review-q">Câu ${idx + 1}: ${escapeHtml(rev.questionText)}</h3>
          <span class="iv-progress-pill iv-mono">${rev.score}/100 · ${escapeHtml(rev.starMissing)}</span>
        </div>
        <div class="iv-compare-cols">
          <div class="iv-compare-box">
            <h4>Câu trả lời gốc (${rev.metrics ? rev.metrics.wpm : 0} WPM)</h4>
            <div>${highlightFillersHtml(rev.originalAnswer, rev.metrics ? rev.metrics.fillerCounts : {})}</div>
          </div>
          <div class="iv-compare-box is-improved">
            <h4>Bản gợi ý viết lại theo STAR</h4>
            <div>${escapeHtml(rev.improvedAnswer)}</div>
          </div>
        </div>
        <div class="iv-review-foot">
          <span><strong>Nhận xét:</strong> ${escapeHtml(rev.feedback)}</span>
          <button type="button" class="iv-btn-outline" data-open-retry="${escapeHtml(rev.questionId)}">
            <i class="bi bi-arrow-repeat"></i> Trả lời lại câu này
          </button>
        </div>
        <div class="iv-retry-drawer iv-hidden" data-retry-drawer="${escapeHtml(rev.questionId)}">
          <textarea class="iv-answer-input" placeholder="Nói hoặc gõ lại câu trả lời cải thiện cho câu này..." data-retry-input="${escapeHtml(rev.questionId)}"></textarea>
          <div class="iv-answer-footer">
            <button type="button" class="iv-btn-outline" data-retry-mic="${escapeHtml(rev.questionId)}">
              <i class="bi bi-mic"></i> Ghi âm lại
            </button>
            <button type="button" class="iv-btn-primary" data-retry-submit="${escapeHtml(rev.questionId)}">
              Chấm lại câu này
            </button>
          </div>
        </div>
      `;

      reportReviewsContainer.appendChild(card);
    });

    bindRetryHandlers();
  }

  function bindRetryHandlers() {
    reportReviewsContainer.querySelectorAll("[data-open-retry]").forEach(btn => {
      btn.addEventListener("click", () => {
        const qId = btn.getAttribute("data-open-retry");
        const drawer = reportReviewsContainer.querySelector(`[data-retry-drawer="${qId}"]`);
        if (drawer) drawer.classList.toggle("iv-hidden");
      });
    });

    reportReviewsContainer.querySelectorAll("[data-retry-mic]").forEach(btn => {
      btn.addEventListener("click", () => {
        const qId = btn.getAttribute("data-retry-mic");
        const input = reportReviewsContainer.querySelector(`[data-retry-input="${qId}"]`);
        if (!SpeechRecognitionCtor) {
          alert("Trình duyệt không hỗ trợ Web Speech API; bạn có thể gõ trực tiếp vào ô trên.");
          return;
        }
        if (retryRecognition) {
          try { retryRecognition.stop(); } catch (_) {}
          retryRecognition = null;
          btn.innerHTML = '<i class="bi bi-mic"></i> Ghi âm lại';
          return;
        }
        retryRecognition = new SpeechRecognitionCtor();
        retryRecognition.lang = config.language;
        retryRecognition.interimResults = true;
        btn.innerHTML = '<i class="bi bi-stop-circle"></i> Dừng ghi âm';
        let collected = input.value.trim() ? input.value.trim() + " " : "";
        retryRecognition.onresult = (ev) => {
          let interim = "";
          for (let i = ev.resultIndex; i < ev.results.length; i++) {
            const t = ev.results[i][0].transcript;
            if (ev.results[i].isFinal) collected += t.trim() + " ";
            else interim += t;
          }
          input.value = (collected + interim).trim();
        };
        retryRecognition.onend = () => {
          retryRecognition = null;
          btn.innerHTML = '<i class="bi bi-mic"></i> Ghi âm lại';
        };
        retryRecognition.start();
      });
    });

    reportReviewsContainer.querySelectorAll("[data-retry-submit]").forEach(btn => {
      btn.addEventListener("click", async () => {
        const qId = btn.getAttribute("data-retry-submit");
        const input = reportReviewsContainer.querySelector(`[data-retry-input="${qId}"]`);
        const newAnswer = input ? input.value.trim() : "";
        if (!newAnswer) {
          input.focus();
          return;
        }

        btn.disabled = true;
        btn.textContent = "Đang chấm lại...";
        try {
          const estSecs = Math.max(8, Math.round(countWordsClient(newAnswer) / 2));
          const res = await fetch("/api/interview/retry", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({
              sessionId: session.sessionId,
              questionId: qId,
              answerText: newAnswer,
              durationSeconds: estSecs
            })
          });
          if (!res.ok) throw new Error("HTTP " + res.status);
          const updatedReport = await res.json();
          session.report = updatedReport;
          saveReportToHistory(updatedReport);
          renderReport(updatedReport);
        } catch (err) {
          alert("Không thể chấm lại câu này: " + err.message);
        }
      });
    });
  }

  // =========================
  // EXPORT .MD / .TXT & SAVE LOCAL HISTORY
  // =========================
  function buildReportMarkdown(r) {
    const lines = [
      `# Báo cáo luyện phỏng vấn LingoPrep`,
      `- Thời gian: ${r.createdAt}`,
      `- Ngành nghề: ${r.industry} | Cấp độ: ${r.level} | Ngôn ngữ: ${r.language} | Tính cách: ${r.personality}`,
      `- Điểm tổng: ${r.overallScore}/100`,
      `- STAR: S=${r.starScores.situation}/10, T=${r.starScores.task}/10, A=${r.starScores.action}/10, R=${r.starScores.result}/10`,
      `- Bám sát: ${r.relevanceScore}/10 | Trôi chảy: ${r.fluencyScore}/10 | Tốc độ: ${r.averageWpm} WPM | Từ đệm: ${r.totalFillerCount}`,
      `- Văn phong ngôn ngữ: ${r.languageStyleNote}`,
      ``,
      `## Điểm mạnh`,
      ...(r.strengths || []).map(s => `- ${s}`),
      ``,
      `## Điểm cần cải thiện`,
      ...(r.improvements || []).map(s => `- ${s}`),
      ``,
      `## Đối chiếu chi tiết từng câu`
    ];

    (r.questionReviews || []).forEach((q, i) => {
      lines.push(
        ``,
        `### Câu ${i + 1} (${q.score}/100 - ${q.starMissing})`,
        `Câu hỏi: ${q.questionText}`,
        ``,
        `Câu trả lời gốc:`,
        `${q.originalAnswer}`,
        ``,
        `Bản gợi ý theo STAR:`,
        `${q.improvedAnswer}`,
        ``,
        `Nhận xét: ${q.feedback}`
      );
    });
    return lines.join("\n");
  }

  function triggerDownload(filename, content) {
    const blob = new Blob([content], { type: "text/plain;charset=utf-8" });
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = filename;
    document.body.appendChild(a);
    a.click();
    a.remove();
    URL.revokeObjectURL(url);
  }

  exportMdBtn.addEventListener("click", () => {
    if (!session.report) return;
    triggerDownload(`lingoprep-report-${Date.now()}.md`, buildReportMarkdown(session.report));
  });

  exportTxtBtn.addEventListener("click", () => {
    if (!session.report) return;
    triggerDownload(`lingoprep-report-${Date.now()}.txt`, buildReportMarkdown(session.report));
  });

  newSessionBtn.addEventListener("click", () => {
    stopSpeaking();
    stopListening();
    stopAnswerTimer();
    showStage("setup");
  });

  function saveReportToHistory(report) {
    try {
      const existing = JSON.parse(localStorage.getItem(HISTORY_STORAGE_KEY) || "[]");
      const filtered = existing.filter(item => item.sessionId !== report.sessionId);
      filtered.unshift(report);
      localStorage.setItem(HISTORY_STORAGE_KEY, JSON.stringify(filtered.slice(0, 30)));
    } catch (e) {
      console.warn("Không thể lưu lịch sử localStorage:", e);
    }
  }

  function escapeHtml(str) {
    return String(str || "")
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;");
  }
});
