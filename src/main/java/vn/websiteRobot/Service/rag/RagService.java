package vn.websiteRobot.Service.rag;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import vn.websiteRobot.Service.interview.InterviewEvaluationService.AnsweredEntry;
import vn.websiteRobot.Service.rag.RagModels.RagChunk;
import vn.websiteRobot.Service.rag.RagModels.RagContextResult;
import vn.websiteRobot.Service.rag.RagModels.RagDebugItem;
import vn.websiteRobot.Service.rag.RagModels.RagDebugRequest;
import vn.websiteRobot.Service.rag.RagModels.RagDebugResponse;
import vn.websiteRobot.Service.rag.RagModels.RagStatusResponse;
import vn.websiteRobot.Service.rag.RagModels.RetrievedChunk;
import vn.websiteRobot.Service.rag.TextChunker.ChunkPiece;

/**
 * Điều phối toàn bộ hệ thống Local RAG:
 * - Tự động nạp & lập chỉ mục bất đồng bộ kho tri thức tĩnh (classpath:rag-knowledge/*.md) khi boot.
 * - Lập chỉ mục động CV/JD theo từng sessionId (và xóa sạch khi thay/xóa CV).
 * - Truy xuất lai (Hybrid) có lọc metadata chặt chẽ cho từng lượt hỏi phỏng vấn và bước chấm điểm STAR.
 */
@Service
public class RagService {

  private static final Logger log = LoggerFactory.getLogger(RagService.class);

  private record KbSourceDef(String classpathLocation, String domain, String language, String defaultTitle) {
  }

  private static final List<KbSourceDef> KB_SOURCES = List.of(
      new KbSourceDef("rag-knowledge/it-backend-web.md", "it", "all", "IT Backend & Web"),
      new KbSourceDef("rag-knowledge/marketing-sales.md", "marketing", "all", "Marketing & Sales"),
      new KbSourceDef("rag-knowledge/admin-cskh.md", "admin", "all", "Admin & CSKH"),
      new KbSourceDef("rag-knowledge/multilingual-interview-rubric.md", "general", "all", "Tiêu chí phỏng vấn đa ngôn ngữ"));

  private final RagProperties properties;
  private final RoutingEmbeddingProvider embeddingProvider;
  private final TextChunker textChunker;
  private final LocalVectorStore vectorStore;

  private volatile CompletableFuture<Void> initFuture;

  public RagService(
      RagProperties properties,
      RoutingEmbeddingProvider embeddingProvider,
      TextChunker textChunker,
      LocalVectorStore vectorStore) {
    this.properties = properties;
    this.embeddingProvider = embeddingProvider;
    this.textChunker = textChunker;
    this.vectorStore = vectorStore;
  }

  @EventListener(ApplicationReadyEvent.class)
  public void startAsyncKnowledgeBaseIndexing() {
    if (!properties.isEnabled()) {
      log.info("Local RAG đang tắt (rag.enabled=false).");
      return;
    }
    this.initFuture = CompletableFuture.runAsync(this::indexKnowledgeBaseNow);
  }

  public void ensureKnowledgeBaseReady() {
    if (!properties.isEnabled()) {
      return;
    }
    if (vectorStore.getKnowledgeBaseChunkCount() > 0) {
      return;
    }
    if (initFuture != null) {
      try {
        initFuture.get(15, TimeUnit.SECONDS);
        return;
      } catch (Exception ignored) {
      }
    }
    indexKnowledgeBaseNow();
  }

