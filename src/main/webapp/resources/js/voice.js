document.addEventListener("DOMContentLoaded", function () {

    const micButton = document.getElementById("mic-button");
    const messageInput = document.getElementById("chat-message-input");
    const micStatus = document.getElementById("mic-status");

    if (!micButton || !messageInput) return;

    let mediaRecorder;
    let audioChunks = [];
    let isRecording = false;

    micButton.addEventListener("click", async function () {

        if (isRecording) {
            mediaRecorder.stop();
            return;
        }

        // Dừng giọng đọc RoboMate nếu đang nói khi người dùng bấm mic
        if (typeof window.stopRoboMateAudio === "function") {
            window.stopRoboMateAudio();
        }

        try {
            const stream = await navigator.mediaDevices.getUserMedia({
                audio: true
            });

            audioChunks = [];

            mediaRecorder = new MediaRecorder(stream);

            mediaRecorder.ondataavailable = function (event) {
                if (event.data.size > 0) {
                    audioChunks.push(event.data);
                }
            };

            mediaRecorder.onstop = async function () {

                const audioBlob = new Blob(audioChunks, {
                    type: mediaRecorder.mimeType
                });
                

         const formData = new FormData();

formData.append("audio", audioBlob, "recording.webm");

const speakLanguage = window.selectedSpeakLanguage || "auto";
formData.append("language", speakLanguage);

console.log("Ngôn ngữ gửi Whisper:", speakLanguage);

                try {
                    micButton.disabled = true;
                    micStatus.textContent = "Đang nhận diện giọng nói...";

                  const response = await fetch("/api/robot/stt", {
    method: "POST",
    body: formData
});

console.log("HTTP Status:", response.status);
console.log("Content-Type:", response.headers.get("content-type"));

const responseText = await response.text();

console.log("Raw API Response:", responseText);

if (!response.ok) {
    throw new Error(responseText);
}

const data = JSON.parse(responseText);

console.log("Parsed API Data:", data);

if (data.status === "success") {
    messageInput.value = data.transcript.trim();
    messageInput.focus();
}

                } catch (error) {
                    console.error("Lỗi STT:", error);
                    micStatus.textContent = "Không thể nhận diện giọng nói";

                } finally {
                    stream.getTracks().forEach(track => track.stop());

                    micButton.disabled = false;
                    isRecording = false;
                    micButton.classList.remove("recording");
                }
            };

            mediaRecorder.start();

            isRecording = true;
            micButton.classList.add("recording");

            if (micStatus) {
                micStatus.textContent = "Đang nghe...";
            }

        } catch (error) {
            console.error("Lỗi microphone:", error);

            if (micStatus) {
                micStatus.textContent = "Không thể truy cập microphone";
            }
        }
    });
});