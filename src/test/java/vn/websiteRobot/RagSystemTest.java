package vn.websiteRobot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fasterxml.jackson.databind.ObjectMapper;

import vn.websiteRobot.Service.rag.EmbeddingProvider;
import vn.websiteRobot.Service.rag.KeywordOnlyEmbeddingProvider;
import vn.websiteRobot.Service.rag.LocalVectorStore;
import vn.websiteRobot.Service.rag.OllamaEmbeddingProvider;
import vn.websiteRobot.Service.rag.OnnxE5EmbeddingProvider;
import vn.websiteRobot.Service.rag.RagModels.RagChunk;
import vn.websiteRobot.Service.rag.RagModels.RagContextResult;
import vn.websiteRobot.Service.rag.RagModels.RagDebugRequest;
import vn.websiteRobot.Service.rag.RagModels.RagDebugResponse;
import vn.websiteRobot.Service.rag.RagModels.RagStatusResponse;
import vn.websiteRobot.Service.rag.RagModels.RetrievedChunk;
import vn.websiteRobot.Service.rag.RagProperties;
import vn.websiteRobot.Service.rag.RagService;
import vn.websiteRobot.Service.rag.RoutingEmbeddingProvider;
import vn.websiteRobot.Service.rag.TextChunker;
import vn.websiteRobot.Service.rag.TextChunker.ChunkPiece;

class RagSystemTest {

  @Test
  void textChunkerRespectsChunkBoundsAndOverlapWithoutSplittingMidWord() {
    TextChunker chunker = new TextChunker();
    String longSection = """
        # Kiến thức Backend

        ## Tối ưu truy vấn MySQL
        Spring Boot và Hibernate giúp tăng tốc phát triển ứng dụng doanh nghiệp rất nhanh.
        Tuy nhiên, lỗi N+1 query thường xảy ra khi danh sách đối tượng cha truy cập quan hệ lazy trên từng phần tử con.
        Để xử lý triệt để, lập trình viên cần dùng JOIN FETCH hoặc EntityGraph kết hợp phân trang an toàn.
        Ngoài ra, tạo composite index đúng thứ tự leftmost prefix giúp giảm thời gian phản hồi từ 1.2 giây xuống 180ms.
        Luôn kiểm tra kế hoạch thực thi bằng EXPLAIN để tránh full table scan trên bảng hàng triệu bản ghi.
        Khi có nhiều request cập nhật đồng thời, hãy dùng SELECT FOR UPDATE hoặc khóa phân tán Redis có TTL hợp lý.
        """;

    List<ChunkPiece> pieces = chunker.chunkMarkdown(longSection, "Backend");
    assertTrue(pieces.size() >= 2, "Văn bản dài phải được cắt thành ít nhất 2 đoạn");

    for (int i = 0; i < pieces.size(); i++) {
      String content = pieces.get(i).content();
      assertTrue(content.length() <= TextChunker.DEFAULT_MAX_CHARS,
          "Mỗi đoạn không vượt quá 450 ký tự, thực tế: " + content.length());
      if (i < pieces.size() - 1) {
        assertTrue(content.length() >= 250,
            "Các đoạn chính phải đủ độ dài gần 300-450 ký tự, thực tế: " + content.length());
      }
      assertEquals("Tối ưu truy vấn MySQL", pieces.get(i).title());
    }

    // Kiểm tra gối đầu (overlap) giữa đoạn 1 và đoạn 2
    String first = pieces.get(0).content();
    String second = pieces.get(1).content();
    String tailWord = first.substring(first.lastIndexOf(' ') + 1);
    assertTrue(second.contains(tailWord),
        "Đoạn kế tiếp phải gối đầu chứa cụm từ cuối của đoạn trước");
  }

