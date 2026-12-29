document.addEventListener("DOMContentLoaded", function () {

    const micButton = document.getElementById("mic-button");
    const messageInput = document.getElementById("chat-message-input");
    const micStatus = document.getElementById("mic-status");

    if (!micButton || !messageInput) return;

    const VOICE_ENGINE_STORAGE_KEY = "chatVoiceEngine";
    const DEFAULT_STATUS_TEXT = (micStatus && micStatus.textContent.trim()) || "Câu trả lời của bạn";
    const MAX_RECORDING_MS = 120000; // Giới hạn an toàn 2 phút
    const MIN_RECORDING_MS = 250;
    const SILENCE_PEAK_THRESHOLD = 0.002; // Chỉ chặn im lặng tuyệt đối (mic tắt tiếng / không tín hiệu)
    const NON_SPEECH_PATTERN = /^(?:\s*(?:\[[^\]]*\]|\([^)]*\)|♪+|\.+))+\s*$/;

    let mediaRecorder = null;
    let activeStream = null;
    let activeRecognition = null;
    let audioChunks = [];
    let isInitializing = false;
    let isRecording = false;
    let isProcessing = false;
    let cancelPendingStop = false;
    let webSpeechHadError = false;
    let recordingStartTime = 0;
    let timerInterval = null;
    let maxDurationTimeout = null;

    // Giám sát mức âm lượng tối đa để tránh gửi audio hoàn toàn câm lên Whisper
    let audioContext = null;
    let analyserFrameId = null;
    let peakAmplitude = 0;
    let hasAudioMonitor = false;

    function getInterviewEngine() {
        return window.InterviewVoiceEngine || null;
    }

    function setMicStatus(text) {
        if (micStatus) {
            micStatus.textContent = text;
        }
    }

    function setButtonState(state) {
        if (state === "initializing") {
            micButton.disabled = true;
            micButton.classList.remove("recording");
            micButton.setAttribute("aria-pressed", "false");
            micButton.title = "Đang mở micro...";
            micButton.innerHTML = `<i class="fa-solid fa-microphone"></i>`;
            return;
        }

        if (state === "recording") {
            micButton.disabled = false;
            micButton.classList.add("recording");
            micButton.setAttribute("aria-pressed", "true");
            micButton.title = "Đang ghi âm — bấm để dừng";
            micButton.innerHTML = `<i class="fa-solid fa-stop"></i>`;
            return;
        }

        if (state === "processing") {
            micButton.disabled = true;
            micButton.classList.remove("recording");
            micButton.setAttribute("aria-pressed", "false");
            micButton.title = "Đang nhận diện giọng nói...";
            micButton.innerHTML = `<i class="fa-solid fa-spinner fa-spin"></i>`;
            return;
        }

        micButton.disabled = false;
        micButton.classList.remove("recording");
        micButton.setAttribute("aria-pressed", "false");
        micButton.title = "Ghi âm giọng nói";
        micButton.innerHTML = `<i class="fa-solid fa-microphone"></i>`;
    }

    function formatElapsed(ms) {
        const totalSeconds = Math.max(0, Math.floor(ms / 1000));
        const minutes = String(Math.floor(totalSeconds / 60)).padStart(2, "0");
        const seconds = String(totalSeconds % 60).padStart(2, "0");
        return `${minutes}:${seconds}`;
    }

    function clearTimers() {
        if (timerInterval) {
            clearInterval(timerInterval);
            timerInterval = null;
        }
        if (maxDurationTimeout) {
            clearTimeout(maxDurationTimeout);
            maxDurationTimeout = null;
        }
    }

    function stopAudioMonitor() {
        if (analyserFrameId) {
            cancelAnimationFrame(analyserFrameId);
            analyserFrameId = null;
        }
        if (audioContext) {
            try {
                audioContext.close();
            } catch (_) {
                // Bỏ qua lỗi khi đóng AudioContext
            }
            audioContext = null;
        }
    }

    function releaseStream() {
        if (activeStream) {
            activeStream.getTracks().forEach(track => track.stop());
            activeStream = null;
        }
    }

    function cleanupRecordingResources() {
        clearTimers();
        stopAudioMonitor();
        releaseStream();
    }

    function startAudioMonitor(stream) {
        peakAmplitude = 0;
        hasAudioMonitor = false;

        const AudioContextCtor = window.AudioContext || window.webkitAudioContext;
        if (!AudioContextCtor) return;

        try {
            audioContext = new AudioContextCtor();
            const source = audioContext.createMediaStreamSource(stream);
            const analyser = audioContext.createAnalyser();
            analyser.fftSize = 1024;
            source.connect(analyser);

            const samples = new Float32Array(analyser.fftSize);
            hasAudioMonitor = true;

            const sampleLevel = () => {
                if (!isRecording || !audioContext) return;
                analyser.getFloatTimeDomainData(samples);
                for (let i = 0; i < samples.length; i++) {
                    const abs = Math.abs(samples[i]);
                    if (abs > peakAmplitude) {
                        peakAmplitude = abs;
                    }
                }
                analyserFrameId = requestAnimationFrame(sampleLevel);
            };

            analyserFrameId = requestAnimationFrame(sampleLevel);
        } catch (err) {
            console.warn("Không thể khởi tạo bộ đo mức âm thanh:", err);
            stopAudioMonitor();
            hasAudioMonitor = false;
        }
    }

    function pickSupportedMimeType() {
        if (typeof MediaRecorder === "undefined" || typeof MediaRecorder.isTypeSupported !== "function") {
            return "";
        }
        const candidates = [
            "audio/webm;codecs=opus",
            "audio/webm",
            "audio/ogg;codecs=opus",
            "audio/mp4"
        ];
        return candidates.find(type => MediaRecorder.isTypeSupported(type)) || "";
    }

    function getFilenameForMimeType(mimeType) {
        const lower = (mimeType || "").toLowerCase();
        if (lower.includes("ogg")) return "recording.ogg";
        if (lower.includes("mp4") || lower.includes("m4a")) return "recording.mp4";
        if (lower.includes("wav")) return "recording.wav";
        return "recording.webm";
    }

    function sanitizeTranscript(rawText) {
        const trimmed = (rawText || "").trim();
        if (!trimmed || NON_SPEECH_PATTERN.test(trimmed)) {
            return "";
        }
        return trimmed;
    }

    const RESPONSE_LANG_TO_SPEAK_CODE = {
        Vietnamese: "vi",
        Korean: "ko",
        English: "en",
        Japanese: "ja"
    };

    function getFallbackSpeakCodeFromResponse() {
        const respLang = getSelectedResponseLanguage();
        return RESPONSE_LANG_TO_SPEAK_CODE[respLang] || "vi";
    }

    function getSelectedSpeakLanguage() {
        const activeSpeakOption = document.querySelector(".language-option-speak.active");
        const lang = (
            (activeSpeakOption && activeSpeakOption.dataset.language) ||
            window.selectedSpeakLanguage ||
            localStorage.getItem("speakLanguage") ||
            "auto"
        );
        if (getChatVoiceEngine() === "webspeech" && lang === "auto") {
            return getFallbackSpeakCodeFromResponse();
        }
        return lang;
    }

    function getSelectedResponseLanguage() {
        const activeResponseOption = document.querySelector(".language-option.active");
        return (
            (activeResponseOption && activeResponseOption.dataset.language) ||
            localStorage.getItem("responseLanguage") ||
            "English"
        );
    }

    // =========================================================
    // TÁI SỬ DỤNG BỘ CHỌN NGUỒN GIỌNG NÓI TỪ interview-studio.js
    // =========================================================
    const interviewEngine = getInterviewEngine();
    let syncSpeakLanguageOptions = null;

    const voiceEngineController = interviewEngine
        ? interviewEngine.bindVoiceEngineSelector({
            selector: "[data-voice-engine]",
            storageKey: VOICE_ENGINE_STORAGE_KEY,
            defaultEngine: "webspeech",
            onChange: function (nextEngine) {
                stopRecording({ cancel: true });
                if (typeof window.stopRoboMateAudio === "function") {
                    window.stopRoboMateAudio();
                }
                if (typeof syncSpeakLanguageOptions === "function") {
                    syncSpeakLanguageOptions(nextEngine);
                }
                console.log("Nguồn giọng nói & nhận diện:", nextEngine);
            }
        })
        : null;

    function getChatVoiceEngine() {
        if (voiceEngineController) {
            return voiceEngineController.getEngine();
        }
        return localStorage.getItem(VOICE_ENGINE_STORAGE_KEY) === "gateway"
            ? "gateway"
            : "webspeech";
    }

    window.getChatVoiceEngine = getChatVoiceEngine;

    // Gắn chọn ngôn ngữ micro bằng Vanilla JS (không phụ thuộc jQuery CDN)
    function initSpeakLanguageSelector() {
        const options = Array.from(document.querySelectorAll(".language-option-speak"));
        if (!options.length) return;

        const autoOption = options.find(item => item.dataset.language === "auto");

        const setActiveSpeakLang = (lang) => {
            localStorage.setItem("speakLanguage", lang);
            window.selectedSpeakLanguage = lang;
            options.forEach(item => {
                item.classList.toggle("active", item.dataset.language === lang);
            });
        };

        syncSpeakLanguageOptions = (engine) => {
            const disableAuto = engine === "webspeech";

            if (autoOption) {
                autoOption.classList.toggle("is-disabled", disableAuto);
                autoOption.setAttribute("aria-disabled", disableAuto ? "true" : "false");
                if (disableAuto) {
                    autoOption.title = "Web Speech API không hỗ trợ tự nhận diện — hãy chọn ngôn ngữ cụ thể hoặc chuyển sang FastAPI AI Gateway";
                } else {
                    autoOption.removeAttribute("title");
                }
            }

            const current = window.selectedSpeakLanguage || localStorage.getItem("speakLanguage") || "auto";
            if (disableAuto && current === "auto") {
                setActiveSpeakLang(getFallbackSpeakCodeFromResponse());
            } else {
                options.forEach(item => {
                    item.classList.toggle("active", item.dataset.language === current);
                });
            }
        };

        const saved = localStorage.getItem("speakLanguage") || "auto";
        window.selectedSpeakLanguage = saved;
        syncSpeakLanguageOptions(getChatVoiceEngine());

        options.forEach(option => {
            option.addEventListener("click", function () {
                if (this.classList.contains("is-disabled") || this.getAttribute("aria-disabled") === "true") {
                    return;
                }
                const selected = this.dataset.language || "auto";
                setActiveSpeakLang(selected);
            });
        });
    }

    initSpeakLanguageSelector();

    function startRecordingTimer(labelPrefix) {
        recordingStartTime = Date.now();
        setMicStatus(`${labelPrefix} (00:00)`);

        timerInterval = setInterval(() => {
            if (!isRecording) return;
            setMicStatus(`${labelPrefix} (${formatElapsed(Date.now() - recordingStartTime)})`);
        }, 500);

        maxDurationTimeout = setTimeout(() => {
            if (isRecording) {
                stopRecording({ cancel: false });
            }
        }, MAX_RECORDING_MS);
    }

    function stopRecording({ cancel = false } = {}) {
        if (!isRecording && !mediaRecorder && !activeRecognition) return;

        cancelPendingStop = cancel;
        isRecording = false;
        clearTimers();
        stopAudioMonitor();

        // 1. Dừng Web Speech API nếu đang chạy
        if (activeRecognition) {
            const controller = activeRecognition;
            activeRecognition = null;
            setButtonState("idle");
            if (cancel) {
                setMicStatus(DEFAULT_STATUS_TEXT);
                controller.abort();
            } else {
                controller.stop();
            }
            return;
        }

        // 2. Dừng MediaRecorder (FastAPI AI Gateway)
        if (mediaRecorder && mediaRecorder.state === "recording") {
            if (cancel) {
                setButtonState("idle");
                setMicStatus(DEFAULT_STATUS_TEXT);
            } else {
                setButtonState("processing");
                setMicStatus("Đang nhận diện giọng nói...");
            }
            try {
                mediaRecorder.stop();
            } catch (err) {
                console.warn("Lỗi khi dừng MediaRecorder:", err);
                releaseStream();
                mediaRecorder = null;
                isProcessing = false;
                setButtonState("idle");
            }
        } else {
            releaseStream();
            mediaRecorder = null;
            setButtonState("idle");
        }
    }

    // Cho phép chatRobot-control.js hủy ghi âm khi gửi tin hoặc tạo phiên mới
    window.stopVoiceRecording = () => stopRecording({ cancel: true });

    window.addEventListener("pagehide", () => {
        stopRecording({ cancel: true });
    });

    // =========================================================
    // CHẾ ĐỘ 1: WEB SPEECH API (Tái sử dụng từ interview-studio.js)
    // =========================================================
    function startWebSpeechListening() {
        const engineApi = getInterviewEngine();
        if (!engineApi || !engineApi.isRecognitionSupported()) {
            return false;
        }

        const speakLang = getSelectedSpeakLanguage();
        const fallbackLang = getSelectedResponseLanguage();
        const resolvedBcp47 = engineApi.toBcp47(speakLang, fallbackLang);

        cancelPendingStop = false;
        webSpeechHadError = false;
        isInitializing = true;
        setButtonState("initializing");
        setMicStatus("Đang mở Web Speech API...");

        try {
            activeRecognition = engineApi.startRecognition({
                lang: speakLang,
                fallbackLang: fallbackLang,
                continuous: true,
                interimResults: true,
                baseText: messageInput.value,
                onStart: ({ lang }) => {
                    isInitializing = false;
                    isRecording = true;
                    setButtonState("recording");
                    startRecordingTimer(`Đang nghe (${lang || resolvedBcp47})...`);
                },
                onTranscript: (combinedText) => {
                    if (cancelPendingStop) return;
                    messageInput.value = combinedText;
                },
                onError: (code, friendlyMessage) => {
                    console.warn("Web Speech API error:", code);
                    isInitializing = false;
                    isRecording = false;
                    clearTimers();
                    activeRecognition = null;
                    setButtonState("idle");
                    if (!cancelPendingStop && friendlyMessage) {
                        webSpeechHadError = true;
                        setMicStatus(friendlyMessage);
                    }
                },
                onEnd: () => {
                    const wasCancelled = cancelPendingStop;
                    const hadError = webSpeechHadError;
                    isInitializing = false;
                    isRecording = false;
                    clearTimers();
                    activeRecognition = null;
                    cancelPendingStop = false;
                    webSpeechHadError = false;
                    setButtonState("idle");

                    if (wasCancelled) {
                        setMicStatus(DEFAULT_STATUS_TEXT);
                        return;
                    }

                    if (!hadError) {
                        if (messageInput.value.trim()) {
                            messageInput.focus();
                            setMicStatus(DEFAULT_STATUS_TEXT);
                        } else {
                            setMicStatus("Không nghe rõ giọng nói, hãy thử lại");
                        }
                    }
                }
            });
            return true;
        } catch (err) {
            console.warn("Không thể khởi động Web Speech API, chuyển sang Gateway:", err);
            isInitializing = false;
            isRecording = false;
            activeRecognition = null;
            setButtonState("idle");
            return false;
        }
    }

    // =========================================================
    // CHẾ ĐỘ 2: FASTAPI AI GATEWAY (MediaRecorder -> Whisper.cpp)
    // =========================================================
    async function startGatewayRecording() {
        if (!navigator.mediaDevices || typeof navigator.mediaDevices.getUserMedia !== "function") {
            const hint = window.isSecureContext
                ? "Trình duyệt không hỗ trợ ghi âm microphone"
                : "Microphone yêu cầu truy cập qua HTTPS hoặc localhost";
            setMicStatus(hint);
            return;
        }

        if (typeof window.MediaRecorder === "undefined") {
            setMicStatus("Trình duyệt không hỗ trợ MediaRecorder");
            return;
        }

        isInitializing = true;
        cancelPendingStop = false;
        setButtonState("initializing");
        setMicStatus("Đang mở microphone...");

        try {
            const stream = await navigator.mediaDevices.getUserMedia({
                audio: {
                    echoCancellation: true,
                    noiseSuppression: true,
                    autoGainControl: true
                }
            });

            activeStream = stream;
            audioChunks = [];

            const preferredMime = pickSupportedMimeType();
            const recorder = preferredMime
                ? new MediaRecorder(stream, { mimeType: preferredMime })
                : new MediaRecorder(stream);
            mediaRecorder = recorder;

            recorder.ondataavailable = function (event) {
                if (event.data && event.data.size > 0) {
                    audioChunks.push(event.data);
                }
            };

            recorder.onerror = function (event) {
                console.error("Lỗi MediaRecorder:", event.error || event);
                isRecording = false;
                isProcessing = false;
                cleanupRecordingResources();
                mediaRecorder = null;
                setButtonState("idle");
                setMicStatus("Lỗi trong quá trình ghi âm, hãy thử lại");
            };

            recorder.onstop = async function () {
                const wasCancelled = cancelPendingStop;
                const durationMs = Date.now() - recordingStartTime;
                const recordedPeak = peakAmplitude;
                const monitoredAudio = hasAudioMonitor;
                const resolvedMime = recorder.mimeType || preferredMime || "audio/webm";
                const chunks = audioChunks.slice();

                // Nhả phần cứng microphone ngay lập tức khi dừng ghi âm
                cleanupRecordingResources();
                mediaRecorder = null;
                audioChunks = [];
                isRecording = false;
                cancelPendingStop = false;

                if (wasCancelled) {
                    isProcessing = false;
                    setButtonState("idle");
                    setMicStatus(DEFAULT_STATUS_TEXT);
                    return;
                }

                const audioBlob = new Blob(chunks, { type: resolvedMime });

                if (audioBlob.size === 0 || durationMs < MIN_RECORDING_MS) {
                    isProcessing = false;
                    setButtonState("idle");
                    setMicStatus("Ghi âm quá ngắn, hãy bấm micro và nói rõ hơn");
                    return;
                }

                if (monitoredAudio && recordedPeak < SILENCE_PEAK_THRESHOLD) {
                    isProcessing = false;
                    setButtonState("idle");
                    setMicStatus("Không phát hiện âm thanh từ micro, hãy kiểm tra micro và thử lại");
                    return;
                }

                isProcessing = true;
                setButtonState("processing");
                setMicStatus("Đang nhận diện giọng nói (Whisper)...");

                const formData = new FormData();
                formData.append("audio", audioBlob, getFilenameForMimeType(resolvedMime));

                const speakLanguage = getSelectedSpeakLanguage();
                formData.append("language", speakLanguage);

                console.log("Ngôn ngữ gửi Whisper:", speakLanguage);

                try {
                    const response = await fetch("/api/robot/stt", {
                        method: "POST",
                        body: formData
                    });

                    const responseText = await response.text();
                    let data = null;
                    try {
                        data = JSON.parse(responseText);
                    } catch (_) {
                        // Response không phải JSON
                    }

                    if (!response.ok) {
                        const serverMsg = (data && data.message) || responseText || `HTTP ${response.status}`;
                        throw new Error(serverMsg);
                    }

                    const transcript = sanitizeTranscript(data && data.transcript);

                    if (data && data.status === "success" && transcript) {
                        const existing = messageInput.value.trim();
                        messageInput.value = existing ? `${existing} ${transcript}` : transcript;
                        messageInput.focus();
                        setMicStatus(DEFAULT_STATUS_TEXT);
                    } else {
                        setMicStatus("Không nghe rõ giọng nói, hãy thử lại");
                    }

                } catch (error) {
                    console.error("Lỗi STT:", error);
                    setMicStatus("Không thể nhận diện giọng nói");
                } finally {
                    isProcessing = false;
                    setButtonState("idle");
                }
            };

            recorder.start();
            isRecording = true;
            isInitializing = false;

            startAudioMonitor(stream);
            setButtonState("recording");
            startRecordingTimer("Đang nghe (Whisper)...");

        } catch (error) {
            console.error("Lỗi microphone:", error);
            isInitializing = false;
            isRecording = false;
            cleanupRecordingResources();
            mediaRecorder = null;
            setButtonState("idle");

            if (error && (error.name === "NotAllowedError" || error.name === "PermissionDeniedError")) {
                setMicStatus("Bạn đã từ chối quyền truy cập microphone");
            } else if (error && (error.name === "NotFoundError" || error.name === "DevicesNotFoundError")) {
                setMicStatus("Không tìm thấy thiết bị microphone");
            } else {
                setMicStatus("Không thể truy cập microphone");
            }
        }
    }

    micButton.addEventListener("click", async function () {
        if (isInitializing || isProcessing) {
            return;
        }

        if (isRecording) {
            stopRecording({ cancel: false });
            return;
        }

        // Dừng giọng đọc RoboMate nếu đang nói khi người dùng bấm mic
        if (typeof window.stopRoboMateAudio === "function") {
            window.stopRoboMateAudio();
        }

        const engine = getChatVoiceEngine();
        if (engine === "webspeech") {
            const started = startWebSpeechListening();
            if (started) {
                return;
            }
            // Trình duyệt không hỗ trợ Web Speech API -> tự fallback sang FastAPI AI Gateway
        }

        await startGatewayRecording();
    });
});
