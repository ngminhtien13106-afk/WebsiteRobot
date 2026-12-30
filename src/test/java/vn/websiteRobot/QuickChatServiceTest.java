package vn.websiteRobot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fasterxml.jackson.databind.ObjectMapper;

import vn.websiteRobot.Domain.ChatHistory;
import vn.websiteRobot.Service.QuickChatService;
import vn.websiteRobot.Service.QuickChatService.QuickChatResult;
import vn.websiteRobot.Service.rag.KeywordOnlyEmbeddingProvider;
import vn.websiteRobot.Service.rag.LocalVectorStore;
import vn.websiteRobot.Service.rag.OllamaEmbeddingProvider;
import vn.websiteRobot.Service.rag.OnnxE5EmbeddingProvider;
import vn.websiteRobot.Service.rag.RagProperties;
import vn.websiteRobot.Service.rag.RagService;
import vn.websiteRobot.Service.rag.RoutingEmbeddingProvider;
import vn.websiteRobot.Service.rag.TextChunker;

class QuickChatServiceTest {

  private static final class StubQuickChatService extends QuickChatService {
    private final String scriptedReply;
    private final RuntimeException failureToThrow;
    final List<Map<String, Object>> capturedPayloads = new ArrayList<>();

    StubQuickChatService(String configuredModel, RagService ragService, String scriptedReply) {
      this(configuredModel, ragService, scriptedReply, null);
    }

    StubQuickChatService(String configuredModel, RagService ragService, RuntimeException failureToThrow) {
      this(configuredModel, ragService, null, failureToThrow);
    }

    private StubQuickChatService(
        String configuredModel,
        RagService ragService,
        String scriptedReply,
        RuntimeException failureToThrow) {
      super("http://localhost:11434", configuredModel, new ObjectMapper(), ragService);
      this.scriptedReply = scriptedReply;
      this.failureToThrow = failureToThrow;
    }

    @Override
    protected String callOllama(Map<String, Object> payload) {
      capturedPayloads.add(payload);
      if (failureToThrow != null) {
        throw failureToThrow;
      }
      return scriptedReply;
    }
  }

  private RagService createRealLocalRagService(Path tempDir) {
    RagProperties props = new RagProperties(
        true,
        "keyword-only",
        "paraphrase-multilingual",
        "30s",
        tempDir.resolve("missing-onnx").toString(),
        tempDir.resolve("rag-store").toString(),
        2,
        0.45,
        1100);
    ObjectMapper mapper = new ObjectMapper();
    OnnxE5EmbeddingProvider onnx = new OnnxE5EmbeddingProvider(props);
    OllamaEmbeddingProvider ollamaDown = new OllamaEmbeddingProvider("http://127.0.0.1:19999", props, mapper);
    KeywordOnlyEmbeddingProvider keyword = new KeywordOnlyEmbeddingProvider();
    RoutingEmbeddingProvider router = new RoutingEmbeddingProvider(props, onnx, ollamaDown, keyword);
    LocalVectorStore store = new LocalVectorStore(props, mapper);
    RagService ragService = new RagService(props, router, new TextChunker(), store);
    ragService.indexKnowledgeBaseNow();
    return ragService;
  }

  private ChatHistory turn(String question, String answer) {
    ChatHistory h = new ChatHistory();
    h.setQuestion(question);
    h.setAnswer(answer);
    return h;
  }

  @SuppressWarnings("unchecked")
  private String extractSystemPrompt(Map<String, Object> payload) {
    List<Map<String, String>> messages = (List<Map<String, String>>) payload.get("messages");
    return messages.get(0).get("content");
  }