  public synchronized void indexKnowledgeBaseNow() {
    if (!properties.isEnabled()) {
      return;
    }

    try {
      Map<KbSourceDef, String> loadedFiles = new LinkedHashMap<>();
      StringBuilder hashInput = new StringBuilder();

      for (KbSourceDef def : KB_SOURCES) {
        ClassPathResource res = new ClassPathResource(def.classpathLocation());
        if (!res.exists()) {
          continue;
        }
        try (InputStream in = res.getInputStream()) {
          String content = new String(in.readAllBytes(), StandardCharsets.UTF_8);
          loadedFiles.put(def, content);
          hashInput.append(def.classpathLocation()).append('\n').append(content).append('\n');
        }
      }

      String contentHash = sha256Hex(hashInput.toString());
      EmbeddingProvider active = embeddingProvider.resolveActiveProvider();

      if (vectorStore.tryLoadKbFromDisk(contentHash, active.providerId(), active.modelName())) {
        return;
      }

      List<RagChunk> chunks = new ArrayList<>();
      int seq = 0;
      for (Map.Entry<KbSourceDef, String> entry : loadedFiles.entrySet()) {
        KbSourceDef def = entry.getKey();
        List<ChunkPiece> pieces = textChunker.chunkMarkdown(entry.getValue(), def.defaultTitle());
        for (ChunkPiece piece : pieces) {
          seq++;
          float[] vec = active.embedPassage(piece.title() + ": " + piece.content());
          chunks.add(new RagChunk(
              "kb-" + def.domain() + "-" + seq,
              RagModels.SOURCE_KNOWLEDGE_BASE,
              def.domain(),
              def.language(),
              null,
              piece.title(),
              piece.content(),
              vec));
        }
      }

      vectorStore.replaceKnowledgeBase(chunks, contentHash, active.providerId(), active.modelName());
      log.info("Đã lập chỉ mục {} đoạn tri thức RAG (provider={}, model={}).",
          chunks.size(), active.providerId(), active.modelName());
    } catch (IOException e) {
      log.warn("Lỗi nạp tài liệu tri thức RAG: {}", e.getMessage());
    }
  }

  // =========================================================
  // DYNAMIC CV_JD INDEXING PER SESSION
  // =========================================================

  public int indexCvForSession(String sessionId, String rawCvText, String sourceName, String industry) {
    if (!properties.isEnabled() || sessionId == null || sessionId.isBlank()) {
      return 0;
    }

    // Xóa sạch chunk cũ của sessionId trước khi nạp mới
    vectorStore.clearSession(sessionId);

    if (rawCvText == null || rawCvText.isBlank()) {
      return 0;
    }

    String title = (sourceName == null || sourceName.isBlank()) ? "CV ứng viên" : sourceName.trim();
    String domain = LocalVectorStore.normalizeDomain(industry);
    List<ChunkPiece> pieces = textChunker.chunkPlainText(rawCvText, title);

    EmbeddingProvider active = embeddingProvider.resolveActiveProvider();
    List<RagChunk> chunks = new ArrayList<>(pieces.size());
    int seq = 0;
    for (ChunkPiece piece : pieces) {
      seq++;
      float[] vec = active.embedPassage(piece.title() + ": " + piece.content());
      chunks.add(new RagChunk(
          "cv-" + sessionId + "-" + seq,
          RagModels.SOURCE_CV_JD,
          domain,
          "all",
          sessionId,
          piece.title(),
          piece.content(),
          vec));
    }

    vectorStore.replaceSessionChunks(sessionId, chunks);
    return chunks.size();
  }

  public boolean bindDraftCvSession(String draftSessionId, String interviewSessionId) {
    if (!properties.isEnabled()) {
      return false;
    }
    return vectorStore.migrateSessionChunks(draftSessionId, interviewSessionId);
  }

  public void clearSessionCv(String sessionId) {
    vectorStore.clearSession(sessionId);
  }

  // =========================================================
  // RETRIEVAL FOR LIVE INTERVIEW TURNS (WITH EXCLUSION & DIVERSITY)
  // =========================================================

  public RagContextResult retrieve(
      String sessionId,
      String industry,
      String query,
      Set<String> excludedChunkIds) {
    return retrieve(sessionId, industry, query, excludedChunkIds, true);
  }

