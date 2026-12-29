package vn.websiteRobot.Service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.multipart.MultipartFile;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@Service
public class WhisperService {

  private final RestClient restClient;
  private final ObjectMapper objectMapper;

  public WhisperService(
      @Value("${ai.gateway.url:${whisper.api.url:http://127.0.0.1:8000}}") String gatewayUrl,
      ObjectMapper objectMapper) {

    this.restClient = RestClient.create(gatewayUrl);
    this.objectMapper = objectMapper;
  }

  public String speechToText(MultipartFile audioFile, String language) {

    if (audioFile == null || audioFile.isEmpty()) {
      throw new IllegalArgumentException("File âm thanh không được để trống");
    }

    try {
      MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();

      body.add("file", audioFile.getResource());
      body.add("temperature", "0.0");
      body.add("response_format", "json");
      body.add("language", language);

      String response = restClient.post()
          .uri("/stt")
          .contentType(MediaType.MULTIPART_FORM_DATA)
          .body(body)
          .retrieve()
          .body(String.class);

      JsonNode result = objectMapper.readTree(response);

      String transcript = result.path("text").asText("").trim();

      System.out.println("Whisper (via FastAPI) language: " + language);
      System.out.println("Whisper JSON: " + response);
      System.out.println("Transcript: " + transcript);

      return transcript;

    } catch (Exception e) {
      throw new RuntimeException(
          "Không thể chuyển đổi giọng nói thành văn bản: " + e.getMessage(),
          e);
    }
  }
}