  @Test
  void greetingSkipsRagAndUsesQwen3FreeChatOptionsAndStripsThink(@TempDir Path tempDir) {
    RagService ragService = createRealLocalRagService(tempDir);
    StubQuickChatService service = new StubQuickChatService(
        "interview-bot", // phải tự ép về qwen3:1.7b, tuyệt đối không gọi interview-bot
        ragService,
        "<think>suy luận nội bộ không được hiển thị</think>Xin chào bạn! Mình là LingoPrep, trợ lý trò chuyện đa ngôn ngữ của bạn. Hôm nay bạn muốn trao đổi về chủ đề gì?");

    QuickChatResult result = service.chat("xin chào bạn tên là gì", "Vietnamese", List.of());

    assertFalse(result.error());
    assertFalse(result.ragUsed(), "Câu chào hỏi ngắn không được kích hoạt RAG lạc đề");
    assertTrue(result.ragSources().isEmpty());
    assertFalse(result.answer().contains("<think>"), "Phải lọc sạch thẻ <think>");
    assertTrue(result.answer().contains("LingoPrep"));
    assertFalse(result.answer().contains("Tôi ghi nhận hướng làm của bạn"));
    assertFalse(result.answer().contains("Rõ rồi. Khi phải cân nhắc"));

    Map<String, Object> payload = service.capturedPayloads.get(0);
    assertEquals("qwen3:1.7b", payload.get("model"), "Phải gọi trực tiếp qwen3:1.7b");
    assertNotEquals("interview-bot", payload.get("model"));
    assertEquals(Boolean.FALSE, payload.get("think"));
    assertEquals(Boolean.FALSE, payload.get("stream"));

    @SuppressWarnings("unchecked")
    Map<String, Object> options = (Map<String, Object>) payload.get("options");
    assertEquals(0.6, ((Number) options.get("temperature")).doubleValue(), 1e-6);
    assertEquals(0.9, ((Number) options.get("top_p")).doubleValue(), 1e-6);
    assertEquals(1.15, ((Number) options.get("repeat_penalty")).doubleValue(), 1e-6);
    assertEquals(2048, ((Number) options.get("num_ctx")).intValue());
    assertEquals(320, ((Number) options.get("num_predict")).intValue());

    String sysPrompt = extractSystemPrompt(payload);
    assertTrue(sysPrompt.startsWith("/no_think"), "System prompt phải bắt đầu bằng /no_think");
    assertFalse(sysPrompt.contains("Tài liệu tham khảo liên quan từ kho tri thức"),
        "Câu chào hỏi không được bơm ngữ cảnh RAG vào system prompt");
  }

  @Test
  void technicalAndStarQuestionsRetrieveRelevantRagContextWithinBudget(@TempDir Path tempDir) {
    RagService ragService = createRealLocalRagService(tempDir);
    ragService.indexCvForSession(
        "chat-sess-1",
        "Dự án ClinicBook sử dụng Java Spring Boot, MySQL composite index và Redis distributed lock chống double-booking.",
        "cv-backend.txt",
        "IT");

    StubQuickChatService service = new StubQuickChatService(
        "qwen3:1.7b",
        ragService,
        "Trong Spring Boot và Hibernate, lỗi N+1 xảy ra khi truy vấn danh sách cha rồi gọi thêm nhiều truy vấn lazy cho các phần tử con. Bạn có thể xử lý bằng JOIN FETCH hoặc EntityGraph kết hợp kiểm tra bằng EXPLAIN.");

    // 1. Câu hỏi chuyên môn Java Spring Boot + N+1 + SQL Index
    QuickChatResult javaResult = service.chat(
        "Giải thích lỗi N+1 query trong Java Spring Boot và cách dùng composite index MySQL",
        "Vietnamese",
        List.of(),
        "chat-sess-1");

    assertFalse(javaResult.error());
    assertTrue(javaResult.ragUsed(), "Câu hỏi chuyên môn Java Spring Boot phải kích hoạt RAG");
    assertFalse(javaResult.ragSources().isEmpty());
    assertTrue(javaResult.ragSources().size() <= 2, "Top-K RAG cho /chat tối đa 2 nguồn");

    String javaSysPrompt = extractSystemPrompt(service.capturedPayloads.get(0));
    int ragIdx = javaSysPrompt.indexOf("Tài liệu tham khảo liên quan từ kho tri thức");
    assertTrue(ragIdx > 0, "System prompt phải chứa khối tài liệu tham khảo RAG");
    String injectedRagBlock = javaSysPrompt.substring(ragIdx);
    assertTrue(injectedRagBlock.length() <= 900,
        "Ngữ cảnh RAG bơm vào prompt phải <= 900 ký tự, thực tế: " + injectedRagBlock.length());

    // 2. Câu hỏi REST API idempotent
    QuickChatResult restResult = service.chat(
        "REST API design và tính idempotent của GET PUT DELETE là gì?",
        "Vietnamese",
        List.of());
    assertTrue(restResult.ragUsed(), "Câu hỏi REST API phải truy xuất được tri thức RAG");

    // 3. Câu hỏi khung STAR
    QuickChatResult starResult = service.chat(
        "Khung trả lời STAR (Situation, Task, Action, Result) gồm những phần nào?",
        "Vietnamese",
        List.of());
    assertTrue(starResult.ragUsed(), "Câu hỏi khung STAR phải truy xuất được tri thức RAG");
  }

