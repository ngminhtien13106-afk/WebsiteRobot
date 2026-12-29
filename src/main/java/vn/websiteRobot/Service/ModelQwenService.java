package vn.websiteRobot.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@Service
public class ModelQwenService {

  private final RestClient restClient;
  private final HttpClient httpClient;
  private final ObjectMapper objectMapper;
  private final String apiUrl;
  private final String model;

  public ModelQwenService(
      @Value("${ollama.api.url}") String apiUrl,
      @Value("${ollama.model}") String model,
      ObjectMapper objectMapper) {

    this.apiUrl = apiUrl;
    this.model = model;
    this.objectMapper = objectMapper;
    this.restClient = RestClient.builder()
        .baseUrl(apiUrl)
        .build();
    this.httpClient = HttpClient.newBuilder()
        .version(HttpClient.Version.HTTP_1_1)
        .connectTimeout(Duration.ofSeconds(15))
        .build();
  }

  /**
   * Gửi tin nhắn đồng bộ (fallback) đến Qwen3 qua Ollama API.
   */
  public String chat(String message, String responseLanguage) {
    validateInputs(message, responseLanguage);

    Map<String, Object> request = buildOllamaPayload(message, responseLanguage, false);

    Map<?, ?> response = restClient.post()
        .uri("/api/chat")
        .contentType(MediaType.APPLICATION_JSON)
        .body(request)
        .retrieve()
        .body(Map.class);

    if (response == null) {
      throw new RuntimeException("Ollama không trả về dữ liệu");
    }

    Object messageObject = response.get("message");
    if (!(messageObject instanceof Map<?, ?> resultMessage)) {
      throw new RuntimeException("Không tìm thấy message trong response Ollama");
    }

    Object content = resultMessage.get("content");
    if (content == null || content.toString().isBlank()) {
      throw new RuntimeException("Qwen3 không trả về nội dung phản hồi");
    }

    return stripThinkTags(content.toString()).trim();
  }

