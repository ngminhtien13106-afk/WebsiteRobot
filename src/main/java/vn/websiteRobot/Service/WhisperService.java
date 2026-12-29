package vn.websiteRobot.Service;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.multipart.MultipartFile;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@Service
public class WhisperService {

  private static final Pattern NON_SPEECH_TOKEN_PATTERN = Pattern.compile(
      "^(\\s*(\\[[^\\]]*\\]|\\([^)]*\\)|♪+|\\.+))+\\s*$");

  private final RestClient restClient;
  private final ObjectMapper objectMapper;

  public WhisperService(
      @Value("${ai.gateway.url:${whisper.api.url:http://127.0.0.1:8000}}") String gatewayUrl,
      ObjectMapper objectMapper) {

    // FastAPI/Uvicorn chỉ hỗ trợ HTTP/1.1; ép HTTP_1_1 để tránh lỗi Upgrade h2c làm mất multipart body (422)
    HttpClient httpClient = HttpClient.newBuilder()
        .version(HttpClient.Version.HTTP_1_1)
        .connectTimeout(Duration.ofSeconds(10))
        .build();

    JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
    requestFactory.setReadTimeout(Duration.ofSeconds(90));

    this.restClient = RestClient.builder()
        .baseUrl(gatewayUrl)
        .requestFactory(requestFactory)
        .build();
    this.objectMapper = objectMapper;
  }

  public String speechToText(MultipartFile audioFile, String language) {

    if (audioFile == null || audioFile.isEmpty()) {
      throw new IllegalArgumentException("File âm thanh không được để trống");
    }

    String normalizedLanguage = (language == null || language.isBlank()) ? "auto" : language.trim();
    String rawFilename = audioFile.getOriginalFilename();
    String safeFilename = (rawFilename == null || rawFilename.isBlank()) ? "recording.webm" : rawFilename;

    try {
      byte[] audioBytes = audioFile.getBytes();
      ByteArrayResource fileResource = new ByteArrayResource(audioBytes) {
        @Override
        public String getFilename() {
          return safeFilename;
        }
      };

      MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();

      body.add("file", fileResource);
      body.add("temperature", "0.0");
      body.add("response_format", "json");
      body.add("language", normalizedLanguage);

      String response = restClient.post()
          .uri("/stt")
          .contentType(MediaType.MULTIPART_FORM_DATA)
          .body(body)
          .retrieve()
          .body(String.class);

      JsonNode result = objectMapper.readTree(response);

      String transcript = sanitizeTranscript(result.path("text").asText(""));

      System.out.println("Whisper (via FastAPI) language: " + normalizedLanguage);
      System.out.println("Whisper JSON: " + response);
      System.out.println("Transcript: " + transcript);

      return transcript;

    } catch (IllegalArgumentException e) {
      throw e;
    } catch (Exception e) {
      throw new RuntimeException(
          "Không thể chuyển đổi giọng nói thành văn bản: " + e.getMessage(),
          e);
    }
  }

  private String sanitizeTranscript(String rawText) {
    if (rawText == null) {
      return "";
    }
    String trimmed = rawText.trim();
    if (trimmed.isEmpty() || NON_SPEECH_TOKEN_PATTERN.matcher(trimmed).matches()) {
      return "";
    }
    return trimmed;
  }
}