  public RagContextResult retrieve(
      String sessionId,
      String industry,
      String query,
      Set<String> excludedChunkIds,
      boolean isFollowUp) {

    if (!properties.isEnabled()) {
      return RagContextResult.empty();
    }
    ensureKnowledgeBaseReady();

    String cleanedQuery = query == null ? "" : query.trim();
    if (cleanedQuery.isBlank()) {
      return RagContextResult.empty();
    }

    Set<String> excluded = excludedChunkIds == null ? Set.of() : excludedChunkIds;
    String domain = LocalVectorStore.normalizeDomain(industry);
    float[] queryVec = embeddingProvider.embedQuery(cleanedQuery);
    double minScore = effectiveMinScore(queryVec);

    // Lấy tối đa 1-2 đoạn từ CV_JD của đúng sessionId VÀ 1-2 đoạn từ KNOWLEDGE_BASE của đúng domain,
    // loại trừ các chunk đã bơm ở lượt trước (excludedChunkIds) để tránh lặp tri thức liên tiếp.
    List<RetrievedChunk> cvHits = vectorStore.searchSessionCv(cleanedQuery, queryVec, sessionId, 2, minScore, excluded);
    List<RetrievedChunk> kbHits = vectorStore.searchKnowledgeBase(cleanedQuery, queryVec, domain, 2, minScore, excluded);

    List<RetrievedChunk> selected = selectBalancedTopChunks(cvHits, kbHits, Math.min(3, Math.max(2, properties.getTopK())));
    if (selected.isEmpty()) {
      return RagContextResult.empty();
    }

    return buildAntiParrotPromptBlock(selected, properties.getMaxContextChars(), isFollowUp);
  }

  public RagContextResult retrieveForInterviewTurn(
      String sessionId,
      String industry,
      String currentQuestion,
      String candidateAnswer) {
    return retrieveForInterviewTurn(sessionId, industry, currentQuestion, candidateAnswer, Set.of());
  }

  public RagContextResult retrieveForInterviewTurn(
      String sessionId,
      String industry,
      String currentQuestion,
      String candidateAnswer,
      Set<String> excludedChunkIds) {

    String combinedQuery = ((candidateAnswer != null ? candidateAnswer : "")
        + " " + (currentQuestion != null ? currentQuestion : "")).trim();
    return retrieve(sessionId, industry, combinedQuery, excludedChunkIds, true);
  }

  /**
   * Truy xuất RAG riêng cho câu hỏi chính MỚI:
   * Chỉ dựa trên câu hỏi khung mới + phần CV chưa khai thác, KHÔNG ghép câu hỏi/câu trả lời cũ vào query.
   */
  public RagContextResult retrieveForNewMainQuestion(
      String sessionId,
      String industry,
      String nextQuestionText,
      String unexploitedCvHint,
      Set<String> excludedChunkIds) {

    String freshQuery = ((nextQuestionText != null ? nextQuestionText : "")
        + " " + (unexploitedCvHint != null ? unexploitedCvHint : "")).trim();
    return retrieve(sessionId, industry, freshQuery, excludedChunkIds, false);
  }

  // =========================================================
  // RETRIEVAL FOR QUICK CHAT (/chat) — READ-ONLY ADDITION
  // =========================================================

  public RagContextResult retrieveForQuickChat(String sessionId, String query) {
    return retrieveForQuickChat(sessionId, query, 2, 0.50, 900);
  }

