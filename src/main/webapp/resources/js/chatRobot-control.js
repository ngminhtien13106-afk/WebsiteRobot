
document.addEventListener("DOMContentLoaded", function () {

    const chatForm = document.getElementById("chatInputForm");
    const chatInput = document.getElementById("chat-message-input");
    const chatDisplay = document.getElementById("chatDisplayBox");
    const sendButton = document.getElementById("btnSendChat");

    if (!chatForm || !chatInput || !chatDisplay || !sendButton) {
        console.error("Không tìm thấy thành phần chat!");
        return;
    }

    chatForm.addEventListener("submit", async function (event) {

        // BẮT BUỘC: Ngăn trình duyệt chuyển trang
        event.preventDefault();

        const message = chatInput.value.trim();

        if (!message) return;

        // Lấy dữ liệu trước khi xóa input
        const formData = new FormData(chatForm);

        // Hiển thị câu hỏi
        addMessage(message, "user");

        // làm mới câu hỏi
        chatInput.value = "";

        // ngăn submit lần nữa
        sendButton.disabled = true;

        try {

            const response = await fetch("/api/robot/chat", {
    method: "POST",
    body: formData
});

            if (!response.ok) {
                throw new Error("HTTP " + response.status);
            }

            const data = await response.json();

            if (data.status === "success") {

                // Hiển thị câu trả lời trong khung chat cũ
                addMessage(data.answer, "robot");

            }

        } catch (error) {

            console.error("Lỗi gửi tin nhắn:", error);

            addMessage("Không thể kết nối đến Robot!", "robot");

        } finally {

            sendButton.disabled = false;
            chatInput.focus();

        }

    });

    function addMessage(message, sender) {

        const wrapper = document.createElement("div");
        const label = document.createElement("span");
        const bubble = document.createElement("div");
        const paragraph = document.createElement("p");

        if (sender === "user") {

            wrapper.className = "d-flex flex-column align-items-end";
            label.textContent = "Người điều khiển";
            bubble.className = "chat-bubble chat-bubble-user";

        } else {

            wrapper.className = "d-flex flex-column align-items-start";
            label.textContent = "Robot-HT";
            bubble.className = "chat-bubble chat-bubble-robot";

        }

        label.className = "small text-secondary mb-1";

        paragraph.textContent = message;

        bubble.appendChild(paragraph);
        wrapper.appendChild(label);
        wrapper.appendChild(bubble);

        chatDisplay.appendChild(wrapper);

        chatDisplay.scrollTop = chatDisplay.scrollHeight;
    }

});
