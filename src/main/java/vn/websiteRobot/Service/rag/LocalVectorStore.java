package vn.websiteRobot.Service.rag;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.ObjectMapper;

import vn.websiteRobot.Service.rag.RagModels.RagChunk;
import vn.websiteRobot.Service.rag.RagModels.RetrievedChunk;

/**
 * Vector Store thuần Java siêu nhẹ (~0 MB dịch vụ nền):
 * - Lưu vector float[] đã chuẩn hóa L2, tính Cosine Similarity trực tiếp bằng tích vô hướng.
 * - Hybrid Scoring: finalScore = 0.75 * cosineScore + 0.25 * keywordOverlapScore
 *   (hoặc keyword-only khi chưa có vector embedding).
 * - Lưu bền kho tri thức tĩnh (KNOWLEDGE_BASE) xuống data/rag-store/ kèm hash SHA-256.
 * - Kho CV_JD lưu trong RAM theo sessionId, tự dọn sau TTL 2 giờ.
 */
@Service
public class LocalVectorStore {

  private static final Logger log = LoggerFactory.getLogger(LocalVectorStore.class);
  private static final long SESSION_TTL_MS = 2 * 60 * 60 * 1000L; // 2 giờ
  private static final int MAX_SESSION_BUCKETS = 200;
  private static final Pattern TOKEN_PATTERN = Pattern.compile("[\\p{L}\\p{N}][\\p{L}\\p{N}+#._-]*");

  private static final Set<String> STOP_WORDS = Set.of(
      "là", "và", "của", "các", "cho", "với", "trong", "được", "một", "những", "này", "khi",
      "có", "không", "tôi", "bạn", "em", "anh", "chị", "đã", "đang", "sẽ", "về", "hay", "hoặc",
      "từ", "theo", "như", "rất", "nên", "thì", "mà", "cũng", "để", "nào", "sao", "gì", "ra",
      "the", "and", "for", "with", "that", "this", "from", "have", "your", "you", "are", "was",
      "were", "about", "what", "how", "did", "can", "could", "would", "into", "our", "they");

  public record PersistedKbIndex(
      String contentHash,
      String providerId,
      String modelName,
      List<RagChunk> chunks) {
  }

  private static final class SessionBucket {
    final List<RagChunk> chunks;
    volatile long lastAccessedAt;

    SessionBucket(List<RagChunk> chunks) {
      this.chunks = List.copyOf(chunks);
      this.lastAccessedAt = System.currentTimeMillis();
    }
  }

  private final Path storeDir;
  private final ObjectMapper objectMapper;
  private final CopyOnWriteArrayList<RagChunk> kbChunks = new CopyOnWriteArrayList<>();
  private final ConcurrentHashMap<String, SessionBucket> sessionStores = new ConcurrentHashMap<>();

  public LocalVectorStore(RagProperties properties, ObjectMapper objectMapper) {
    this.storeDir = Path.of(properties.getStoreDir());
    this.objectMapper = objectMapper;
  }

  // =========================================================
  // KNOWLEDGE_BASE PERSISTENCE & INDEXING
  // =========================================================

  public boolean tryLoadKbFromDisk(String expectedHash, String providerId, String modelName) {
    Path indexPath = storeDir.resolve("kb-index.json");
    if (!Files.isRegularFile(indexPath)) {
      return false;
    }
    try {
      PersistedKbIndex persisted = objectMapper.readValue(indexPath.toFile(), PersistedKbIndex.class);
      if (persisted == null || persisted.chunks() == null || persisted.chunks().isEmpty()) {
        return false;
      }
      boolean sameHash = expectedHash.equals(persisted.contentHash());
      boolean sameProvider = providerId.equals(persisted.providerId());
      boolean sameModel = modelName.equals(persisted.modelName());
      if (!sameHash || !sameProvider || !sameModel) {
        return false;
      }

      kbChunks.clear();
      kbChunks.addAll(persisted.chunks());
      log.info("Đã nạp {} đoạn tri thức RAG từ đĩa ({}, provider={}).",
          kbChunks.size(), indexPath.toAbsolutePath(), providerId);
      return true;
    } catch (Exception e) {
      log.warn("Không thể đọc cache vector từ đĩa, sẽ tạo lại chỉ mục: {}", e.getMessage());
      return false;
    }
  }

