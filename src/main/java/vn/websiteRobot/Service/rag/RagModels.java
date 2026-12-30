package vn.websiteRobot.Service.rag;

import java.util.List;

public final class RagModels {

  private RagModels() {
  }

  public static final String SOURCE_KNOWLEDGE_BASE = "KNOWLEDGE_BASE";
  public static final String SOURCE_CV_JD = "CV_JD";

  public record RagChunk(
      String id,
      String sourceType,
      String domain,
      String language,
      String sessionId,
      String title,
      String content,
      float[] embedding) {
  }

  public record RetrievedChunk(
      RagChunk chunk,
      double finalScore,
      double cosineScore,
      double keywordScore) {
  }

  public record RagContextResult(
      String promptBlock,
      boolean usedCv,
      boolean usedKb,
      String badgeLabel,
      List<RetrievedChunk> chunks) {

    public static RagContextResult empty() {
      return new RagContextResult("", false, false, null, List.of());
    }

    public boolean hasContext() {
      return promptBlock != null && !promptBlock.isBlank();
    }

    public List<String> chunkIds() {
      if (chunks == null || chunks.isEmpty()) {
        return List.of();
      }
      return chunks.stream()
          .map(c -> c.chunk().id())
          .toList();
    }
  }

  public record RagStatusResponse(
      boolean enabled,
      String activeProvider,
      int kbChunkCount,
      int activeSessionChunks,
      String modelName) {
  }

  public record RagDebugRequest(
      String query,
      String domain,
      String sessionId,
      Integer topK) {
  }

  public record RagDebugItem(
      String id,
      String sourceType,
      String domain,
      String title,
      String content,
      double finalScore,
      double cosineScore,
      double keywordScore) {
  }

  public record RagDebugResponse(
      String activeProvider,
      String query,
      int totalMatches,
      List<RagDebugItem> results) {
  }
}