  @Test
  void localVectorStoreSupportsL2HybridScoringDomainFilterAndStrictSessionIsolation(@TempDir Path tempDir) {
    RagProperties props = new RagProperties(
        true, "keyword-only", "paraphrase-multilingual", "30s",
        tempDir.resolve("missing-onnx").toString(),
        tempDir.resolve("store").toString(),
        2, 0.45, 1100);

    LocalVectorStore store = new LocalVectorStore(props, new ObjectMapper());

    // 1. Kiểm tra L2 normalize & dot product
    float[] vecIt = EmbeddingProvider.l2Normalize(new float[] { 3.0f, 4.0f, 0.0f });
    assertEquals(1.0, EmbeddingProvider.dotProduct(vecIt, vecIt), 1e-5);

    float[] vecMkt = EmbeddingProvider.l2Normalize(new float[] { 0.0f, 0.0f, 5.0f });
    assertEquals(0.0, EmbeddingProvider.dotProduct(vecIt, vecMkt), 1e-5);

    // 2. Nạp 2 chunk khác domain vào KNOWLEDGE_BASE
    RagChunk itChunk = new RagChunk(
        "kb-it-1", "KNOWLEDGE_BASE", "it", "all", null,
        "Spring Boot & MySQL Index",
        "Tối ưu truy vấn MySQL bằng composite index và xử lý N+1 query trong Spring Boot.",
        vecIt);
    RagChunk mktChunk = new RagChunk(
        "kb-mkt-1", "KNOWLEDGE_BASE", "marketing", "all", null,
        "ROAS & CAC Marketing",
        "Tối ưu chi phí quảng cáo ROAS và CAC theo từng tầng phễu chuyển đổi.",
        vecMkt);
    store.replaceKnowledgeBase(List.of(itChunk, mktChunk), "hash-1", "onnx", "e5");

    List<RetrievedChunk> itHits = store.searchKnowledgeBase(
        "Spring Boot MySQL composite index", vecIt, "it", 3, 0.45);
    assertEquals(1, itHits.size());
    assertEquals("kb-it-1", itHits.get(0).chunk().id());
    assertTrue(itHits.get(0).finalScore() > 0.75, "Hybrid score phải kết hợp cosine + keyword");

    // Đảm bảo không trả về tri thức marketing khi lọc domain=it
    assertTrue(itHits.stream().noneMatch(h -> "marketing".equals(h.chunk().domain())));

    // 3. Nạp CV của 2 session riêng biệt -> kiểm tra KHÔNG rò rỉ chéo giữa sessionA và sessionB
    RagChunk cvA = new RagChunk(
        "cv-A-1", "CV_JD", "it", "all", "session-A",
        "CV A", "Dự án ClinicBook dùng Spring Boot, MySQL và Redis lock chống đặt trùng lịch.", vecIt);
    RagChunk cvB = new RagChunk(
        "cv-B-1", "CV_JD", "it", "all", "session-B",
        "CV B", "Dự án ShopFlow dùng FastAPI và PostgreSQL đồng bộ tồn kho.", vecIt);

    store.replaceSessionChunks("session-A", List.of(cvA));
    store.replaceSessionChunks("session-B", List.of(cvB));

    List<RetrievedChunk> hitsA = store.searchSessionCv("ClinicBook Spring Boot", vecIt, "session-A", 2, 0.45);
    assertEquals(1, hitsA.size());
    assertEquals("session-A", hitsA.get(0).chunk().sessionId());

    List<RetrievedChunk> crossCheck = store.searchSessionCv("ShopFlow FastAPI", vecIt, "session-A", 2, 0.45);
    assertTrue(crossCheck.stream().noneMatch(h -> h.chunk().content().contains("ShopFlow")),
        "session-A tuyệt đối không được truy xuất CV của session-B");

    // 4. Thay CV mới trên session-A phải xóa sạch chunk cũ
    RagChunk cvANew = new RagChunk(
        "cv-A-new-1", "CV_JD", "it", "all", "session-A",
        "CV A mới", "Dự án PayGate dùng Kafka và Go xử lý giao dịch.", vecIt);
    store.replaceSessionChunks("session-A", List.of(cvANew));

    List<RetrievedChunk> afterReplace = store.searchSessionCv("ClinicBook", vecIt, "session-A", 2, 0.45);
    assertTrue(afterReplace.stream().noneMatch(h -> h.chunk().content().contains("ClinicBook")),
        "Chunk CV cũ phải bị xóa sạch khi thay CV mới");
  }

  @Test
  void ragFallbackWorksCleanlyWithoutOnnxOrOllama(@TempDir Path tempDir) {
    RagProperties props = new RagProperties(
        true, "onnx", "paraphrase-multilingual", "30s",
        tempDir.resolve("non-existent-onnx-dir").toString(),
        tempDir.resolve("rag-store").toString(),
        2, 0.45, 1100);

    ObjectMapper mapper = new ObjectMapper();
    OnnxE5EmbeddingProvider onnx = new OnnxE5EmbeddingProvider(props);
    // Trỏ về cổng không có dịch vụ để mô phỏng Ollama tắt hoàn toàn
    OllamaEmbeddingProvider ollamaDown = new OllamaEmbeddingProvider("http://127.0.0.1:19999", props, mapper);
    KeywordOnlyEmbeddingProvider keyword = new KeywordOnlyEmbeddingProvider();

    RoutingEmbeddingProvider router = new RoutingEmbeddingProvider(props, onnx, ollamaDown, keyword);
    LocalVectorStore store = new LocalVectorStore(props, mapper);
    RagService ragService = new RagService(props, router, new TextChunker(), store);

    ragService.indexKnowledgeBaseNow();

    RagStatusResponse status = ragService.getStatus();
    assertTrue(status.enabled());
    assertEquals("keyword-only", status.activeProvider());
    assertTrue(status.kbChunkCount() >= 10, "Phải lập chỉ mục đầy đủ 4 file tri thức trong rag-knowledge/");

    int cvChunks = ragService.indexCvForSession(
        "sess-fallback-1",
        "Dự án ClinicBook sử dụng Spring Boot, MySQL và Redis để đặt lịch khám, giảm latency từ 1.2s xuống 180ms.",
        "cv-test.txt",
        "IT");
    assertTrue(cvChunks >= 1);

    RagContextResult ctx = ragService.retrieveForInterviewTurn(
        "sess-fallback-1",
        "IT",
        "Trong dự án ClinicBook dùng Spring Boot và MySQL, bạn đã tối ưu truy vấn thế nào?",
        "Tôi dùng composite index MySQL và Redis lock chống trùng lịch.");

    assertTrue(ctx.hasContext());
    assertTrue(ctx.usedCv(), "Phải truy xuất được đoạn CV của đúng phiên");
    assertTrue(ctx.usedKb(), "Phải truy xuất được đoạn tri thức ngành IT");
    assertTrue(ctx.promptBlock().length() <= 1100,
        "Tổng ngữ cảnh RAG bơm vào prompt không vượt quá 1.100 ký tự, thực tế: " + ctx.promptBlock().length());
    assertFalse(ctx.badgeLabel().isBlank());

    RagDebugResponse debug = ragService.debugRetrieve(
        new RagDebugRequest("composite index MySQL ClinicBook", "it", "sess-fallback-1", 3));
    assertTrue(debug.totalMatches() >= 1);
  }
}
