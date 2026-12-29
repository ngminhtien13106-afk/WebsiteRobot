document.addEventListener("DOMContentLoaded", function () {

    const micButton = document.getElementById("mic-button");
    const messageInput = document.getElementById("chat-message-input");
    const micStatus = document.getElementById("mic-status");

    if (!micButton || !messageInput) return;

    const DEFAULT_STATUS_TEXT = (micStatus && micStatus.textContent.trim()) || "Câu trả lời của bạn";
    const MAX_RECORDING_MS = 120000; // Giới hạn an toàn 2 phút
    const MIN_RECORDING_MS = 250;
    const SILENCE_PEAK_THRESHOLD = 0.002; // Chỉ chặn im lặng tuyệt đối (mic tắt tiếng / không tín hiệu)
    const NON_SPEECH_PATTERN = /^(?:\s*(?:\[[^\]]*\]|\([^)]*\)|♪+|\.+))+\s*$/;

    let mediaRecorder = null;
    let activeStream = null;
    let audioChunks = [];
    let isInitializing = false;
    let isRecording = false;
    let isProcessing = false;
    let cancelPendingStop = false;
    let recordingStartTime = 0;
    let timerInterval = null;
    let maxDurationTimeout = null;

    // Giám sát mức âm lượng tối đa để tránh gửi audio hoàn toàn câm lên Whisper
    let audioContext = null;
    let analyserFrameId = null;
    let peakAmplitude = 0;
    let hasAudioMonitor = false;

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

    function getSelectedSpeakLanguage() {
        const activeSpeakOption = document.querySelector(".language-option-speak.active");
        return (
            (activeSpeakOption && activeSpeakOption.dataset.language) ||
            window.selectedSpeakLanguage ||
            localStorage.getItem("speakLanguage") ||
            "auto"
        );
    }

    // Gắn chọn ngôn ngữ micro bằng Vanilla JS (không phụ thuộc jQuery CDN)
    function initSpeakLanguageSelector() {
        const options = document.querySelectorAll(".language-option-speak");
        if (!options.length) return;

        const saved = localStorage.getItem("speakLanguage") || "auto";
        window.selectedSpeakLanguage = saved;

        const syncUI = (lang) => {
            options.forEach(item => {
                item.classList.toggle("active", item.dataset.language === lang);
            });
        };

        syncUI(saved);

        options.forEach(option => {
            option.addEventListener("click", function () {
                const selected = this.dataset.language || "auto";
                localStorage.setItem("speakLanguage", selected);
                window.selectedSpeakLanguage = selected;
                syncUI(selected);
            });
        });
    }

    initSpeakLanguageSelector();

    function stopRecording({ cancel = false } = {}) {
        if (!isRecording && !mediaRecorder) return;

        cancelPendingStop = cancel;
        isRecording = false;
        clearTimers();
        stopAudioMonitor();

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

    micButton.addEventListener("click", async function () {
        if (isInitializing || isProcessing) {
            return;
        }

        if (isRecording) {
            stopRecording({ cancel: false });
            return;
        }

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

        // Dừng giọng đọc RoboMate nếu đang nói khi người dùng bấm mic
        if (typeof window.stopRoboMateAudio === "function") {
            window.stopRoboMateAudio();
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
                setMicStatus("Đang nhận diện giọng nói...");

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
            recordingStartTime = Date.now();
            isRecording = true;
            isInitializing = false;

            startAudioMonitor(stream);
            setButtonState("recording");
            setMicStatus("Đang nghe... (00:00)");

            timerInterval = setInterval(() => {
                if (!isRecording) return;
                setMicStatus(`Đang nghe... (${formatElapsed(Date.now() - recordingStartTime)})`);
            }, 500);

            maxDurationTimeout = setTimeout(() => {
                if (isRecording) {
                    stopRecording({ cancel: false });
                }
            }, MAX_RECORDING_MS);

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
    });
});
