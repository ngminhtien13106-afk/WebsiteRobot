package vn.websiteRobot.Service.rag;

/**
 * Lớp trừu tượng cho bộ tạo vector embedding cục bộ (ONNX E5, Ollama, hoặc Keyword-only).
 */
public interface EmbeddingProvider {

  String providerId();

  String modelName();

  boolean isAvailable();

  float[] embedPassage(String text);

  float[] embedQuery(String text);

  /**
   * Chuẩn hóa L2 tại chỗ (hoặc trả bản sao đã chuẩn hóa) để Cosine Similarity
   * chỉ cần phép nhân tích vô hướng (dot product) không cần Math.sqrt.
   */
  static float[] l2Normalize(float[] vector) {
    if (vector == null || vector.length == 0) {
      return vector;
    }
    double sumSq = 0.0;
    for (float v : vector) {
      sumSq += (double) v * (double) v;
    }
    if (sumSq <= 1e-12) {
      return vector;
    }
    float invNorm = (float) (1.0 / Math.sqrt(sumSq));
    float[] normalized = new float[vector.length];
    for (int i = 0; i < vector.length; i++) {
      normalized[i] = vector[i] * invNorm;
    }
    return normalized;
  }

  /**
   * Tích vô hướng cho 2 vector đã chuẩn hóa L2 (= Cosine Similarity).
   */
  static double dotProduct(float[] a, float[] b) {
    if (a == null || b == null || a.length == 0 || a.length != b.length) {
      return 0.0;
    }
    double sum = 0.0;
    for (int i = 0; i < a.length; i++) {
      sum += (double) a[i] * (double) b[i];
    }
    return sum;
  }
}
