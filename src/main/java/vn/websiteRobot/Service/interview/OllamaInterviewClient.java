package vn.websiteRobot.Service.interview;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Client gọi Ollama tách biệt 2 chế độ:
 * 1) Chế độ phỏng vấn trực tiếp: model "interview-bot" (fallback về qwen3:1.7b nếu chưa tạo Modelfile),
 *    think=false, num_predict=180, lọc sạch <think>...</think> và emoji.
 * 2) Chế độ chấm điểm cuối phiên: model "qwen3:1.7b", format="json", temperature=0.2.
 */
@Component
public class OllamaInterviewClient {

  public record GenerationResult(String text, String modelUsed) {
  }

  private static final long MODEL_MISSING_CACHE_MS = 5 * 60 * 1000L;

  private final HttpClient httpClient;
  private final ObjectMapper objectMapper;
  private final String apiUrl;
  private final String interviewModel;
  private final String evaluationModel;
  private volatile long interviewModelMissingUntil = 0L;

  public OllamaInterviewClient(
      @Value("${ollama.api.url:http://localhost:11434}") String apiUrl,
      @Value("${ollama.interview.model:interview-bot}") String interviewModel,
      @Value("${ollama.evaluation.model:qwen3:1.7b}") String evaluationModel,
      ObjectMapper objectMapper) {

    this.apiUrl = apiUrl;
    this.interviewModel = interviewModel;
    this.evaluationModel = evaluationModel;
    this.objectMapper = objectMapper;
    this.httpClient = HttpClient.newBuilder()
        .version(HttpClient.Version.HTTP_1_1)
        .connectTimeout(Duration.ofSeconds(8))
        .build();
  }

  public GenerationResult generateInterviewTurn(List<Map<String, String>> messages) {
    return generateInterviewTurn(messages, 0.50, 1.22);
  }

  public GenerationResult generateInterviewTurn(
      List<Map<String, String>> messages,
      double temperature,
      double repeatPenalty) {
    Map<String, Object> options = Map.of(
        "temperature", temperature,
        "top_p", 0.85,
        "repeat_penalty", repeatPenalty,
        "num_ctx", 2048,
        "num_predict", 180);

    boolean useFallbackDirectly = !interviewModel.equals(evaluationModel)
        && System.currentTimeMillis() < interviewModelMissingUntil;

    if (!useFallbackDirectly) {
      try {
        String raw = callChat(interviewModel, messages, options, null, Duration.ofSeconds(45));
        interviewModelMissingUntil = 0L;
        return new GenerationResult(cleanSpokenReply(raw), interviewModel);
      } catch (ModelNotFoundException e) {
        interviewModelMissingUntil = System.currentTimeMillis() + MODEL_MISSING_CACHE_MS;
      }
    }

    String raw = callChat(evaluationModel, messages, options, null, Duration.ofSeconds(45));
    return new GenerationResult(cleanSpokenReply(raw), evaluationModel);
  }

  public JsonNode generateEvaluationJson(List<Map<String, String>> messages) {
    Map<String, Object> options = Map.of(
        "temperature", 0.2,
        "top_p", 0.85,
        "num_ctx", 4096,
        "num_predict", 950);

    String raw = callChat(evaluationModel, messages, options, "json", Duration.ofSeconds(75));
    String cleaned = stripThinkTags(raw).trim();
    // Trích phần JSON nếu model bọc trong code fence
    int firstBrace = cleaned.indexOf('{');
    int lastBrace = cleaned.lastIndexOf('}');
    if (firstBrace >= 0 && lastBrace > firstBrace) {
      cleaned = cleaned.substring(firstBrace, lastBrace + 1);
    }

    try {
      return objectMapper.readTree(cleaned);
    } catch (IOException e) {
      throw new RuntimeException("JSON chấm điểm không hợp lệ: " + e.getMessage(), e);
    }
  }

  public JsonNode generateCvSummaryJson(List<Map<String, String>> messages) {
    Map<String, Object> options = Map.of(
        "temperature", 0.2,
        "top_p", 0.85,
        "num_ctx", 4096,
        "num_predict", 500);

    String raw = callChat(evaluationModel, messages, options, "json", Duration.ofSeconds(60));
    String cleaned = stripThinkTags(raw).trim();
    int firstBrace = cleaned.indexOf('{');
    int lastBrace = cleaned.lastIndexOf('}');
    if (firstBrace >= 0 && lastBrace > firstBrace) {
      cleaned = cleaned.substring(firstBrace, lastBrace + 1);
    }

    try {
      return objectMapper.readTree(cleaned);
    } catch (IOException e) {
      throw new RuntimeException("JSON tóm tắt CV không hợp lệ: " + e.getMessage(), e);
    }
  }

