
document.addEventListener("DOMContentLoaded", async function () {

    const chatForm = document.getElementById("chatInputForm");
    const chatInput = document.getElementById("chat-message-input");
    const chatDisplay = document.getElementById("chatDisplayBox");
    const sendButton = document.getElementById("btnSendChat");
    const btnNewConser = document.getElementById("btnNewConver");
    const currentConversationElement = document.getElementById("currentConversationId");
    const pageConversationId = currentConversationElement?.value;

    if (!chatForm || !chatInput || !chatDisplay || !sendButton) {
        console.error("Không tìm thấy thành phần chat!");
        return;
    }

   
// Ngôn ngữ RoboMate sẽ sử dụng để trả lời
let selectedResponseLanguage =
    localStorage.getItem("responseLanguage") || "English";
// LANGUAGE SELECTION

document.querySelectorAll(".language-option").forEach(option => {

    option.addEventListener("click", function (event) {

        event.preventDefault();

        selectedResponseLanguage = this.dataset.language;

        // Lưu lựa chọn để không mất khi tải lại trang
        localStorage.setItem(
            "responseLanguage",
            selectedResponseLanguage
        );

        console.log(
            "Ngôn ngữ trả lời:",
            selectedResponseLanguage
        );

        // Cập nhật trạng thái giao diện
        document.querySelectorAll(".language-option")
            .forEach(item => item.classList.remove("active"));

        this.classList.add("active");

    });

});

    // LOAD CHAT HISTORY

    async function loadChatHistory() {

        if (conversationId === null) return;

        try {

            const response = await fetch(
                `/api/robot/chat/history?conversationId=${conversationId}`
            );

            if (!response.ok) {
                throw new Error("HTTP " + response.status);
            }

            const data = await response.json();

            // chatDisplay.innerHTML = "";

            data.forEach(item => {

                addMessage(item.question, "user");

                addMessage(item.answer, "robot");

            });

            scrollToBottom();

        } catch (error) {

            console.error("Lỗi tải lịch sử:", error);

        }
    }

   let conversationId = pageConversationId
    ? Number(pageConversationId)
    : localStorage.getItem("conversationId");

    // CREATE CONVERSATION
async function createConversation() {

    // Nếu đã có Conversation ID
    if (conversationId !== null) {

        conversationId = Number(conversationId);

        // Đồng bộ ID vào LocalStorage
        localStorage.setItem(
            "conversationId",
            conversationId
        );

        console.log("Sử dụng phiên:", conversationId);

        return;
    }

    // Nếu chưa có ID thì tạo Conversation mới
    try {

        const response = await fetch(
            "/robot/chat/createConver",
            {
                method: "POST"
            }
        );

        if (!response.ok) {
            throw new Error("HTTP " + response.status);
        }

        const data = await response.json();

        conversationId = data.conversationId;

        localStorage.setItem(
            "conversationId",
            conversationId
        );

        console.log("Tạo phiên mới:", conversationId);

    } catch (error) {

        console.error("Lỗi tạo Conversation:", error);

        addMessage(
            "Không thể tạo phiên trò chuyện!",
            "robot"
        );
    }
}

    // NEW CONVERSATION

    async function startNewConversation() {

        localStorage.removeItem("conversationId");

        conversationId = null;

        sendButton.disabled = true;

        try {

            await createConversation();

          chatDisplay.innerHTML = `
    <div class="chat-welcome" id="chatWelcome">

        <div class="welcome-avatar">
            <i class="bi bi-robot"></i>
        </div>

        <h3>Xin chào! Tôi là RoboMate 👋</h3>

        <p>
            Tôi có thể giúp bạn luyện tập tiếng Việt,
            English, 日本語 và 한국어...
        </p>

        <span class="welcome-hint">
            Hãy bắt đầu bằng một câu hỏi bất kỳ nhé!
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

    // Sự kiện New Conversation
    if (btnNewConser) {

        btnNewConser.addEventListener("click", function (event) {

            event.preventDefault();

            startNewConversation();

        });
    }

    // SEND MESSAGE

    chatForm.addEventListener("submit", async function (event) {

        event.preventDefault();

        const message = chatInput.value.trim();

        if (!message || conversationId === null || sendButton.disabled) {
            return;
        }

        const formData = new FormData(chatForm);

        // Thêm Conversation ID vào dữ liệu gửi đi
        formData.append("conversationId", conversationId);
        // Ngôn ngữ RoboMate phải trả lời
        formData.append("responseLanguage", selectedResponseLanguage);

        // Hiển thị tin nhắn người dùng
        addMessage(message, "user");

        chatInput.value = "";

        // Hiệu ứng đang gửi
        setSendingState(true);

        // Robot bắt đầu suy nghĩ
        showTypingIndicator();

        try {

            const response = await fetch("/api/robot/chat", {

                method: "POST",

                body: formData

            });

            if (!response.ok) {
                throw new Error("HTTP " + response.status);
            }

            const data = await response.json();

            removeTypingIndicator();

            if (data.status === "success") {

                // Hiển thị câu trả lời của Qwen3
                addMessage(data.answer, "robot");

            } else {

                throw new Error("API trả về lỗi");

            }

        } catch (error) {

            removeTypingIndicator();

            console.error("Lỗi gửi tin nhắn:", error);

            addMessage(
                "Không thể kết nối đến Robot!",
                "robot"
            );

        } finally {

            setSendingState(false);

            chatInput.focus();

        }

    });
let currentAudio = null;
let currentAudioUrl = null;


async function speakText(text, button) {

    try {

        // Dừng âm thanh cũ
        if (currentAudio) {
            currentAudio.pause();
            currentAudio.currentTime = 0;
        }

        if (currentAudioUrl) {
            URL.revokeObjectURL(currentAudioUrl);
            currentAudioUrl = null;
        }

        button.disabled = true;
        button.innerHTML = `
            <i class="bi bi-hourglass-split"></i>
        `;

        // Lấy ngôn ngữ trả lời từ localStorage
        const responseLanguage =
            localStorage.getItem("responseLanguage") || "English";

        // Chuyển tên ngôn ngữ thành mã Supertonic
        const languageMap = {
            Vietnamese: "vi",
            Korean: "ko",
            English: "en",
            Japanese: "ja"
        };

        const languageCode =
            languageMap[responseLanguage] || "en";

        console.log("========== TTS REQUEST ==========");
        console.log("Text:", text);
        console.log("Language:", responseLanguage);
        console.log("Language code:", languageCode);

        // Gửi JSON đến Spring Boot
        const response = await fetch("/api/robot/tts", {
            method: "POST",

            headers: {
                "Content-Type": "application/json"
            },

            body: JSON.stringify({
                text: text,
                language: languageCode
            })
        });

        // Kiểm tra phản hồi
        if (!response.ok) {

            const errorText = await response.text();

            console.error("TTS Server Error:", {
                status: response.status,
                message: errorText
            });

            throw new Error(
                `TTS lỗi ${response.status}: ${errorText}`
            );
        }

        // Nhận dữ liệu WAV
        const audioBlob = await response.blob();

        console.log("Audio type:", audioBlob.type);
        console.log("Audio size:", audioBlob.size);

        if (audioBlob.size === 0) {
            throw new Error("File âm thanh rỗng!");
        }

        // Tạo URL âm thanh
        currentAudioUrl = URL.createObjectURL(audioBlob);

        currentAudio = new Audio(currentAudioUrl);

        // Khi phát xong
        currentAudio.onended = () => {

            URL.revokeObjectURL(currentAudioUrl);

            currentAudioUrl = null;
            currentAudio = null;
        };

        await currentAudio.play();

    } catch (error) {

        console.error("Lỗi TTS:", error);

        alert(
            "Không thể phát giọng nói. Hãy kiểm tra TTS Server!"
        );

    } finally {

        button.disabled = false;

        button.innerHTML = `
            <i class="bi bi-volume-up"></i>
        `;
    }
}

    // DISPLAY MESSAGE
 

    
function addMessage(message, sender) {

    if (message === null || message === undefined || message === "") {
        return;
    }

    const wrapper = document.createElement("div");
    const label = document.createElement("span");
    const bubble = document.createElement("div");
    const paragraph = document.createElement("p");

    if (sender === "user") {

        wrapper.className = "chat-message user-message";

        label.textContent = "Bạn";

        bubble.className = "chat-bubble chat-bubble-user";

    } else {

        wrapper.className = "chat-message robot-message";

        label.textContent = "RoboMate";

        bubble.className = "chat-bubble chat-bubble-robot";

    }

    label.className = "message-sender";

    // Hiển thị nội dung tin nhắn
    paragraph.textContent = message;

    bubble.appendChild(paragraph);

    // Chỉ tạo nút loa cho tin nhắn của RoboMate
    if (sender === "robot") {

        const speakButton = document.createElement("button");

        speakButton.type = "button";
        speakButton.className = "btn-speak";
        speakButton.title = "Nghe câu trả lời";

        speakButton.innerHTML = `
            <i class="bi bi-volume-up"></i>
        `;

        // Khi nhấn nút loa, gọi hàm TTS
        speakButton.addEventListener("click", () => {
            speakText(message, speakButton);
        });

        // Thêm nút loa vào khung tin nhắn robot
        bubble.appendChild(speakButton);
    }

    wrapper.appendChild(label);
    wrapper.appendChild(bubble);

    chatDisplay.appendChild(wrapper);

    scrollToBottom();
}

 // HIỆU ỨNG GIAO DIỆN

    // Lưu HTML ban đầu của nút gửi
    const originalSendButton = sendButton.innerHTML;

    // Tự động cuộn xuống cuối
    function scrollToBottom() {
        requestAnimationFrame(() => {
            chatDisplay.scrollTo({
                top: chatDisplay.scrollHeight,
                behavior: "smooth"
            });
        });
    }

    // Hiệu ứng nút gửi
    function setSendingState(isSending) {

        sendButton.disabled = isSending;

        if (isSending) {

            sendButton.innerHTML = `
                <span class="spinner-border spinner-border-sm"
                      role="status"
                      aria-hidden="true"></span>
                <span>Đang gửi...</span>
            `;

            sendButton.classList.add("sending");

        } else {

            sendButton.innerHTML = originalSendButton;
            sendButton.classList.remove("sending");

        }
    }

    // Robot đang suy nghĩ
    function showTypingIndicator() {

        removeTypingIndicator();

        const wrapper = document.createElement("div");

        wrapper.className = "chat-message robot-message typing-message";
        wrapper.id = "robotTypingIndicator";

        wrapper.innerHTML = `
            <div class="robot-avatar">
                <i class="bi bi-robot"></i>
            </div>

            <div class="robot-message-content">

                <span class="message-sender">
                    RoboMate
                    <span class="thinking-text">
                        đang suy nghĩ
                    </span>
                </span>

                <div class="typing-bubble">

                    <div class="typing-dots">
                        <span></span>
                        <span></span>
                        <span></span>
                    </div>

                    <span class="typing-caption">
                        Đang xử lý câu hỏi của bạn...
                    </span>

                </div>

            </div>
        `;

        chatDisplay.appendChild(wrapper);

        scrollToBottom();
    }

    // Xóa hiệu ứng suy nghĩ
    function removeTypingIndicator() {

        const indicator = document.getElementById(
            "robotTypingIndicator"
        );

        if (indicator) {

            indicator.classList.add("typing-exit");

            setTimeout(() => {
                indicator.remove();
            }, 150);

        }
    }
});