  public RagContextResult retrieveForQuickChat(
      String sessionId,
      String query,
      int topK,
      double minScore,
      int maxContextChars) {

    if (!properties.isEnabled()) {
      return RagContextResult.empty();
    }
    String cleanedQuery = query == null ? "" : query.trim();
    if (cleanedQuery.isBlank()) {
      return RagContextResult.empty();
    }

    ensureKnowledgeBaseReady();

    int safeTopK = Math.max(1, Math.min(topK, 3));
    double safeMinScore = Math.max(0.0, Math.min(minScore, 1.0));
    int safeMaxChars = Math.max(250, maxContextChars);

    float[] queryVec = embeddingProvider.embedQuery(cleanedQuery);

    List<RetrievedChunk> merged = new ArrayList<>();
    if (sessionId != null && !sessionId.isBlank()) {
      merged.addAll(vectorStore.searchSessionCv(cleanedQuery, queryVec, sessionId.trim(), safeTopK, safeMinScore, Set.of()));
    }
    merged.addAll(vectorStore.searchKnowledgeBase(cleanedQuery, queryVec, "all", safeTopK, safeMinScore, Set.of()));

    if (merged.isEmpty()) {
      return RagContextResult.empty();
    }

    merged.sort(Comparator.comparingDouble(RetrievedChunk::finalScore).reversed());
    List<RetrievedChunk> selected = merged.size() > safeTopK
        ? new ArrayList<>(merged.subList(0, safeTopK))
        : merged;

    return buildQuickChatPromptBlock(selected, safeMaxChars);
  }

  private RagContextResult buildQuickChatPromptBlock(List<RetrievedChunk> selected, int maxChars) {
    String header = "Tài liệu tham khảo liên quan từ kho tri thức (chỉ dùng nếu thực sự trả lời đúng câu hỏi của người dùng; nếu không liên quan thì bỏ qua hoàn toàn, không đọc vẹt hay nhắc đến tài liệu):\n";
    int bodyBudget = Math.max(160, maxChars - header.length());

    StringBuilder body = new StringBuilder();
    boolean usedCv = false;
    boolean usedKb = false;
    List<RetrievedChunk> kept = new ArrayList<>();

    for (RetrievedChunk hit : selected) {
      boolean isCv = RagModels.SOURCE_CV_JD.equals(hit.chunk().sourceType());
      String title = hit.chunk().title() != null ? hit.chunk().title().trim() : "";
      String content = hit.chunk().content() != null
          ? hit.chunk().content().replaceAll("\\s+", " ").trim()
          : "";
      if (content.isEmpty()) {
        continue;
      }

      String prefix = isCv ? "- [CV] " : "- ";
      String line = title.isEmpty()
          ? prefix + content + "\n"
          : prefix + title + ": " + content + "\n";

      if (body.length() + line.length() > bodyBudget) {
        int remain = bodyBudget - body.length();
        if (remain > 80) {
          body.append(line, 0, remain - 4).append("...\n");
          kept.add(hit);
          if (isCv) {
            usedCv = true;
          } else {
            usedKb = true;
          }
        }
        break;
      }

      body.append(line);
      kept.add(hit);
      if (isCv) {
        usedCv = true;
      } else {
        usedKb = true;
      }
    }

    if (kept.isEmpty()) {
      return RagContextResult.empty();
    }

    String badge = usedCv && usedKb
        ? "Có tham khảo tri thức RAG & CV"
        : (usedCv ? "Có tham khảo dữ liệu CV" : "Có tham khảo tri thức RAG");

    String promptBlock = (header + body).trim();
    return new RagContextResult(promptBlock, usedCv, usedKb, badge, kept);
  }

  // =========================================================
  // RETRIEVAL FOR END-OF-SESSION STAR EVALUATION
  // =========================================================

