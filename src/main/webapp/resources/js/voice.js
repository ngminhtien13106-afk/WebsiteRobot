
// Kiểm tra trình duyệt có hỗ trợ nhận diện giọng nói không
const SpeechRecognition =
    window.SpeechRecognition ||
    window.webkitSpeechRecognition;
if (!SpeechRecognition) {
    alert("Trình duyệt không hỗ trợ nhận diện giọng nói!");
}

const recognition = new SpeechRecognition();
// Ngôn ngữ nhận diệ
recognition.lang = "vi-VN";
// Không hiển thị kết quả tạm thời
recognition.interimResults = false;
// Không nhận diện liên tục qua nhiều phiên
recognition.continuous = false;



const micButton = document.getElementById("mic-button");
const messageInput = document.getElementById("chat-message-input");
const micStatus = document.getElementById("mic-status");


let isRecording = false;

// Nhấn Micro
micButton.addEventListener("click", () => {

    if (!isRecording) {
        // Bắt đầu ghi âm
        recognition.start();

        isRecording = true;

        micButton.classList.add("recording");

        micStatus.textContent = "Đang nghe...";
    } else {
        // Kết thúc ghi âm
        recognition.stop();

        isRecording = false;

        micButton.classList.remove("recording");

        micStatus.textContent = "Đã dừng ghi âm";
    }

});



recognition.onresult = (event) => {

    // Lấy nội dung giọng nói đã nhận diện
    const transcript =
        event.results[0][0].transcript;

    // Đưa nội dung vào ô nhập
    messageInput.value = transcript;

    // Cập nhật trạng thái
    micStatus.textContent = "Đã nhận diện giọng nói";

    // Gửi tin nhắn bằng form hiện tại
   
         

  
};

recognition.onerror = (event) => {
    console.error("Lỗi nhận diện:", event.error);

    micStatus.textContent =
        "Không thể nhận diện giọng nói: " + event.error;

    isRecording = false;
    micButton.classList.remove("recording");
};

recognition.onend = () => {
    isRecording = false;

    micButton.classList.remove("recording");
};

// const answers = document.querySelectorAll(".answerChat");

// const answerChat = answers[answers.length - 1]?.textContent.trim();
// speakText(answerChat )
// // answers.forEach(element => {
// //   speakText( element.textContent.trim(),"vi-VN");
// // });

// function speakText(text) {
//  if (!text || !window.speechSynthesis) {
//         return;
//     }
//     // Dừng nội dung đang đọc trước đó
//     window.speechSynthesis.cancel();

//     // Tạo đối tượng đọc văn bản
//     const utterance =
//         new SpeechSynthesisUtterance(text);

//     // Thiết lập ngôn ngữ
//     utterance.lang = "vi-VN";

//     // Tốc độ đọc
//     utterance.rate = 1;

//     // Âm lượng
//     utterance.volume = 1;

//     // Bắt đầu đọc
//     window.speechSynthesis.speak(utterance);
// }