  /**
   * Gửi tin nhắn dạng streaming NDJSON đến Qwen3 (stream=true, think=false)
   * và gọi callback onToken ngay khi mỗi token được sinh ra.
   */
  public String streamChat(
      String message,
      String responseLanguage,
      Consumer<String> onToken) {

    validateInputs(message, responseLanguage);

    try {
      Map<String, Object> payload = buildOllamaPayload(message, responseLanguage, true);
      String jsonBody = objectMapper.writeValueAsString(payload);

      HttpRequest request = HttpRequest.newBuilder()
          .uri(URI.create(apiUrl + "/api/chat"))
          .timeout(Duration.ofMinutes(3))
          .header("Content-Type", "application/json")
          .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
          .build();

      HttpResponse<InputStream> response = httpClient.send(
          request,
          HttpResponse.BodyHandlers.ofInputStream());

      if (response.statusCode() != 200) {
        String errorBody = new String(response.body().readAllBytes(), StandardCharsets.UTF_8);
        throw new RuntimeException("Ollama error (" + response.statusCode() + "): " + errorBody);
      }

      StringBuilder fullAnswer = new StringBuilder();
      ThinkTagFilter thinkFilter = new ThinkTagFilter();

      try (BufferedReader reader = new BufferedReader(
          new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {

        String line;
        while ((line = reader.readLine()) != null) {
          if (line.isBlank()) {
            continue;
          }

          JsonNode node = objectMapper.readTree(line);
          if (node.has("error")) {
            throw new RuntimeException("Ollama stream error: " + node.path("error").asText());
          }

          String rawToken = node.path("message").path("content").asText("");
          if (!rawToken.isEmpty()) {
            String cleanToken = thinkFilter.process(rawToken);
            if (!cleanToken.isEmpty()) {
              fullAnswer.append(cleanToken);
              if (onToken != null) {
                onToken.accept(cleanToken);
              }
            }
          }

          if (node.path("done").asBoolean(false)) {
            break;
          }
        }
      }

      String remaining = thinkFilter.flush();
      if (!remaining.isEmpty()) {
        fullAnswer.append(remaining);
        if (onToken != null) {
          onToken.accept(remaining);
        }
      }

      String result = fullAnswer.toString().trim();
      if (result.isEmpty()) {
        throw new RuntimeException("Qwen3 không trả về nội dung phản hồi");
      }

      return result;

    } catch (IOException e) {
      throw new RuntimeException("Không thể kết nối Ollama streaming: " + e.getMessage(), e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new RuntimeException("Luồng streaming Ollama bị gián đoạn", e);
    }
  }

  private void validateInputs(String message, String responseLanguage) {
    if (message == null || message.isBlank()) {
      throw new IllegalArgumentException("Tin nhắn không được để trống");
    }
    if (responseLanguage == null || responseLanguage.isBlank()) {
      throw new IllegalArgumentException("Tải ngôn ngữ thất bại");
    }
  }

  private Map<String, Object> buildOllamaPayload(
      String message,
      String responseLanguage,
      boolean stream) {

    String systemPrompt = buildSystemPrompt(responseLanguage);

    return Map.of(
        "model", model,
        "stream", stream,
        "think", false,
        "messages", List.of(
            Map.of("role", "system", "content", systemPrompt),
            Map.of("role", "user", "content", message)));
  }

  private String buildSystemPrompt(String responseLanguage) {
    Map<String, String> languageNames = Map.of(
        "Vietnamese", "Vietnamese (Tiếng Việt)",
        "English", "English (English)",
        "Japanese", "Japanese (日本語)",
        "Korean", "Korean (한국어)",
        "Chinese", "Chinese (简体中文)");

    String language = languageNames.getOrDefault(responseLanguage, "English");

    return """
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

        Luôn duy trì hội thoại luyện nói, dùng câu ngắn gọn, tự nhiên để dễ đọc thành tiếng.
        """.formatted(language);
  }

  private String stripThinkTags(String text) {
    return text.replaceAll("(?s)<think>.*?</think>", "");
  }

  /**
   * Bộ lọc phòng vệ trường hợp bản Ollama cũ vẫn phát thẻ <think>...</think>
   * dù đã gửi "think": false.
   */
  private static final class ThinkTagFilter {
    private static final String OPEN_TAG = "<think>";
    private static final String CLOSE_TAG = "</think>";

    private boolean insideThink = false;
    private final StringBuilder pending = new StringBuilder();

    String process(String chunk) {
      pending.append(chunk);
      StringBuilder out = new StringBuilder();

      while (pending.length() > 0) {
        if (insideThink) {
          int closeIdx = pending.indexOf(CLOSE_TAG);
          if (closeIdx >= 0) {
            pending.delete(0, closeIdx + CLOSE_TAG.length());
            insideThink = false;
          } else {
            int keep = Math.min(pending.length(), CLOSE_TAG.length() - 1);
            pending.delete(0, pending.length() - keep);
            break;
          }
        } else {
          int openIdx = pending.indexOf(OPEN_TAG);
          if (openIdx >= 0) {
            out.append(pending, 0, openIdx);
            pending.delete(0, openIdx + OPEN_TAG.length());
            insideThink = true;
          } else {
            int partial = partialPrefixMatch(pending, OPEN_TAG);
            int safeLen = pending.length() - partial;
            if (safeLen > 0) {
              out.append(pending, 0, safeLen);
              pending.delete(0, safeLen);
            }
            break;
          }
        }
      }

      return out.toString();
    }

    String flush() {
      if (insideThink) {
        pending.setLength(0);
        return "";
      }
      String rest = pending.toString();
      pending.setLength(0);
      return rest;
    }

    private int partialPrefixMatch(CharSequence text, String tag) {
      int maxCheck = Math.min(text.length(), tag.length() - 1);
      for (int len = maxCheck; len >= 1; len--) {
        boolean match = true;
        int start = text.length() - len;
        for (int i = 0; i < len; i++) {
          if (text.charAt(start + i) != tag.charAt(i)) {
            match = false;
            break;
          }
        }
        if (match) {
          return len;
        }
      }
      return 0;
    }
  }
}