  public void replaceKnowledgeBase(
      List<RagChunk> chunks,
      String contentHash,
      String providerId,
      String modelName) {

    kbChunks.clear();
    if (chunks != null) {
      kbChunks.addAll(chunks);
    }

    try {
      Files.createDirectories(storeDir);
      Path indexPath = storeDir.resolve("kb-index.json");
      PersistedKbIndex snapshot = new PersistedKbIndex(contentHash, providerId, modelName, List.copyOf(kbChunks));
      objectMapper.writeValue(indexPath.toFile(), snapshot);
    } catch (IOException e) {
      log.warn("Không thể lưu cache vector xuống '{}': {}", storeDir, e.getMessage());
    }
  }

  public int getKnowledgeBaseChunkCount() {
    return kbChunks.size();
  }

  // =========================================================
  // DYNAMIC CV_JD SESSION STORE (WITH TTL CLEANUP)
  // =========================================================

  public void replaceSessionChunks(String sessionId, List<RagChunk> chunks) {
    evictExpiredSessions();
    if (sessionId == null || sessionId.isBlank()) {
      return;
    }
    if (chunks == null || chunks.isEmpty()) {
      sessionStores.remove(sessionId);
      return;
    }
    sessionStores.put(sessionId, new SessionBucket(chunks));
  }

  public boolean migrateSessionChunks(String fromSessionId, String toSessionId) {
    evictExpiredSessions();
    if (fromSessionId == null || fromSessionId.isBlank()
        || toSessionId == null || toSessionId.isBlank()
        || fromSessionId.equals(toSessionId)) {
      return hasSessionChunks(toSessionId);
    }

    SessionBucket source = sessionStores.get(fromSessionId);
    if (source == null || source.chunks.isEmpty()) {
      return false;
    }

    List<RagChunk> rebound = new ArrayList<>(source.chunks.size());
    for (RagChunk c : source.chunks) {
      rebound.add(new RagChunk(
          c.id().replace(fromSessionId, toSessionId),
          c.sourceType(),
          c.domain(),
          c.language(),
          toSessionId,
          c.title(),
          c.content(),
          c.embedding()));
    }
    sessionStores.put(toSessionId, new SessionBucket(rebound));
    return true;
  }

  public void clearSession(String sessionId) {
    if (sessionId != null && !sessionId.isBlank()) {
      sessionStores.remove(sessionId);
    }
  }

  public boolean hasSessionChunks(String sessionId) {
    if (sessionId == null || sessionId.isBlank()) {
      return false;
    }
    SessionBucket bucket = sessionStores.get(sessionId);
    if (bucket != null) {
      bucket.lastAccessedAt = System.currentTimeMillis();
      return !bucket.chunks.isEmpty();
    }
    return false;
  }

  public int getActiveSessionChunkCount() {
    evictExpiredSessions();
    return sessionStores.values().stream()
        .mapToInt(b -> b.chunks.size())
        .sum();
  }

  public void evictExpiredSessions() {
    long cutoff = System.currentTimeMillis() - SESSION_TTL_MS;
    sessionStores.entrySet().removeIf(e -> e.getValue().lastAccessedAt < cutoff);
    if (sessionStores.size() > MAX_SESSION_BUCKETS) {
      sessionStores.entrySet().stream()
          .sorted(Comparator.comparingLong(e -> e.getValue().lastAccessedAt))
          .limit(sessionStores.size() - MAX_SESSION_BUCKETS)
          .map(Map.Entry::getKey)
          .toList()
          .forEach(sessionStores::remove);
    }
  }

  // =========================================================
  // HYBRID SEARCH (0.75 * COSINE + 0.25 * KEYWORD OVERLAP)
  // =========================================================

  public List<RetrievedChunk> searchKnowledgeBase(
      String query,
      float[] queryEmbedding,
      String domain,
      int topK,
      double minScore) {
    return searchKnowledgeBase(query, queryEmbedding, domain, topK, minScore, Set.of());
  }

  public List<RetrievedChunk> searchKnowledgeBase(
      String query,
      float[] queryEmbedding,
      String domain,
      int topK,
      double minScore,
      Set<String> excludedChunkIds) {

    String normDomain = normalizeDomain(domain);
    List<RagChunk> candidates = new ArrayList<>();
    for (RagChunk chunk : kbChunks) {
      if (!RagModels.SOURCE_KNOWLEDGE_BASE.equals(chunk.sourceType())) {
        continue;
      }
      if ("all".equals(normDomain)
          || normDomain.equals(chunk.domain())
          || "general".equals(chunk.domain())) {
        candidates.add(chunk);
      }
    }
    return scoreAndRank(candidates, query, queryEmbedding, normDomain, topK, minScore, excludedChunkIds);
  }

