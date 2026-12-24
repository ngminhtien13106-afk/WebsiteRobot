
package vn.websiteRobot.Service;

import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

@Service
public class ModelQwenService {

  private final RestClient restClient;
  private final String model;

  public ModelQwenService(
      @Value("${ollama.api.url}") String apiUrl,
      @Value("${ollama.model}") String model) {

    this.restClient = RestClient.builder()
        .baseUrl(apiUrl)
        .build();

    this.model = model;
  }

  /**
   * Gửi tin nhắn đến Qwen3 thông qua Ollama API.
   */
  public String chat(String message, String responseLanguage) {

    if (message == null || message.isBlank()) {
      throw new IllegalArgumentException("Tin nhắn không được để trống");
    }
    if (responseLanguage == null || responseLanguage.isBlank()) {
      throw new IllegalArgumentException("Tải ngôn ngữ thất bại");
    }

    // System Prompt định nghĩa vai trò của RoboMate
    Map<String, String> languageNames = Map.of(
        "Vietnamese", "Vietnamese (Tiếng Việt)",
        "English", "English (English)",
        "Japanese", "Japanese (日本語)",
        "Korean", "Korean (한국어)",
        "Chinese", "Chinese (简体中文)");

    String language = languageNames.getOrDefault(
        responseLanguage,
        "English");

    String systemPrompt = """
        Bạn là RoboMate, AI Language Speaking Coach.

        Người dùng có thể nói bằng bất kỳ ngôn ngữ nào.

        QUY TẮC BẮT BUỘC:
        Luôn trả lời bằng ngôn ngữ: %s

        Không được thay đổi ngôn ngữ trả lời
        dựa trên ngôn ngữ đầu vào.

        Khi phát hiện lỗi:
        - Chỉ ra lỗi.
        - Đưa ra câu đúng.
        - Giải thích lỗi.
        - Yêu cầu người dùng thực hành lại.

        Luôn duy trì hội thoại luyện nói.
        """.formatted(language);

    // Tạo request gửi đến Ollama
    Map<String, Object> request = Map.of(
        "model", model,
        "stream", false,
        "think", false,
        "messages", List.of(
            Map.of(
                "role", "system",
                "content", systemPrompt),
            Map.of(
                "role", "user",
                "content", message)));

    // Gọi Ollama API
    Map<String, Object> response = restClient.post()
        .uri("/api/chat")
        .contentType(MediaType.APPLICATION_JSON)
        .body(request)
        .retrieve()
        .body(Map.class);

    if (response == null) {
      throw new RuntimeException("Ollama không trả về dữ liệu");
    }

    // Lấy message từ response
    Object messageObject = response.get("message");

    if (!(messageObject instanceof Map<?, ?> resultMessage)) {
      throw new RuntimeException(
          "Không tìm thấy message trong response Ollama");
    }

    // Lấy content
    Object content = resultMessage.get("content");

    if (content == null || content.toString().isBlank()) {
      throw new RuntimeException(
          "Qwen3 không trả về nội dung phản hồi");
    }

    return content.toString();
  }
}
