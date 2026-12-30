package vn.websiteRobot.Service.rag;

import org.springframework.stereotype.Component;

/**
 * Chế độ dự phòng an toàn (không cần file ONNX hay Ollama embedding).
 * Trả về null embedding để LocalVectorStore tự chuyển sang chấm điểm từ khóa BM25/TF-IDF nhẹ.
 */
@Component
public class KeywordOnlyEmbeddingProvider implements EmbeddingProvider {

  @Override
  public String providerId() {
    return "keyword-only";
  }

  @Override
  public String modelName() {
    return "bm25-keyword-fallback";
  }

  @Override
  public boolean isAvailable() {
    return true;
  }

  @Override
  public float[] embedPassage(String text) {
    return null;
  }

  @Override
  public float[] embedQuery(String text) {
    return null;
  }
}