  public List<RetrievedChunk> searchSessionCv(
      String query,
      float[] queryEmbedding,
      String sessionId,
      int topK,
      double minScore) {
    return searchSessionCv(query, queryEmbedding, sessionId, topK, minScore, Set.of());
  }

  public List<RetrievedChunk> searchSessionCv(
      String query,
      float[] queryEmbedding,
      String sessionId,
      int topK,
      double minScore,
      Set<String> excludedChunkIds) {

    evictExpiredSessions();
    if (sessionId == null || sessionId.isBlank()) {
      return List.of();
    }

    SessionBucket bucket = sessionStores.get(sessionId);
    if (bucket == null || bucket.chunks.isEmpty()) {
      return List.of();
    }
    bucket.lastAccessedAt = System.currentTimeMillis();

    List<RagChunk> candidates = new ArrayList<>();
    for (RagChunk chunk : bucket.chunks) {
      if (RagModels.SOURCE_CV_JD.equals(chunk.sourceType())
          && sessionId.equals(chunk.sessionId())) {
        candidates.add(chunk);
      }
    }
    return scoreAndRank(candidates, query, queryEmbedding, null, topK, minScore, excludedChunkIds);
  }

  private List<RetrievedChunk> scoreAndRank(
      List<RagChunk> candidates,
      String query,
      float[] queryEmbedding,
      String preferredDomain,
      int topK,
      double minScore,
      Set<String> excludedChunkIds) {

    if (candidates.isEmpty() || query == null || query.isBlank() || topK <= 0) {
      return List.of();
    }

    Set<String> excluded = excludedChunkIds == null ? Set.of() : excludedChunkIds;
    Set<String> queryTokens = extractTokens(query);
    Map<String, Double> idfMap = computeIdf(candidates);
    boolean hasQueryVec = queryEmbedding != null && queryEmbedding.length > 0;

    List<RetrievedChunk> freshScored = new ArrayList<>(candidates.size());
    List<RetrievedChunk> penalizedExcluded = new ArrayList<>();

    for (RagChunk chunk : candidates) {
      boolean useVector = hasQueryVec
          && chunk.embedding() != null
          && chunk.embedding().length == queryEmbedding.length;

      double cosineScore = useVector
          ? Math.max(0.0, Math.min(1.0, EmbeddingProvider.dotProduct(queryEmbedding, chunk.embedding())))
          : 0.0;

      double keywordScore = computeKeywordOverlapScore(queryTokens, chunk, idfMap);

      double finalScore = useVector
          ? (0.75 * cosineScore + 0.25 * keywordScore)
          : keywordScore;

      // Ưu tiên nhẹ đúng domain chuyên ngành hơn tài liệu "general" nếu điểm ngang nhau
      if (preferredDomain != null && !"general".equals(preferredDomain) && preferredDomain.equals(chunk.domain())) {
        finalScore = Math.min(1.0, finalScore + 0.03);
      }

      if (excluded.contains(chunk.id())) {
        // Loại trừ hoặc giảm mạnh trọng số (×0.35) nếu kho quá nhỏ để không lặp lại đoạn kiến thức liên tiếp
        double downweighted = round4(finalScore * 0.35);
        if (downweighted >= minScore) {
          penalizedExcluded.add(new RetrievedChunk(
              chunk,
              downweighted,
              round4(cosineScore),
              round4(keywordScore)));
        }
        continue;
      }

      if (finalScore >= minScore) {
        freshScored.add(new RetrievedChunk(
            chunk,
            round4(finalScore),
            round4(cosineScore),
            round4(keywordScore)));
      }
    }

    freshScored.sort(Comparator.comparingDouble(RetrievedChunk::finalScore).reversed());
    if (!freshScored.isEmpty()) {
      return freshScored.size() > topK ? new ArrayList<>(freshScored.subList(0, topK)) : freshScored;
    }

    // Chỉ dùng chunk bị giảm trọng số khi toàn bộ kho đều đã dùng và điểm sau phạt vẫn đạt ngưỡng
    penalizedExcluded.sort(Comparator.comparingDouble(RetrievedChunk::finalScore).reversed());
    return penalizedExcluded.size() > topK ? new ArrayList<>(penalizedExcluded.subList(0, topK)) : penalizedExcluded;
  }

