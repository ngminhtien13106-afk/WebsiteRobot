document.addEventListener("DOMContentLoaded", async function () {

    const chatForm = document.getElementById("chatInputForm");
    const chatInput = document.getElementById("chat-message-input");
    const chatDisplay = document.getElementById("chatDisplayBox");
    const btnScrollBottom = document.getElementById("btnScrollBottom");
    const sendButton = document.getElementById("btnSendChat");
    const btnNewConser = document.getElementById("btnNewConver");
    const webSearchToggleBtn = document.getElementById("btnWebSearchToggle");
    const currentConversationElement = document.getElementById("currentConversationId");
    const pageConversationId = currentConversationElement?.value;

    if (!chatForm || !chatInput || !chatDisplay || !sendButton) {
        console.error("Không tìm thấy thành phần chat!");
        return;
    }

    // Trạng thái bật/tắt Tìm kiếm web (lưu trong localStorage, mặc định tắt để chat nhanh)
    const WEB_SEARCH_STORAGE_KEY = "chatUseWebSearch";
    let useWebSearch = localStorage.getItem(WEB_SEARCH_STORAGE_KEY) === "true";

    function syncWebSearchToggleUI() {
        if (!webSearchToggleBtn) return;
        webSearchToggleBtn.classList.toggle("is-active", useWebSearch);
        webSearchToggleBtn.setAttribute("aria-checked", useWebSearch ? "true" : "false");
    }

    syncWebSearchToggleUI();

    if (webSearchToggleBtn) {
        webSearchToggleBtn.addEventListener("click", function () {
            useWebSearch = !useWebSearch;
            localStorage.setItem(WEB_SEARCH_STORAGE_KEY, String(useWebSearch));
            syncWebSearchToggleUI();
        });
    }

    // Ngôn ngữ RoboMate sẽ sử dụng để trả lời (đồng bộ với .language-option[data-language])
    let selectedResponseLanguage =
        localStorage.getItem("responseLanguage") || "English";

    const LANGUAGE_TO_TTS_CODE = {
        Vietnamese: "vi",
        Korean: "ko",
        English: "en",
        Japanese: "ja",
        Chinese: "na"
    };

    function getTtsLanguageCode(responseLanguage) {
        return LANGUAGE_TO_TTS_CODE[responseLanguage] || "en";
    }

    function syncActiveResponseLanguageUI(lang) {
        document.querySelectorAll(".language-option").forEach(item => {
            item.classList.toggle("active", item.dataset.language === lang);
        });
    }

    syncActiveResponseLanguageUI(selectedResponseLanguage);

    // LANGUAGE SELECTION
    document.querySelectorAll(".language-option").forEach(option => {
        option.addEventListener("click", function (event) {
            event.preventDefault();

            selectedResponseLanguage = this.dataset.language || "English";
            localStorage.setItem("responseLanguage", selectedResponseLanguage);
            syncActiveResponseLanguageUI(selectedResponseLanguage);
        });
    });

    // =========================================================
    // TÁCH CÂU PHÍA FRONTEND (dùng cho nút loa nghe lại từng câu)
    // =========================================================
    const ABBREVIATIONS = new Set([
        "mr.", "mrs.", "ms.", "dr.", "prof.", "sr.", "jr.",
        "etc.", "e.g.", "i.e.", "vs.", "inc.", "ltd.", "co.", "st."
    ]);

    function splitIntoSentences(text, softMaxChars = 180) {
        if (!text || !text.trim()) return [];

        const lines = text.split(/\n+/).map(l => l.trim()).filter(Boolean);
        const sentences = [];

        for (const line of lines) {
            let start = 0;

            for (let i = 0; i < line.length; i++) {
                const c = line[i];

                // Dấu kết câu CJK (Nhật / Trung)
                if (c === "。" || c === "！" || c === "？") {
                    const chunk = line.slice(start, i + 1).trim();
                    if (chunk) sentences.push(chunk);
                    start = i + 1;
                    continue;
                }

                // Dấu kết câu Latin / Tiếng Việt / Tiếng Hàn
                if (c === "." || c === "!" || c === "?") {
                    const next = line[i + 1];
                    if (next === "." || next === "!" || next === "?") {
                        continue;
                    }

                    let endPos = i + 1;
                    while (endPos < line.length && `"'')]}”’`.includes(line[endPos])) {
                        endPos++;
                    }

                    const atEnd = endPos >= line.length;
                    const followedBySpace = !atEnd && /\s/.test(line[endPos]);

                    if (!atEnd && !followedBySpace) {
                        continue;
                    }

                    if (c === ".") {
                        // Số thập phân: 3.14
                        if (i > 0 && i + 1 < line.length && /\d/.test(line[i - 1]) && /\d/.test(line[i + 1])) {
                            continue;
                        }
                        // Đánh số đầu dòng: "1. "
                        if (/^\s*\d+\.$/.test(line.slice(start, i + 1))) {
                            continue;
                        }
                        // Từ viết tắt phổ biến: Mr., Dr., ...
                        let wordStart = i;
                        while (wordStart > start && !/\s/.test(line[wordStart - 1])) {
                            wordStart--;
                        }
                        const word = line.slice(wordStart, i + 1).toLowerCase();
                        if (ABBREVIATIONS.has(word)) {
                            continue;
                        }
                        if (word.length === 2 && /[A-Z]/.test(line[wordStart])) {
                            continue;
                        }
                    }

                    const chunk = line.slice(start, endPos).trim();
                    if (chunk) sentences.push(chunk);
                    start = endPos;
                    while (start < line.length && /\s/.test(line[start])) {
                        start++;
                    }
                    i = start - 1;
                }
            }

            let remainder = line.slice(start).trim();
            while (remainder.length > softMaxChars) {
                let cut = -1;
                for (let j = softMaxChars; j >= 60; j--) {
                    if (",;:、，".includes(remainder[j])) {
                        cut = j + 1;
                        break;
                    }
                }
                if (cut < 0) {
                    for (let j = softMaxChars; j >= 80; j--) {
                        if (/\s/.test(remainder[j])) {
                            cut = j + 1;
                            break;
                        }
                    }
                }
                if (cut < 0) {
                    break;
                }
                const part = remainder.slice(0, cut).trim();
                if (part) sentences.push(part);
                remainder = remainder.slice(cut).trim();
            }

            if (remainder) {
                sentences.push(remainder);
            }
        }

        return sentences;
    }

    // =========================================================
    // HÀNG ĐỢI PHÁT ÂM THANH THEO TỪNG CÂU (Auto-Speak + Replay)
    // Tái sử dụng InterviewVoiceEngine (Web Speech API) & FastAPI AI Gateway
    // =========================================================
    function getActiveVoiceEngine() {
        if (typeof window.getChatVoiceEngine === "function") {
            return window.getChatVoiceEngine();
        }
        return localStorage.getItem("chatVoiceEngine") === "gateway" ? "gateway" : "webspeech";
    }

    function shouldUseWebSpeechTts() {
        return (
            getActiveVoiceEngine() === "webspeech" &&
            Boolean(window.InterviewVoiceEngine && window.InterviewVoiceEngine.isSynthesisSupported())
        );
    }

    class SentenceAudioQueue {
        constructor() {
            this.sessionId = 0;
            this.queue = [];
            this.isPlaying = false;
            this.currentAudio = null;
            this.currentAudioUrl = null;
            this.activeButton = null;
            this.abortController = null;
            this.isAutoSpeak = false;
            this.useWebSpeech = false;
        }

        startSession(button = null, { autoSpeak = false } = {}) {
            this.stop();
            this.sessionId += 1;
            this.abortController = new AbortController();
            this.activeButton = button;
            this.isAutoSpeak = autoSpeak;
            this.useWebSpeech = shouldUseWebSpeechTts();
            this._setButtonState(button, this.useWebSpeech ? "playing" : "loading");
            return this.sessionId;
        }

        stop() {
            this.sessionId += 1;
            this.queue = [];
            this.isPlaying = false;

            if (this.abortController) {
                this.abortController.abort();
                this.abortController = null;
            }

            if (window.InterviewVoiceEngine) {
                window.InterviewVoiceEngine.stopSpeaking();
            } else if ("speechSynthesis" in window) {
                window.speechSynthesis.cancel();
            }

            if (this.currentAudio) {
                this.currentAudio.onended = null;
                this.currentAudio.onerror = null;
                this.currentAudio.pause();
                this.currentAudio.currentTime = 0;
                this.currentAudio = null;
            }

            if (this.currentAudioUrl) {
                URL.revokeObjectURL(this.currentAudioUrl);
                this.currentAudioUrl = null;
            }

            if (this.activeButton) {
                this._setButtonState(this.activeButton, "idle");
                this.activeButton = null;
            }
        }

        isActiveForButton(button) {
            return Boolean(button && this.activeButton === button && (this.isPlaying || this.queue.length > 0));
        }

        enqueue(text, languageCode, sessionId) {
            if (sessionId !== this.sessionId) return;
            const cleaned = (text || "").trim();
            if (!cleaned) return;

            const item = {
                text: cleaned,
                languageCode,
                fetchPromise: null
            };
            this.queue.push(item);

            // Chỉ prefetch TTS từ FastAPI khi đang ở chế độ Gateway
            if (!this.useWebSpeech) {
                this._prefetchAhead(sessionId);
            }

            if (!this.isPlaying) {
                this._drain(sessionId);
            }
        }

        finishEnqueue(sessionId) {
            if (sessionId !== this.sessionId) return;
            if (!this.isPlaying && this.queue.length === 0 && this.activeButton) {
                this._setButtonState(this.activeButton, "idle");
                this.activeButton = null;
            }
        }

        _prefetchAhead(sessionId) {
            if (this.useWebSpeech || sessionId !== this.sessionId) return;
            const limit = Math.min(2, this.queue.length);
            for (let i = 0; i < limit; i++) {
                const item = this.queue[i];
                if (!item.fetchPromise) {
                    item.fetchPromise = this._fetchTtsBlob(item.text, item.languageCode, sessionId);
                }
            }
        }

        async _fetchTtsBlob(text, languageCode, sessionId) {
            const signal = this.abortController?.signal;
            const response = await fetch("/api/robot/tts", {
                method: "POST",
                headers: {
                    "Content-Type": "application/json"
                },
                body: JSON.stringify({
                    text: text,
                    language: languageCode
                }),
                signal
            });

            if (sessionId !== this.sessionId) {
                return null;
            }

            // 204 No Content: câu chỉ có emoji / dấu câu, bỏ qua êm
            if (response.status === 204) {
                return null;
            }

            if (!response.ok) {
                const errorText = await response.text();
                throw new Error(`TTS lỗi ${response.status}: ${errorText}`);
            }

            const blob = await response.blob();
            if (!blob || blob.size === 0) {
                return null;
            }
            return blob;
        }

        async _drain(sessionId) {
            if (this.isPlaying || sessionId !== this.sessionId) return;
            this.isPlaying = true;

            try {
                while (this.queue.length > 0 && sessionId === this.sessionId) {
                    if (this.useWebSpeech && window.InterviewVoiceEngine) {
                        const item = this.queue.shift();
                        this._setButtonState(this.activeButton, "playing");
                        await window.InterviewVoiceEngine.speak({
                            text: item.text,
                            lang: item.languageCode,
                            rate: 1.0
                        });
                        continue;
                    }

                    this._prefetchAhead(sessionId);
                    const item = this.queue[0];

                    let blob = null;
                    try {
                        blob = await item.fetchPromise;
                    } catch (err) {
                        if (err.name === "AbortError" || sessionId !== this.sessionId) {
                            return;
                        }
                        console.error("Lỗi gọi TTS cho câu:", item.text, err);
                        if (!this.isAutoSpeak) {
                            alert("Không thể phát giọng nói. Hãy kiểm tra AI Gateway FastAPI!");
                            this.stop();
                            return;
                        }
                        this.queue.shift();
                        continue;
                    }

                    // Xóa khỏi queue và kích hoạt prefetch câu tiếp theo trước khi phát
                    this.queue.shift();
                    this._prefetchAhead(sessionId);

                    if (!blob || sessionId !== this.sessionId) {
                        continue;
                    }

                    this._setButtonState(this.activeButton, "playing");
                    await this._playBlob(blob, sessionId);
                }
            } finally {
                if (sessionId === this.sessionId) {
                    this.isPlaying = false;
                    if (this.queue.length === 0 && this.activeButton) {
                        this._setButtonState(this.activeButton, "idle");
                        this.activeButton = null;
                    }
                }
            }
        }

        _playBlob(blob, sessionId) {
            return new Promise((resolve) => {
                if (sessionId !== this.sessionId) {
                    resolve();
                    return;
                }

                const url = URL.createObjectURL(blob);
                const audio = new Audio(url);
                this.currentAudioUrl = url;
                this.currentAudio = audio;

                const cleanup = () => {
                    if (this.currentAudio === audio) {
                        this.currentAudio = null;
                    }
                    if (this.currentAudioUrl === url) {
                        URL.revokeObjectURL(url);
                        this.currentAudioUrl = null;
                    } else {
                        URL.revokeObjectURL(url);
                    }
                    resolve();
                };

                audio.onended = cleanup;
                audio.onerror = () => {
                    console.error("Lỗi phát audio WAV");
                    cleanup();
                };

                audio.play().catch((err) => {
                    console.warn("Trình duyệt chặn autoplay hoặc lỗi phát audio:", err);
                    cleanup();
                });
            });
        }

        _setButtonState(button, state) {
            if (!button) return;
            if (state === "loading") {
                button.innerHTML = `<i class="bi bi-hourglass-split"></i>`;
                button.title = "Đang tổng hợp giọng nói... (bấm để dừng)";
            } else if (state === "playing") {
                button.innerHTML = `<i class="bi bi-stop-circle"></i>`;
                button.title = "Đang phát — bấm để dừng";
            } else {
                button.innerHTML = `<i class="bi bi-volume-up"></i>`;
                button.title = "Nghe lại từng câu";
            }
        }
    }

    const audioQueue = new SentenceAudioQueue();
    window.stopRoboMateAudio = () => audioQueue.stop();

    // Nghe lại toàn bộ tin nhắn theo từng câu khi người dùng bấm nút loa
    function speakMessageBySentences(text, responseLanguage, button) {
        if (audioQueue.isActiveForButton(button)) {
            audioQueue.stop();
            return;
        }

        const sentences = splitIntoSentences(text);
        if (sentences.length === 0) return;

        const langCode = getTtsLanguageCode(responseLanguage);
        const sessionId = audioQueue.startSession(button, { autoSpeak: false });

        for (const sentence of sentences) {
            audioQueue.enqueue(sentence, langCode, sessionId);
        }
        audioQueue.finishEnqueue(sessionId);
    }

    // =========================================================
    // CONVERSATION & HISTORY
    // =========================================================
    function parseValidConversationId(raw) {
        if (raw === null || raw === undefined) return null;
        const trimmed = String(raw).trim();
        if (!trimmed) return null;
        const num = Number(trimmed);
        return Number.isInteger(num) && num > 0 ? num : null;
    }

    let conversationId = parseValidConversationId(pageConversationId)
        ?? parseValidConversationId(localStorage.getItem("conversationId"));

    function hideWelcomeBanner() {
        const welcome = document.getElementById("chatWelcome");
        if (welcome) {
            welcome.style.display = "none";
        }
    }

    async function loadChatHistory() {
        if (conversationId === null) return;

        try {
            const response = await fetch(
                `/api/robot/chat/history?conversationId=${conversationId}`
            );

            if (response.status === 404 || response.status === 400) {
                // Phiên lưu trong localStorage không hợp lệ hoặc đã bị xóa khỏi DB -> tự tạo phiên mới
                localStorage.removeItem("conversationId");
                conversationId = null;
                await createConversation();
                return;
            }

            if (!response.ok) {
                throw new Error("HTTP " + response.status);
            }

            const data = await response.json();

            data.forEach(item => {
                addMessage(item.question, "user");
                addMessage(item.answer, "robot", selectedResponseLanguage);
            });

            scrollToBottom();
        } catch (error) {
            console.error("Lỗi tải lịch sử:", error);
        }
    }

    async function createConversation() {
        if (conversationId !== null) {
            conversationId = Number(conversationId);
            localStorage.setItem("conversationId", conversationId);
            return;
        }

        try {
            const response = await fetch("/robot/chat/createConver", {
                method: "POST"
            });

            if (!response.ok) {
                throw new Error("HTTP " + response.status);
            }

            const data = await response.json();
            conversationId = data.conversationId;
            localStorage.setItem("conversationId", conversationId);
        } catch (error) {
            console.error("Lỗi tạo Conversation:", error);
            addMessage("Không thể tạo phiên trò chuyện!", "robot");
        }
    }

    async function startNewConversation() {
        audioQueue.stop();
        if (typeof window.stopVoiceRecording === "function") {
            window.stopVoiceRecording();
        }
        localStorage.removeItem("conversationId");
        conversationId = null;
        sendButton.disabled = true;

        try {
            await createConversation();

            chatDisplay.innerHTML = `
    <div class="chat-welcome" id="chatWelcome">
        <div class="welcome-avatar">
            <i class="bi bi-soundwave"></i>
        </div>
        <h3>Bắt đầu trò chuyện cùng LingoPrep</h3>
        <p>
            Chọn ngôn ngữ ở cột trái, đặt bất kỳ câu hỏi nào hoặc bấm micro để trò chuyện trực tiếp
            bằng Tiếng Việt, English, 日本語 hoặc 한국어.
        </p>
        <span class="welcome-hint">
            Nhập câu hỏi hoặc bấm micro bên dưới để bắt đầu ngay.
        </span>
    </div>
`;
        } catch (error) {
            console.error("Lỗi tạo phiên mới:", error);
        } finally {
            sendButton.disabled = conversationId === null;
        }
    }

    // INITIALIZATION
    sendButton.disabled = true;
    await createConversation();
    await loadChatHistory();
    sendButton.disabled = conversationId === null;

    if (btnNewConser) {
        btnNewConser.addEventListener("click", function (event) {
            event.preventDefault();
            startNewConversation();
        });
    }

    // =========================================================
    // PARSE SSE STREAM (fetch + ReadableStream)
    // =========================================================
    async function consumeSseStream(response, handlers) {
        const reader = response.body.getReader();
        const decoder = new TextDecoder("utf-8");
        let buffer = "";

        const dispatchRawEvent = (rawBlock) => {
            const lines = rawBlock.split(/\r?\n/);
            let eventName = "message";
            const dataLines = [];

            for (const line of lines) {
                if (!line || line.startsWith(":")) continue;
                if (line.startsWith("event:")) {
                    eventName = line.slice(6).trim();
                } else if (line.startsWith("data:")) {
                    dataLines.push(line.slice(5).trimStart());
                }
            }

            if (dataLines.length === 0) return;

            const rawData = dataLines.join("\n");
            let parsed = rawData;
            try {
                parsed = JSON.parse(rawData);
            } catch (_) {
                // Giữ nguyên chuỗi nếu không phải JSON
            }

            if (handlers[eventName]) {
                handlers[eventName](parsed);
            }
        };

        while (true) {
            const { value, done } = await reader.read();
            if (done) break;

            buffer += decoder.decode(value, { stream: true });
            const blocks = buffer.split(/\r?\n\r?\n/);
            buffer = blocks.pop() || "";

            for (const block of blocks) {
                if (block.trim()) {
                    dispatchRawEvent(block);
                }
            }
        }

        buffer += decoder.decode();
        if (buffer.trim()) {
            dispatchRawEvent(buffer);
        }
    }

    // =========================================================
    // SEND MESSAGE (Trò chuyện tự do qwen3:1.7b + RAG + TTS)
    // =========================================================
    let isRequestInFlight = false;

    chatForm.addEventListener("submit", async function (event) {
        event.preventDefault();

        const message = chatInput.value.trim();
        if (!message || conversationId === null || sendButton.disabled || isRequestInFlight) {
            return;
        }
        isRequestInFlight = true;

        // Ngắt âm thanh đang phát và dừng ghi âm (nếu có)
        audioQueue.stop();
        if (typeof window.stopVoiceRecording === "function") {
            window.stopVoiceRecording();
        }

        // Đọc lại ngôn ngữ trả lời mới nhất từ lựa chọn đang active / localStorage
        const activeOption = document.querySelector(".language-option.active");
        if (activeOption && activeOption.dataset.language) {
            selectedResponseLanguage = activeOption.dataset.language;
        } else {
            selectedResponseLanguage = localStorage.getItem("responseLanguage") || selectedResponseLanguage || "English";
        }

        const currentResponseLang = selectedResponseLanguage;
        const ttsLangCode = getTtsLanguageCode(currentResponseLang);

        const formData = new FormData(chatForm);
        formData.append("conversationId", conversationId);
        formData.append("responseLanguage", currentResponseLang);
        const searchEnabledForTurn = Boolean(useWebSearch);
        formData.append("useWebSearch", String(searchEnabledForTurn));

        const storedCvSessionId =
            sessionStorage.getItem("cvSessionId") || localStorage.getItem("cvSessionId");
        if (storedCvSessionId) {
            formData.append("cvSessionId", storedCvSessionId);
        }

        addMessage(message, "user");
        chatInput.value = "";

        setSendingState(true, searchEnabledForTurn);
        showTypingIndicator(searchEnabledForTurn);

        let streamBubble = null;
        let streamAudioSession = null;
        let receivedAnyToken = false;
        let handledSoftError = false;

        const ensureStreamBubble = () => {
            if (!streamBubble) {
                removeTypingIndicator();
                streamBubble = createRobotMessageBubble("", currentResponseLang);
                streamAudioSession = audioQueue.startSession(
                    streamBubble.speakButton,
                    { autoSpeak: true }
                );
            }
            return streamBubble;
        };

        try {
            const response = await fetch("/api/robot/chat/stream", {
                method: "POST",
                headers: {
                    "Accept": "text/event-stream"
                },
                body: formData
            });

            if (!response.ok || !response.body) {
                throw new Error("HTTP " + response.status);
            }

            await consumeSseStream(response, {
                token: (payload) => {
                    const tokenText = typeof payload === "string" ? payload : (payload?.token || "");
                    if (!tokenText) return;

                    receivedAnyToken = true;
                    const bubble = ensureStreamBubble();
                    bubble.appendText(tokenText);
                    scrollToBottom({ force: false, smooth: false });
                },
                sentence: (payload) => {
                    const sentenceText = typeof payload === "string" ? payload : (payload?.text || "");
                    if (!sentenceText) return;

                    ensureStreamBubble();
                    audioQueue.enqueue(sentenceText, ttsLangCode, streamAudioSession);
                },
                done: (payload) => {
                    const isSoftError = Boolean(payload?.error || payload?.status === "error");
                    const fullAnswer = payload?.answer;

                    if (isSoftError) {
                        handledSoftError = true;
                        removeTypingIndicator();
                        audioQueue.stop();
                        createRobotMessageBubble(
                            fullAnswer || "Hiện chưa kết nối được với mô hình qwen3:1.7b trên Ollama.",
                            currentResponseLang,
                            { isError: true }
                        );
                        scrollToBottom();
                        return;
                    }

                    if (fullAnswer) {
                        const bubble = ensureStreamBubble();
                        bubble.setText(fullAnswer);
                        if (payload?.ragUsed) {
                            bubble.showRagBadge(payload?.ragBadge, payload?.ragSources);
                        }
                        if (payload?.webSearchUsed && Array.isArray(payload?.webSources) && payload.webSources.length > 0) {
                            bubble.showWebSources(payload.webSources);
                        } else if (payload?.webSearchNote) {
                            bubble.showWebNote(payload.webSearchNote);
                        }
                        if (payload?.timingMs && (payload?.webSearchUsed || payload?.webSearchNote)) {
                            bubble.showTimingBadge(payload.timingMs, Boolean(payload?.webSearchUsed));
                        }
                    }
                    if (streamAudioSession !== null) {
                        audioQueue.finishEnqueue(streamAudioSession);
                    }
                    scrollToBottom({ force: false, smooth: false });
                },
                error: (payload) => {
                    const msg = payload?.message || "Lỗi kết nối khi trò chuyện!";
                    throw new Error(msg);
                }
            });

            if (!receivedAnyToken && !handledSoftError) {
                removeTypingIndicator();
            }

        } catch (error) {
            removeTypingIndicator();
            audioQueue.stop();
            console.error("Lỗi gửi tin nhắn:", error);

            if (error && String(error.message || "").includes("Conversation not found")) {
                localStorage.removeItem("conversationId");
                conversationId = null;
                await createConversation();
            }

            if (!receivedAnyToken && !handledSoftError) {
                createRobotMessageBubble(
                    "Hiện chưa kết nối được với máy chủ trò chuyện. Bạn hãy kiểm tra kết nối rồi thử gửi lại nhé.",
                    currentResponseLang,
                    { isError: true }
                );
                scrollToBottom();
            }
        } finally {
            isRequestInFlight = false;
            setSendingState(false);
            chatInput.focus();
        }
    });

    // =========================================================
    // DISPLAY MESSAGE
    // =========================================================
    function createRobotMessageBubble(initialText, responseLanguage, options = {}) {
        hideWelcomeBanner();
        const wrapper = document.createElement("div");
        const label = document.createElement("span");
        const bubble = document.createElement("div");
        const paragraph = document.createElement("p");

        wrapper.className = "chat-message robot-message";
        label.className = "message-sender";
        label.textContent = "LingoPrep";
        bubble.className = options.isError
            ? "chat-bubble chat-bubble-robot chat-bubble-error"
            : "chat-bubble chat-bubble-robot";

        const msgLang = responseLanguage || selectedResponseLanguage || "English";
        bubble.dataset.language = msgLang;
        bubble.dataset.messageText = initialText || "";

        paragraph.textContent = initialText || "";
        bubble.appendChild(paragraph);

        let speakButton = null;
        if (!options.isError) {
            speakButton = document.createElement("button");
            speakButton.type = "button";
            speakButton.className = "btn-speak";
            speakButton.title = "Nghe lại từng câu";
            speakButton.innerHTML = `<i class="bi bi-volume-up"></i>`;

            speakButton.addEventListener("click", () => {
                const textToSpeak = bubble.dataset.messageText || paragraph.textContent || "";
                const langToSpeak = bubble.dataset.language || localStorage.getItem("responseLanguage") || "English";
                speakMessageBySentences(textToSpeak, langToSpeak, speakButton);
            });

            bubble.appendChild(speakButton);
        }

        wrapper.appendChild(label);
        wrapper.appendChild(bubble);
        chatDisplay.appendChild(wrapper);

        let metaRowEl = null;
        let ragBadgeEl = null;
        let webSourcesRendered = false;
        let webNoteEl = null;
        let timingBadgeEl = null;

        function ensureMetaRow() {
            if (!metaRowEl) {
                metaRowEl = document.createElement("div");
                metaRowEl.className = "chat-meta-row";
                wrapper.appendChild(metaRowEl);
            }
            return metaRowEl;
        }

        function formatWebSourceLabel(source) {
            const rawUrl = (source?.url || "").trim();
            const rawTitle = (source?.title || "").trim();
            let hostname = "";
            try {
                hostname = new URL(rawUrl).hostname.replace(/^www\./i, "");
            } catch (_) {
                hostname = "";
            }
            if (rawTitle) {
                const shortTitle = rawTitle.length > 34 ? rawTitle.slice(0, 33).trimEnd() + "…" : rawTitle;
                return hostname ? `${hostname} · ${shortTitle}` : shortTitle;
            }
            return hostname || "Nguồn web";
        }

        return {
            wrapper,
            bubble,
            paragraph,
            speakButton,
            appendText(chunk) {
                bubble.dataset.messageText += chunk;
                paragraph.textContent = bubble.dataset.messageText;
            },
            setText(fullText) {
                bubble.dataset.messageText = fullText;
                paragraph.textContent = fullText;
            },
            showRagBadge(badgeLabel, sources) {
                if (ragBadgeEl) return;
                const row = ensureMetaRow();
                ragBadgeEl = document.createElement("div");
                ragBadgeEl.className = "chat-rag-badge";

                const icon = document.createElement("i");
                icon.className = "bi bi-journal-bookmark";
                const text = document.createElement("span");
                text.textContent = (badgeLabel && badgeLabel.trim()) || "Có tham khảo tri thức RAG";

                if (Array.isArray(sources) && sources.length > 0) {
                    ragBadgeEl.title = "Nguồn tham khảo: " + sources.join(" · ");
                }

                ragBadgeEl.appendChild(icon);
                ragBadgeEl.appendChild(text);
                row.appendChild(ragBadgeEl);
            },
            showWebSources(sources) {
                if (webSourcesRendered || !Array.isArray(sources) || sources.length === 0) return;
                const validSources = sources
                    .filter(s => s && typeof s.url === "string" && /^https?:\/\//i.test(s.url.trim()))
                    .slice(0, 3);
                if (validSources.length === 0) return;

                webSourcesRendered = true;
                const row = ensureMetaRow();

                for (const src of validSources) {
                    const chip = document.createElement("a");
                    chip.className = "chat-web-source-chip";
                    chip.href = src.url.trim();
                    chip.target = "_blank";
                    chip.rel = "noopener noreferrer";
                    chip.title = src.title ? `${src.title}\n${src.url}` : src.url;

                    const icon = document.createElement("i");
                    icon.className = "bi bi-globe2";
                    icon.setAttribute("aria-hidden", "true");

                    const labelSpan = document.createElement("span");
                    labelSpan.textContent = formatWebSourceLabel(src);

                    chip.appendChild(icon);
                    chip.appendChild(labelSpan);
                    row.appendChild(chip);
                }
            },
            showWebNote(noteText) {
                if (webNoteEl || !noteText || !String(noteText).trim()) return;
                const row = ensureMetaRow();
                webNoteEl = document.createElement("div");
                webNoteEl.className = "chat-web-note";

                const icon = document.createElement("i");
                icon.className = "bi bi-wifi-off";
                icon.setAttribute("aria-hidden", "true");

                const text = document.createElement("span");
                text.textContent = String(noteText).trim();

                webNoteEl.appendChild(icon);
                webNoteEl.appendChild(text);
                row.appendChild(webNoteEl);
            },
            showTimingBadge(timingMs, webUsed) {
                if (timingBadgeEl || !timingMs || typeof timingMs !== "object") return;
                const webMs = Number(timingMs.webSearchMs || 0);
                const ragMs = Number(timingMs.ragMs || 0);
                const ollamaMs = Number(timingMs.ollamaMs || 0);
                const totalMs = Number(timingMs.totalMs || 0);
                if (totalMs <= 0 && webMs <= 0) return;

                const row = ensureMetaRow();
                timingBadgeEl = document.createElement("span");
                timingBadgeEl.className = "chat-timing-pill font-mono-tabular";

                const formatSec = (ms) => {
                    if (ms < 100) return `${Math.max(1, Math.round(ms))}ms`;
                    return `${(ms / 1000).toFixed(1)}s`;
                };

                timingBadgeEl.textContent = webUsed
                    ? `Web · ${formatSec(webMs)}`
                    : `Tổng · ${formatSec(totalMs)}`;
                timingBadgeEl.title = `Web: ${webMs}ms · RAG: ${ragMs}ms · AI: ${ollamaMs}ms · Tổng: ${(totalMs / 1000).toFixed(2)}s`;
                row.appendChild(timingBadgeEl);
            }
        };
    }

    function addMessage(message, sender, responseLanguage) {
        if (message === null || message === undefined || message === "") {
            return;
        }

        if (sender === "robot") {
            createRobotMessageBubble(message, responseLanguage);
            scrollToBottom();
            return;
        }

        hideWelcomeBanner();
        const wrapper = document.createElement("div");
        const label = document.createElement("span");
        const bubble = document.createElement("div");
        const paragraph = document.createElement("p");

        wrapper.className = "chat-message user-message";
        label.className = "message-sender";
        label.textContent = "Bạn";
        bubble.className = "chat-bubble chat-bubble-user";
        paragraph.textContent = message;

        bubble.appendChild(paragraph);
        wrapper.appendChild(label);
        wrapper.appendChild(bubble);
        chatDisplay.appendChild(wrapper);

        scrollToBottom();
    }

    // =========================================================
    // HIỆU ỨNG GIAO DIỆN & CUỘN CUỘC TRÒ CHUYỆN
    // =========================================================
    const originalSendButton = sendButton.innerHTML;
    const SCROLL_BOTTOM_THRESHOLD = 96;

    function isNearBottom() {
        const distanceFromBottom =
            chatDisplay.scrollHeight - chatDisplay.scrollTop - chatDisplay.clientHeight;
        return distanceFromBottom <= SCROLL_BOTTOM_THRESHOLD;
    }

    function updateScrollBottomButton() {
        if (!btnScrollBottom) return;
        const canScroll = chatDisplay.scrollHeight - chatDisplay.clientHeight > 40;
        const shouldShow = canScroll && !isNearBottom();
        btnScrollBottom.classList.toggle("is-visible", shouldShow);
    }

    function scrollToBottom({ force = true, smooth = true } = {}) {
        if (!force && !isNearBottom()) {
            updateScrollBottomButton();
            return;
        }
        requestAnimationFrame(() => {
            if (smooth) {
                chatDisplay.scrollTo({
                    top: chatDisplay.scrollHeight,
                    behavior: "smooth"
                });
            } else {
                chatDisplay.scrollTop = chatDisplay.scrollHeight;
            }
            updateScrollBottomButton();
        });
    }

    chatDisplay.addEventListener("scroll", updateScrollBottomButton, { passive: true });
    window.addEventListener("resize", updateScrollBottomButton, { passive: true });

    if (btnScrollBottom) {
        btnScrollBottom.addEventListener("click", () => {
            scrollToBottom({ force: true, smooth: true });
        });
    }

    updateScrollBottomButton();

    function setSendingState(isSending, isWebSearch = false) {
        sendButton.disabled = isSending;

        if (isSending) {
            const statusText = isWebSearch ? "Đang tìm kiếm web và trả lời..." : "Đang trả lời...";
            sendButton.innerHTML = `
                <span class="spinner-border spinner-border-sm"
                      role="status"
                      aria-hidden="true"></span>
                <span class="btn-send-label">${statusText}</span>
            `;
            sendButton.classList.add("sending");
        } else {
            sendButton.innerHTML = originalSendButton;
            sendButton.classList.remove("sending");
        }
    }

    function showTypingIndicator(isWebSearch = false) {
        removeTypingIndicator();

        const thinkingLabel = isWebSearch ? "đang tìm kiếm web và trả lời" : "đang trả lời";
        const captionLabel = isWebSearch ? "Đang tìm kiếm web và trả lời..." : "Đang trả lời...";

        const wrapper = document.createElement("div");
        wrapper.className = "chat-message robot-message typing-message";
        wrapper.id = "robotTypingIndicator";

        wrapper.innerHTML = `
            <div class="robot-avatar">
                <i class="bi bi-soundwave"></i>
            </div>

            <div class="robot-message-content">
                <span class="message-sender">
                    LingoPrep
                    <span class="thinking-text">${thinkingLabel}</span>
                </span>

                <div class="typing-bubble">
                    <div class="typing-dots">
                        <span></span>
                        <span></span>
                        <span></span>
                    </div>

                    <span class="typing-caption">
                        ${captionLabel}
                    </span>
                </div>
            </div>
        `;

        chatDisplay.appendChild(wrapper);
        scrollToBottom();
    }

    function removeTypingIndicator() {
        const indicator = document.getElementById("robotTypingIndicator");
        if (indicator) {
            indicator.classList.add("typing-exit");
            setTimeout(() => {
                indicator.remove();
            }, 150);
        }
    }
});
