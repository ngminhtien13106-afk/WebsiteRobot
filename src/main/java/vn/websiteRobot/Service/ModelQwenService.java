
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

  public String chat(String message) {

    String systemPrompt = """
        Bạn là RoboMate, robot hỗ trợ luyện ngoại ngữ.

        Bạn hỗ trợ:
        - Tiếng Việt
        - English
        - 日本語
        - 한국어

        Hãy trả lời bằng ngôn ngữ người dùng đang sử dụng.
        Giải thích ngắn gọn, tự nhiên và dễ hiểu.
        Khi người dùng mắc lỗi ngữ pháp,
        hãy sửa lỗi và giải thích.
        """;

    Map<String, Object> request = Map.of(
        "model", model,
        "stream", false,
        "messages", List.of(
            Map.of(
                "role", "system",
                "content", systemPrompt),
            Map.of(
                "role", "user",
                "content", message)));

    // Gửi request đến Ollama
    Map response = restClient.post()
        .uri("/api/chat")
        .contentType(MediaType.APPLICATION_JSON)
        .body(request)
        .retrieve()
        .body(Map.class);

    if (response == null) {
      throw new RuntimeException("Ollama không trả về dữ liệu");
    }

    // Lấy object message
    Object messageObject = response.get("message");

    if (!(messageObject instanceof Map)) {
      throw new RuntimeException("Không tìm thấy message trong response");
    }

    Map resultMessage = (Map) messageObject;

    // Lấy nội dung content
    Object content = resultMessage.get("content");

    if (content == null) {
      throw new RuntimeException("Ollama không trả về nội dung");
    }

    return content.toString();
  }
}