  public String translateToVietnamese(String text, String sourceLanguage) {
    if (text == null || text.isBlank() || "vi-VN".equals(sourceLanguage)) {
      return text == null ? "" : text.trim();
    }

    List<Map<String, String>> messages = List.of(
        Map.of(
            "role", "system",
            "content", "/no_think Translate the interview question into natural, concise Vietnamese. Output only the Vietnamese translation, plain text, no explanation."),
        Map.of("role", "user", "content", text));

    Map<String, Object> options = Map.of(
        "temperature", 0.2,
        "num_predict", 160);

    String raw = callChat(evaluationModel, messages, options, null, Duration.ofSeconds(25));
    return cleanSpokenReply(raw);
  }

  private String callChat(
      String targetModel,
      List<Map<String, String>> messages,
      Map<String, Object> options,
      String format,
      Duration timeout) {

    try {
      Map<String, Object> payload;
      if (format != null) {
        payload = Map.of(
            "model", targetModel,
            "stream", false,
            "think", false,
            "format", format,
            "keep_alive", "15m",
            "options", options,
            "messages", messages);
      } else {
        payload = Map.of(
            "model", targetModel,
            "stream", false,
            "think", false,
            "keep_alive", "15m",
            "options", options,
            "messages", messages);
      }

      String jsonBody = objectMapper.writeValueAsString(payload);
      HttpRequest request = HttpRequest.newBuilder()
          .uri(URI.create(apiUrl + "/api/chat"))
          .timeout(timeout)
          .header("Content-Type", "application/json")
          .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
          .build();

      HttpResponse<String> response = httpClient.send(
          request,
          HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

      if (response.statusCode() == 404) {
        throw new ModelNotFoundException("Model chưa tồn tại trên Ollama: " + targetModel);
      }

      if (response.statusCode() != 200) {
        String body = response.body();
        if (body != null && body.toLowerCase().contains("not found")) {
          throw new ModelNotFoundException("Model chưa tồn tại trên Ollama: " + targetModel);
        }
        throw new RuntimeException("Ollama HTTP " + response.statusCode() + ": " + body);
      }

      JsonNode root = objectMapper.readTree(response.body());
      String content = root.path("message").path("content").asText("");
      if (content.isBlank()) {
        throw new RuntimeException("Ollama trả về nội dung rỗng");
      }
      return content;

    } catch (ModelNotFoundException e) {
      throw e;
    } catch (IOException e) {
      throw new RuntimeException("Không thể kết nối Ollama: " + e.getMessage(), e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new RuntimeException("Yêu cầu Ollama bị gián đoạn", e);
    }
  }

  public static String stripThinkTags(String text) {
    if (text == null) return "";
    return text.replaceAll("(?s)<think>.*?</think>", "");
  }

  public static String cleanSpokenReply(String text) {
    String noThink = stripThinkTags(text);
    // Loại bỏ Markdown phổ biến và emoji để câu thoại đọc mượt
    String plain = noThink
        .replaceAll("```[\\s\\S]*?```", " ")
        .replaceAll("[*_`#]+", "")
        .replaceAll("(?m)^\\s*[-•]\\s+", "")
        .replaceAll("\\s+", " ")
        .trim();

    StringBuilder sb = new StringBuilder(plain.length());
    for (int i = 0; i < plain.length(); ) {
      int cp = plain.codePointAt(i);
      i += Character.charCount(cp);
      if ((cp >= 0x1F300 && cp <= 0x1FAFF) || (cp >= 0x2600 && cp <= 0x27BF) || cp == 0xFE0F || cp == 0x200D) {
        continue;
      }
      sb.appendCodePoint(cp);
    }
    return sb.toString().replaceAll("\\s+", " ").trim();
  }

  private static final class ModelNotFoundException extends RuntimeException {
    ModelNotFoundException(String message) {
      super(message);
    }
  }
}
