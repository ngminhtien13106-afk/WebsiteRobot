package vn.websiteRobot.Service.rag;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class RagProperties {

  private final boolean enabled;
  private final String embeddingProvider;
  private final String ollamaModel;
  private final String ollamaKeepAlive;
  private final String onnxDir;
  private final String storeDir;
  private final int topK;
  private final double minScore;
  private final int maxContextChars;

  public RagProperties(
      @Value("${rag.enabled:true}") boolean enabled,
      @Value("${rag.embedding.provider:onnx}") String embeddingProvider,
      @Value("${rag.embedding.ollama-model:paraphrase-multilingual}") String ollamaModel,
      @Value("${rag.embedding.ollama-keep-alive:30s}") String ollamaKeepAlive,
      @Value("${rag.embedding.onnx-dir:data/models/multilingual-e5-small-int8}") String onnxDir,
      @Value("${rag.store.dir:data/rag-store}") String storeDir,
      @Value("${rag.top-k:2}") int topK,
      @Value("${rag.min-score:0.45}") double minScore,
      @Value("${rag.max-context-chars:1100}") int maxContextChars) {
    this.enabled = enabled;
    this.embeddingProvider = embeddingProvider;
    this.ollamaModel = ollamaModel;
    this.ollamaKeepAlive = ollamaKeepAlive;
    this.onnxDir = onnxDir;
    this.storeDir = storeDir;
    this.topK = Math.max(1, Math.min(topK, 5));
    this.minScore = Math.max(0.0, Math.min(minScore, 1.0));
    this.maxContextChars = Math.max(300, maxContextChars);
  }

  public boolean isEnabled() {
    return enabled;
  }

  public String getEmbeddingProvider() {
    return embeddingProvider;
  }

  public String getOllamaModel() {
    return ollamaModel;
  }

  public String getOllamaKeepAlive() {
    return ollamaKeepAlive;
  }

  public String getOnnxDir() {
    return onnxDir;
  }

  public String getStoreDir() {
    return storeDir;
  }

  public int getTopK() {
    return topK;
  }

  public double getMinScore() {
    return minScore;
  }

  public int getMaxContextChars() {
    return maxContextChars;
  }
}