  @Test
  void responseLanguageSelectionPropagatesCorrectlyToQwen3Prompt(@TempDir Path tempDir) {
    RagService ragService = createRealLocalRagService(tempDir);
    StubQuickChatService service = new StubQuickChatService(
        "qwen3:1.7b",
        ragService,
        "Sample localized response.");

    service.chat("Hello there", "Vietnamese", List.of());
    service.chat("Xin chào", "English", List.of());
    service.chat("Xin chào", "Japanese", List.of());
    service.chat("Xin chào", "Korean", List.of());

    String viSys = extractSystemPrompt(service.capturedPayloads.get(0));
    String enSys = extractSystemPrompt(service.capturedPayloads.get(1));
    String jaSys = extractSystemPrompt(service.capturedPayloads.get(2));
    String koSys = extractSystemPrompt(service.capturedPayloads.get(3));

    assertTrue(viSys.contains("Tiếng Việt"), "Vietnamese prompt phải yêu cầu trả lời bằng Tiếng Việt");
    assertTrue(enSys.contains("natural, clear English"), "English prompt phải yêu cầu trả lời bằng English");
    assertTrue(jaSys.contains("日本語"), "Japanese prompt phải yêu cầu trả lời bằng 日本語");
    assertTrue(koSys.contains("한국어"), "Korean prompt phải yêu cầu trả lời bằng 한국어");
  }

  @Test
  void capsConversationHistoryAtEightRecentMessagesAndHandlesOllamaDownHonestly(@TempDir Path tempDir) {
    RagService ragService = createRealLocalRagService(tempDir);
    StubQuickChatService okService = new StubQuickChatService(
        "qwen3:1.7b",
        ragService,
        "Mình hiểu rồi, mình có thể gợi ý từng bước áp dụng AI vào công việc của bạn.");

    List<ChatHistory> longHistory = new ArrayList<>();
    for (int i = 1; i <= 7; i++) {
      longHistory.add(turn("Câu hỏi số " + i, "Trả lời số " + i));
    }

    okService.chat("Tôi gặp khó khăn khi dùng AI vào công việc hàng ngày", "Vietnamese", longHistory);

    @SuppressWarnings("unchecked")
    List<Map<String, String>> sentMessages =
        (List<Map<String, String>>) okService.capturedPayloads.get(0).get("messages");
    // 1 system + tối đa 8 tin nhắn lịch sử + 1 user hiện tại = 10 messages
    assertEquals(10, sentMessages.size(), "Chỉ được gửi tối đa 8 tin nhắn lịch sử gần nhất");
    assertEquals("Câu hỏi số 4", sentMessages.get(1).get("content"));
    assertEquals("Trả lời số 7", sentMessages.get(8).get("content"));

    // Khi Ollama chưa chạy hoặc mất kết nối -> báo lỗi trung thực đúng ngôn ngữ, KHÔNG fallback phỏng vấn
    StubQuickChatService downService = new StubQuickChatService(
        "qwen3:1.7b",
        ragService,
        new RuntimeException("Connection refused"));

    QuickChatResult viErr = downService.chat("Hôm nay bạn khỏe không?", "Vietnamese", List.of());
    assertTrue(viErr.error());
    assertFalse(viErr.ragUsed());
    assertTrue(viErr.answer().contains("qwen3:1.7b"));
    assertTrue(viErr.answer().contains("Ollama"));
    assertFalse(viErr.answer().contains("Tôi ghi nhận hướng làm của bạn"));

    QuickChatResult enErr = downService.chat("How are you?", "English", List.of());
    assertTrue(enErr.error());
    assertTrue(enErr.answer().contains("Ollama"));
    assertTrue(enErr.answer().contains("qwen3:1.7b"));
  }
}