  private Map<String, Double> computeIdf(List<RagChunk> docs) {
    Map<String, Integer> docFreq = new HashMap<>();
    int totalDocs = Math.max(1, docs.size());
    for (RagChunk doc : docs) {
      Set<String> uniqueTokens = extractTokens(doc.title() + " " + doc.content());
      for (String token : uniqueTokens) {
        docFreq.merge(token, 1, Integer::sum);
      }
    }
    Map<String, Double> idf = new HashMap<>(docFreq.size());
    for (Map.Entry<String, Integer> entry : docFreq.entrySet()) {
      double val = Math.log(1.0 + ((totalDocs - entry.getValue() + 0.5) / (entry.getValue() + 0.5))) + 1.0;
      idf.put(entry.getKey(), val);
    }
    return idf;
  }

  private double computeKeywordOverlapScore(
      Set<String> queryTokens,
      RagChunk chunk,
      Map<String, Double> idfMap) {

    if (queryTokens.isEmpty()) {
      return 0.0;
    }

    String titleAndBody = (chunk.title() != null ? chunk.title() + " " : "") + chunk.content();
    Set<String> docTokens = extractTokens(titleAndBody);
    Set<String> titleTokens = extractTokens(chunk.title());

    if (docTokens.isEmpty()) {
      return 0.0;
    }

    double matchedWeight = 0.0;
    double totalQueryWeight = 0.0;
    int hitCount = 0;

    for (String qTok : queryTokens) {
      double w = idfMap.getOrDefault(qTok, 1.4);
      // Từ khóa công nghệ / viết tắt / tên riêng (có số, dấu chấm hoặc viết dài) có trọng số cao hơn
      if (isTechOrProperToken(qTok)) {
        w *= 1.35;
      }
      totalQueryWeight += w;

      if (docTokens.contains(qTok)) {
        hitCount++;
        double boost = titleTokens.contains(qTok) ? 1.25 : 1.0;
        matchedWeight += w * boost;
      }
    }

    if (hitCount == 0 || totalQueryWeight <= 0.0) {
      return 0.0;
    }

    // Kết hợp tỷ lệ bao phủ truy vấn và độ đặc hiệu (BM25-style saturation) để query dài vẫn đạt điểm sát thực tế
    double coverage = Math.min(1.0, matchedWeight / totalQueryWeight);
    double hitSaturation = Math.min(1.0, (hitCount * 1.4) / (hitCount + 2.0));
    return Math.min(1.0, 0.55 * coverage + 0.45 * hitSaturation);
  }

  private Set<String> extractTokens(String text) {
    Set<String> tokens = new HashSet<>();
    if (text == null || text.isBlank()) {
      return tokens;
    }

    String lower = text.toLowerCase(Locale.ROOT);
    addTokensFrom(lower, tokens);

    // Thêm dạng bỏ dấu tiếng Việt để khớp kể cả khi OCR/CV thiếu dấu
    String ascii = stripVietnameseAccents(lower);
    if (!ascii.equals(lower)) {
      addTokensFrom(ascii, tokens);
    }
    return tokens;
  }

  private void addTokensFrom(String text, Set<String> out) {
    Matcher m = TOKEN_PATTERN.matcher(text);
    while (m.find()) {
      String tok = m.group();
      if (tok.length() < 2 || STOP_WORDS.contains(tok)) {
        continue;
      }
      out.add(tok);
    }
  }

  private boolean isTechOrProperToken(String token) {
    for (int i = 0; i < token.length(); i++) {
      char c = token.charAt(i);
      if (c == '.' || c == '+' || c == '#' || c == '-' || Character.isDigit(c)) {
        return true;
      }
    }
    return token.length() >= 5;
  }

  private String stripVietnameseAccents(String input) {
    String replaced = input.replace('đ', 'd').replace('Đ', 'D');
    String normalized = Normalizer.normalize(replaced, Normalizer.Form.NFD);
    return normalized.replaceAll("\\p{InCombiningDiacriticalMarks}+", "");
  }

  public static String normalizeDomain(String domain) {
    if (domain == null || domain.isBlank()) {
      return "general";
    }
    return switch (domain.trim().toLowerCase(Locale.ROOT)) {
      case "it", "tech", "software", "backend", "web" -> "it";
      case "marketing", "sales", "business" -> "marketing";
      case "admin", "admin_cs", "cskh", "office" -> "admin";
      case "all" -> "all";
      default -> "general";
    };
  }

  private double round4(double val) {
    return Math.round(val * 10000.0) / 10000.0;
  }
}