  public String retrieveForEvaluation(String sessionId, String industry, List<AnsweredEntry> entries) {
    if (!properties.isEnabled() || entries == null || entries.isEmpty()) {
      return "";
    }
    ensureKnowledgeBaseReady();

    StringBuilder queryBuilder = new StringBuilder();
    for (AnsweredEntry entry : entries) {
      if (queryBuilder.length() > 700) {
        break;
      }
      queryBuilder.append(entry.question().questionText()).append(' ')
          .append(entry.answerText()).append(' ');
    }

    String query = queryBuilder.toString().trim();
    if (query.isEmpty()) {
      return "";
    }

    String domain = LocalVectorStore.normalizeDomain(industry);
    float[] queryVec = embeddingProvider.embedQuery(query);
    double minScore = effectiveMinScore(queryVec);

    List<RetrievedChunk> cvHits = vectorStore.searchSessionCv(query, queryVec, sessionId, 2, minScore);
    List<RetrievedChunk> kbHits = vectorStore.searchKnowledgeBase(query, queryVec, domain, 2, minScore);

    List<RetrievedChunk> selected = selectBalancedTopChunks(cvHits, kbHits, 3);
    if (selected.isEmpty()) {
      return "";
    }

    StringBuilder sb = new StringBuilder("Reference standards & CV facts (verify technical accuracy and CV consistency):\n");
    int budget = properties.getMaxContextChars();
    for (RetrievedChunk hit : selected) {
      String tag = RagModels.SOURCE_CV_JD.equals(hit.chunk().sourceType()) ? "[CV] " : "[RUBRIC/KB] ";
      String line = "- " + tag + hit.chunk().content() + "\n";
      if (sb.length() + line.length() > budget) {
        int remaining = budget - sb.length();
        if (remaining > 80) {
          sb.append(line, 0, remaining - 3).append("...\n");
        }
        break;
      }
      sb.append(line);
    }
    return sb.toString().trim();
  }

  // =========================================================
  // STATUS & DEBUG ENDPOINTS SUPPORT
  // =========================================================

  public RagStatusResponse getStatus() {
    if (properties.isEnabled() && vectorStore.getKnowledgeBaseChunkCount() == 0) {
      ensureKnowledgeBaseReady();
    }
    EmbeddingProvider active = embeddingProvider.resolveActiveProvider();
    return new RagStatusResponse(
        properties.isEnabled(),
        active.providerId(),
        vectorStore.getKnowledgeBaseChunkCount(),
        vectorStore.getActiveSessionChunkCount(),
        active.modelName());
  }

  public RagDebugResponse debugRetrieve(RagDebugRequest req) {
    ensureKnowledgeBaseReady();
    String query = req != null && req.query() != null ? req.query().trim() : "";
    if (query.isEmpty()) {
      throw new IllegalArgumentException("Tham số query không được để trống.");
    }

    int topK = (req.topK() != null && req.topK() > 0) ? Math.min(req.topK(), 10) : Math.max(3, properties.getTopK());
    String domain = LocalVectorStore.normalizeDomain(req.domain());
    EmbeddingProvider active = embeddingProvider.resolveActiveProvider();
    float[] queryVec = active.embedQuery(query);
    double minScore = effectiveMinScore(queryVec);

    List<RetrievedChunk> merged = new ArrayList<>();
    if (req.sessionId() != null && !req.sessionId().isBlank()) {
      merged.addAll(vectorStore.searchSessionCv(query, queryVec, req.sessionId().trim(), topK, minScore));
    }
    merged.addAll(vectorStore.searchKnowledgeBase(query, queryVec, domain, topK, minScore));
    merged.sort(Comparator.comparingDouble(RetrievedChunk::finalScore).reversed());

    if (merged.size() > topK) {
      merged = new ArrayList<>(merged.subList(0, topK));
    }

    List<RagDebugItem> items = merged.stream()
        .map(h -> new RagDebugItem(
            h.chunk().id(),
            h.chunk().sourceType(),
            h.chunk().domain(),
            h.chunk().title(),
            h.chunk().content(),
            h.finalScore(),
            h.cosineScore(),
            h.keywordScore()))
        .toList();

    return new RagDebugResponse(active.providerId(), query, items.size(), items);
  }

  // =========================================================
  // HELPERS
  // =========================================================

  private double effectiveMinScore(float[] queryVec) {
    // Ở chế độ vector (ONNX/Ollama), giữ nguyên ngưỡng rag.min-score (0.45).
    // Ở chế độ keyword-only, ngưỡng giảm nhẹ xuống tối đa 0.28 để vẫn bắt được từ khóa ngắn khi không có vector.
    if (queryVec != null && queryVec.length > 0) {
      return properties.getMinScore();
    }
    return Math.min(properties.getMinScore(), 0.28);
  }

