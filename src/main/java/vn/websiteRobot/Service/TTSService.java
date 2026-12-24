
package vn.websiteRobot.Service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.ObjectMapper;

@Service
public class TTSService {

  private final HttpClient httpClient;
  private final ObjectMapper objectMapper;
  private final String apiUrl;

  public TTSService(
      ObjectMapper objectMapper,
      @Value("${tts.api.url}") String apiUrl) {

    this.objectMapper = objectMapper;
    this.apiUrl = apiUrl;

    this.httpClient = HttpClient.newBuilder()
        .version(HttpClient.Version.HTTP_1_1)
        .build();
  }

  public byte[] generateSpeech(String text, String language) {

    try {
      // 1. Chuẩn bị dữ liệu gửi đến FastAPI
      Map<String, Object> requestBody = new HashMap<>();

      requestBody.put("text", text);
      requestBody.put("voice", "M1");
      requestBody.put("lang", language);

      // 2. Chuyển Map thành JSON
      String jsonBody = objectMapper.writeValueAsString(requestBody);


      // 3. Tạo HTTP request đến FastAPI
      HttpRequest request = HttpRequest.newBuilder()
          .uri(URI.create(apiUrl + "/tts"))
          .header("Content-Type", "application/json")
          .header("Accept", "audio/wav")
          .POST(HttpRequest.BodyPublishers.ofString(
              jsonBody,
              StandardCharsets.UTF_8))
          .build();

      // 4. Gửi request và nhận dữ liệu WAV
      HttpResponse<byte[]> response = httpClient.send(
          request,
          HttpResponse.BodyHandlers.ofByteArray());

      System.out.println("========== TTS RESPONSE ==========");
      System.out.println("Status: " + response.statusCode());
      System.out.println("Content-Type: "
          + response.headers().firstValue("Content-Type").orElse("unknown"));
      System.out.println("Audio bytes: " + response.body().length);

      // 5. Kiểm tra kết quả
      if (response.statusCode() != 200) {

        String errorMessage = new String(
            response.body(),
            StandardCharsets.UTF_8);

        throw new RuntimeException(
            "FastAPI TTS Error: " + errorMessage);
      }

      if (response.body().length == 0) {
        throw new RuntimeException("FastAPI trả về file âm thanh rỗng!");
      }

      return response.body();

    } catch (IOException e) {

      throw new RuntimeException(
          "Không thể kết nối FastAPI: " + e.getMessage(), e);

    } catch (InterruptedException e) {

      Thread.currentThread().interrupt();

      throw new RuntimeException(
          "Request TTS bị gián đoạn", e);
    }
  }
}
