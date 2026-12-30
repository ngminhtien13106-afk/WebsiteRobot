package vn.websiteRobot.Service.rag;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Embedding Provider dự phòng qua Ollama (/api/embed):
 * - Dùng model "paraphrase-multilingual" kèm "keep_alive": "30s" để Ollama tự giải phóng RAM
 *   nhường bộ nhớ cho qwen3:1.7b trên máy 8 GB RAM.
 * - Lưu dạng float[] đã chuẩn hóa L2 (giảm 50% RAM so với double[]).
 */
@Component
public class OllamaEmbeddingProvider implements EmbeddingProvider {

  private static final Logger log = LoggerFactory.getLogger(OllamaEmbeddingProvider.class);
  private static final long UNAVAILABLE_CACHE_MS = 2 * 60 * 1000L;

  private final HttpClient httpClient;
  private final ObjectMapper objectMapper;
  private final String ollamaApiUrl;
  private final String model;
  private final String keepAlive;

  private volatile long unavailableUntil = 0L;
  private volatile long verifiedAvailableUntil = 0L;

  public OllamaEmbeddingProvider(
      @Value("${ollama.api.url:http://localhost:11434}") String ollamaApiUrl,
      RagProperties properties,
      ObjectMapper objectMapper) {
    this.ollamaApiUrl = ollamaApiUrl;
    this.model = properties.getOllamaModel();
    this.keepAlive = properties.getOllamaKeepAlive();
    this.objectMapper = objectMapper;
    this.httpClient = HttpClient.newBuilder()
        .version(HttpClient.Version.HTTP_1_1)
        .connectTimeout(Duration.ofSeconds(4))
        .build();
  }

  @Override
  public String providerId() {
    return "ollama";
  }

  @Override
  public String modelName() {
    return model;
  }

  @Override
  public boolean isAvailable() {
    long now = System.currentTimeMillis();
    if (now < verifiedAvailableUntil) {
      return true;
    }
    if (now < unavailableUntil) {
      return false;
    }

    try {
      HttpRequest req = HttpRequest.newBuilder()
          .uri(URI.create(ollamaApiUrl + "/api/tags"))
          .timeout(Duration.ofSeconds(3))
          .GET()
          .build();
      HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
      if (resp.statusCode() != 200) {
        unavailableUntil = now + UNAVAILABLE_CACHE_MS;
        return false;
      }
      JsonNode root = objectMapper.readTree(resp.body());
      JsonNode models = root.path("models");
      if (models.isArray()) {
        for (JsonNode m : models) {
          String name = m.path("name").asText("");
          if (name.equals(model) || name.startsWith(model + ":")) {
            verifiedAvailableUntil = now + 5 * 60 * 1000L;
            return true;
          }
        }
      }
      unavailableUntil = now + UNAVAILABLE_CACHE_MS;
      return false;
    } catch (Exception e) {
      unavailableUntil = now + UNAVAILABLE_CACHE_MS;
      return false;
    }
  }

  @Override
  public float[] embedPassage(String text) {
    return embedText(text);
  }

  @Override
  public float[] embedQuery(String text) {
    return embedText(text);
  }

  private float[] embedText(String text) {
    if (text == null || text.isBlank() || !isAvailable()) {
      return null;
    }

    try {
      Map<String, Object> payload = Map.of(
          "model", model,
          "input", text.trim(),
          "keep_alive", keepAlive);

      String jsonBody = objectMapper.writeValueAsString(payload);
      HttpRequest req = HttpRequest.newBuilder()
          .uri(URI.create(ollamaApiUrl + "/api/embed"))
          .timeout(Duration.ofSeconds(25))
          .header("Content-Type", "application/json")
          .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
          .build();

      HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
      if (resp.statusCode() != 200) {
        log.warn("Ollama /api/embed HTTP {} cho model {}", resp.statusCode(), model);
        unavailableUntil = System.currentTimeMillis() + UNAVAILABLE_CACHE_MS;
        verifiedAvailableUntil = 0L;
        return null;
      }

      JsonNode root = objectMapper.readTree(resp.body());
      JsonNode embeddings = root.path("embeddings");
      JsonNode firstVec = (embeddings.isArray() && !embeddings.isEmpty())
          ? embeddings.get(0)
          : root.path("embedding");

      if (!firstVec.isArray() || firstVec.isEmpty()) {
        return null;
      }

      float[] vec = new float[firstVec.size()];
      for (int i = 0; i < firstVec.size(); i++) {
        vec[i] = (float) firstVec.get(i).asDouble();
      }
      return EmbeddingProvider.l2Normalize(vec);
    } catch (Exception e) {
      log.warn("Không thể gọi Ollama embedding ({}): {}", model, e.getMessage());
      unavailableUntil = System.currentTimeMillis() + UNAVAILABLE_CACHE_MS;
      verifiedAvailableUntil = 0L;
      return null;
    }
  }
}
