package vn.websiteRobot.Service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.ObjectMapper;

@Service
public class TTSService {

  private final HttpClient httpClient;
  private final ObjectMapper objectMapper;
  private final String apiUrl;

  public TTSService(
      ObjectMapper objectMapper,
      @Value("${ai.gateway.url:${tts.api.url:http://127.0.0.1:8000}}") String apiUrl) {

    this.objectMapper = objectMapper;
    this.apiUrl = apiUrl;

    this.httpClient = HttpClient.newBuilder()
        .version(HttpClient.Version.HTTP_1_1)
        .connectTimeout(Duration.ofSeconds(10))
        .build();
  }

  public byte[] generateSpeech(String text, String language) {
    return generateSpeech(text, language, null);
  }

  public byte[] generateSpeech(String text, String language, Double speed) {
    if (text == null || text.isBlank()) {
      throw new IllegalArgumentException("Nội dung cần tổng hợp giọng nói không được để trống");
    }

    try {
      Map<String, Object> requestBody = new HashMap<>();
      requestBody.put("text", text);
      requestBody.put("voice", "M1");
      requestBody.put("lang", language != null && !language.isBlank() ? language : "vi");
      if (speed != null && speed > 0) {
        requestBody.put("speed", speed);
      }

      String jsonBody = objectMapper.writeValueAsString(requestBody);

      HttpRequest request = HttpRequest.newBuilder()
          .uri(URI.create(apiUrl + "/tts"))
          .timeout(Duration.ofSeconds(90))
          .header("Content-Type", "application/json")
          .header("Accept", "audio/wav")
          .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
          .build();

      HttpResponse<byte[]> response = httpClient.send(
          request,
          HttpResponse.BodyHandlers.ofByteArray());

      if (response.statusCode() == 204) {
        return new byte[0];
      }

      if (response.statusCode() != 200) {
        String errorMessage = new String(response.body(), StandardCharsets.UTF_8);
        throw new RuntimeException("FastAPI TTS Error (" + response.statusCode() + "): " + errorMessage);
      }

      if (response.body().length == 0) {
        throw new RuntimeException("FastAPI trả về file âm thanh rỗng!");
      }

      return response.body();

    } catch (IOException e) {
      throw new RuntimeException("Không thể kết nối FastAPI: " + e.getMessage(), e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new RuntimeException("Request TTS bị gián đoạn", e);
    }
  }
}