  private List<RetrievedChunk> selectBalancedTopChunks(
      List<RetrievedChunk> cvHits,
      List<RetrievedChunk> kbHits,
      int maxTotal) {

    List<RetrievedChunk> selected = new ArrayList<>();
    int limit = Math.max(1, Math.min(maxTotal, 3));

    // Nếu có cả CV và KB, ưu tiên ít nhất 1 đoạn CV điểm cao nhất + 1 đoạn KB điểm cao nhất
    if (!cvHits.isEmpty() && !kbHits.isEmpty() && limit >= 2) {
      selected.add(cvHits.get(0));
      selected.add(kbHits.get(0));

      List<RetrievedChunk> extras = new ArrayList<>();
      if (cvHits.size() > 1) extras.add(cvHits.get(1));
      if (kbHits.size() > 1) extras.add(kbHits.get(1));
      extras.sort(Comparator.comparingDouble(RetrievedChunk::finalScore).reversed());

      for (RetrievedChunk extra : extras) {
        if (selected.size() >= limit) break;
        selected.add(extra);
      }
      return selected;
    }

    List<RetrievedChunk> all = new ArrayList<>();
    all.addAll(cvHits);
    all.addAll(kbHits);
    all.sort(Comparator.comparingDouble(RetrievedChunk::finalScore).reversed());
    return all.size() > limit ? new ArrayList<>(all.subList(0, limit)) : all;
  }

  private RagContextResult buildAntiParrotPromptBlock(List<RetrievedChunk> selected, int maxChars, boolean isFollowUp) {
    String header = "Ngữ cảnh tham khảo nội bộ (TUYỆT ĐỐI KHÔNG đọc nguyên văn, KHÔNG giảng bài, KHÔNG tiết lộ nguồn):\n";
    String footer = isFollowUp
        ? "Nhiệm vụ lượt này: Đối chiếu câu trả lời vừa rồi của ứng viên với ngữ cảnh trên. "
            + "Đặt ĐÚNG 1 câu hỏi xoáy ngắn (tối đa 2-3 câu, văn nói tự nhiên, đúng ngôn ngữ và tính cách phiên phỏng vấn)."
        : "Lưu ý: Ngữ cảnh trên chỉ để tham khảo nền cho CÂU HỎI MỚI. KHÔNG hỏi xoáy lại chủ đề cũ.";

    int bodyBudget = Math.max(200, maxChars - header.length() - footer.length() - 10);
    StringBuilder body = new StringBuilder();
    boolean usedCv = false;
    boolean usedKb = false;
    List<RetrievedChunk> kept = new ArrayList<>();

    for (RetrievedChunk hit : selected) {
      boolean isCv = RagModels.SOURCE_CV_JD.equals(hit.chunk().sourceType());
      String prefix = isCv ? "- [CV] " : "- [KIẾN THỨC] ";
      String content = hit.chunk().content().replaceAll("\\s+", " ").trim();
      String line = prefix + content + "\n";

      if (body.length() + line.length() > bodyBudget) {
        int remain = bodyBudget - body.length();
        if (remain > 90) {
          body.append(line, 0, remain - 4).append("...\n");
          kept.add(hit);
          if (isCv) usedCv = true;
          else usedKb = true;
        }
        break;
      }

      body.append(line);
      kept.add(hit);
      if (isCv) usedCv = true;
      else usedKb = true;
    }

    if (kept.isEmpty()) {
      return RagContextResult.empty();
    }

    String badge;
    if (usedCv && usedKb) {
      badge = "Đối chiếu CV & Tri thức ngành";
    } else if (usedCv) {
      badge = "Đối chiếu chi tiết CV";
    } else {
      badge = "Đối chiếu Tri thức ngành";
    }

    String promptBlock = header + body + footer;
    return new RagContextResult(promptBlock, usedCv, usedKb, badge, kept);
  }

  private String sha256Hex(String input) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(hash);
    } catch (NoSuchAlgorithmException e) {
      return Integer.toHexString(input.hashCode());
    }
  }
}
