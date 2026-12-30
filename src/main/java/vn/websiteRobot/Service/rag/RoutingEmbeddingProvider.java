package vn.websiteRobot.Service.rag;

import java.util.Locale;

import org.springframework.stereotype.Service;

/**
 * Điều phối lựa chọn EmbeddingProvider theo application.properties với cơ chế tự động
 * rơi về dự phòng an toàn (onnx -> ollama -> keyword-only), không bao giờ ném lỗi 500.
 */
@Service
public class RoutingEmbeddingProvider {

  private final RagProperties properties;
  private final OnnxE5EmbeddingProvider onnxProvider;
  private final OllamaEmbeddingProvider ollamaProvider;
  private final KeywordOnlyEmbeddingProvider keywordProvider;

  public RoutingEmbeddingProvider(
      RagProperties properties,
      OnnxE5EmbeddingProvider onnxProvider,
      OllamaEmbeddingProvider ollamaProvider,
      KeywordOnlyEmbeddingProvider keywordProvider) {
    this.properties = properties;
    this.onnxProvider = onnxProvider;
    this.ollamaProvider = ollamaProvider;
    this.keywordProvider = keywordProvider;
  }

  public EmbeddingProvider resolveActiveProvider() {
    String configured = properties.getEmbeddingProvider() == null
        ? "onnx"
        : properties.getEmbeddingProvider().trim().toLowerCase(Locale.ROOT);

    return switch (configured) {
      case "keyword-only", "keyword" -> keywordProvider;
      case "ollama" -> ollamaProvider.isAvailable() ? ollamaProvider : keywordProvider;
      default -> {
        if (onnxProvider.isAvailable()) {
          yield onnxProvider;
        }
        if (ollamaProvider.isAvailable()) {
          yield ollamaProvider;
        }
        yield keywordProvider;
      }
    };
  }

  public float[] embedPassage(String text) {
    try {
      return resolveActiveProvider().embedPassage(text);
    } catch (Exception ignored) {
      return null;
    }
  }

  public float[] embedQuery(String text) {
    try {
      return resolveActiveProvider().embedQuery(text);
    } catch (Exception ignored) {
      return null;
    }
  }
}
