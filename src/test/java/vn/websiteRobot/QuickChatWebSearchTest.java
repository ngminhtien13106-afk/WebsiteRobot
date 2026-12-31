package vn.websiteRobot;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.fasterxml.jackson.databind.ObjectMapper;

import vn.websiteRobot.Config.GlobalExceptionHandler;
import vn.websiteRobot.Controller.user.HomePageController;
import vn.websiteRobot.Controller.user.WebSearchController;
import vn.websiteRobot.Domain.ChatHistory;
import vn.websiteRobot.Service.ChatHistoryService;
import vn.websiteRobot.Service.ConversationService;
import vn.websiteRobot.Service.QuickChatService;
import vn.websiteRobot.Service.QuickChatService.QuickChatResult;
import vn.websiteRobot.Service.WebSearchService;
import vn.websiteRobot.Service.rag.KeywordOnlyEmbeddingProvider;
import vn.websiteRobot.Service.rag.LocalVectorStore;
import vn.websiteRobot.Service.rag.OllamaEmbeddingProvider;
import vn.websiteRobot.Service.rag.OnnxE5EmbeddingProvider;
import vn.websiteRobot.Service.rag.RagProperties;
import vn.websiteRobot.Service.rag.RagService;
import vn.websiteRobot.Service.rag.RoutingEmbeddingProvider;
import vn.websiteRobot.Service.rag.TextChunker;

class QuickChatWebSearchTest {

  private final ObjectMapper objectMapper = new ObjectMapper();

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
    OnnxE5EmbeddingProvider onnx = new OnnxE5EmbeddingProvider(props);
    OllamaEmbeddingProvider ollamaDown = new OllamaEmbeddingProvider("http://127.0.0.1:19999", props, objectMapper);
    KeywordOnlyEmbeddingProvider keyword = new KeywordOnlyEmbeddingProvider();
    RoutingEmbeddingProvider router = new RoutingEmbeddingProvider(props, onnx, ollamaDown, keyword);
    LocalVectorStore store = new LocalVectorStore(props, objectMapper);
    RagService ragService = new RagService(props, router, new TextChunker(), store);
    ragService.indexKnowledgeBaseNow();
    return ragService;
  }

  private WebSearchService createStubWebSearch(AtomicInteger callCounter, boolean failNetwork) {
    return new WebSearchService(true, "auto", "", 3, 650, 2500, objectMapper) {
      @Override
      protected String fetchDuckDuckGoHtml(String query) throws IOException {
        callCounter.incrementAndGet();
        if (failNetwork) {
          throw new IOException("Simulated network timeout");
        }
        return """
            <div class="result">
              <a class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fopenjdk.org%2Fprojects%2Fjdk%2F25%2F">OpenJDK 25 LTS</a>
              <div class="result__snippet">Java 25 là bản LTS phát hành tháng 9 năm 2025 với nhiều cải tiến hiệu năng.</div>
            </div>
            <div class="result">
              <a class="result__a" href="https://www.oracle.com/java/technologies/java-se-support-roadmap.html">Oracle Java SE Roadmap</a>
              <div class="result__snippet">Java 21 và Java 25 là các bản LTS được hỗ trợ dài hạn.</div>
            </div>
            """;
      }
    };
  }

  private static final class CapturingQuickChatService extends QuickChatService {
    private final String scriptedReply;
    final List<Map<String, Object>> capturedPayloads = new ArrayList<>();

    CapturingQuickChatService(RagService ragService, WebSearchService webSearchService, String scriptedReply) {
      super("http://localhost:11434", "qwen3:1.7b", new ObjectMapper(), ragService, webSearchService);
      this.scriptedReply = scriptedReply;
    }

    @Override
    protected String callOllama(Map<String, Object> payload) {
      capturedPayloads.add(payload);
      return scriptedReply;
    }
  }

  @SuppressWarnings("unchecked")
  private String extractSystemPrompt(Map<String, Object> payload) {
    List<Map<String, String>> messages = (List<Map<String, String>>) payload.get("messages");
    return messages.get(0).get("content");
  }

  @Test
  void useWebSearchFalseNeverCallsNetworkAndShortSmallTalkIsSkipped(@TempDir Path tempDir) {
    RagService ragService = createRealLocalRagService(tempDir);
    AtomicInteger webCalls = new AtomicInteger(0);
    WebSearchService webSearch = createStubWebSearch(webCalls, false);
    CapturingQuickChatService service = new CapturingQuickChatService(
        ragService, webSearch, "Chào bạn! Mình là LingoPrep.");

    // 1. useWebSearch=false -> không bao giờ gọi WebSearchService
    QuickChatResult offResult = service.chat(
        "Phiên bản Java LTS mới nhất hiện nay là gì?",
        "Vietnamese",
        List.of(),
        null,
        false);
    assertFalse(offResult.webSearchUsed());
    assertTrue(offResult.webSources().isEmpty());
    assertNull(offResult.webSearchNote());
    assertEquals(0, webCalls.get(), "Khi useWebSearch=false tuyệt đối không gọi ra mạng");

    // 2. useWebSearch=true nhưng câu xã giao quá ngắn (< 8 ký tự) -> bỏ qua gọi web
    for (String shortMsg : List.of("hi", "ok", "cảm ơn")) {
      QuickChatResult skipped = service.chat(shortMsg, "Vietnamese", List.of(), null, true);
      assertFalse(skipped.webSearchUsed());
      assertEquals(WebSearchService.STATUS_SKIPPED, skipped.webSearchStatus());
    }
    assertEquals(0, webCalls.get(), "Các câu xã giao ngắn dưới 8 ký tự không được gọi web");
  }

  @Test
  void useWebSearchTrueInjectsContextCapsCombinedLengthAt1200AndStripsRawUrlsForTts(@TempDir Path tempDir) {
    RagService ragService = createRealLocalRagService(tempDir);
    AtomicInteger webCalls = new AtomicInteger(0);
    WebSearchService webSearch = createStubWebSearch(webCalls, false);

    // Giả lập model lỡ chèn URL thô và link Markdown vào câu trả lời -> phải được làm sạch trước khi trả cho TTS
    String rawModelReply = "Phiên bản Java LTS mới nhất là Java 25, phát hành tháng 9 năm 2025. "
        + "Bạn có thể xem thêm tại [OpenJDK](https://openjdk.org/projects/jdk/25/) hoặc http://oracle.com/java để biết chi tiết.";

    CapturingQuickChatService service = new CapturingQuickChatService(ragService, webSearch, rawModelReply);

    QuickChatResult result = service.chat(
        "Phiên bản Java LTS mới nhất và cách tối ưu Spring Boot N+1 query là gì?",
        "Vietnamese",
        List.of(),
        null,
        true);

    assertEquals(1, webCalls.get(), "Phải gọi tìm kiếm web 1 lần");
    assertFalse(result.error());
    assertTrue(result.webSearchUsed());
    assertEquals(2, result.webSources().size());
    assertEquals("https://openjdk.org/projects/jdk/25/", result.webSources().get(0).url());
    assertNull(result.webSearchNote());

    // Kiểm tra ngữ cảnh web + RAG được bơm vào system prompt và khóa chặt <= 750 ký tự
    Map<String, Object> payload = service.capturedPayloads.get(0);
    assertEquals("qwen3:1.7b", payload.get("model"));
    assertEquals(Boolean.FALSE, payload.get("think"));
    assertEquals("10m", payload.get("keep_alive"));

    @SuppressWarnings("unchecked")
    Map<String, Object> options = (Map<String, Object>) payload.get("options");
    assertEquals(1536, ((Number) options.get("num_ctx")).intValue());
    assertEquals(220, ((Number) options.get("num_predict")).intValue());
    assertEquals(0.5, ((Number) options.get("temperature")).doubleValue(), 1e-6);

    String sysPrompt = extractSystemPrompt(payload);
    assertTrue(sysPrompt.startsWith("/no_think"));
    assertTrue(sysPrompt.contains("Dữ liệu tìm kiếm web mới nhất (ngày hiện tại: " + LocalDate.now() + "):"),
        "System prompt phải chứa dữ liệu web kèm ngày hiện tại");
    assertTrue(sysPrompt.contains("OpenJDK 25 LTS"));

    int compactRagIdx = sysPrompt.indexOf("Tri thức cục bộ");
    int fullRagIdx = sysPrompt.indexOf("Tài liệu tham khảo liên quan từ kho tri thức");
    int webIdx = sysPrompt.indexOf("Dữ liệu tìm kiếm web mới nhất");
    int ragIdx = compactRagIdx > 0 ? compactRagIdx : fullRagIdx;
    int injectedStart = (ragIdx > 0 && ragIdx < webIdx) ? ragIdx : webIdx;
    String combinedInjected = sysPrompt.substring(injectedStart);
    assertTrue(combinedInjected.length() <= 750,
        "Tổng ngữ cảnh kết hợp RAG + Web Search phải <= 750 ký tự, thực tế: " + combinedInjected.length());

    assertNotNull(result.timingMs());
    assertTrue(result.timingMs().totalMs() >= 0);

    // Kiểm tra tuyệt đối không có URL thô trong text trả về cho TTS
    assertFalse(result.answer().contains("http://"), "Nội dung TTS không được chứa http://");
    assertFalse(result.answer().contains("https://"), "Nội dung TTS không được chứa https://");
    assertTrue(result.answer().contains("Java 25"));
    assertTrue(result.answer().contains("OpenJDK"));
  }

  @Test
  void webSearchModeCapsHistoryAt4MessagesAndSkipsOllamaRagToAvoidThrashing(@TempDir Path tempDir) {
    RagService ragService = createRealLocalRagService(tempDir);
    AtomicInteger webCalls = new AtomicInteger(0);
    WebSearchService webSearch = createStubWebSearch(webCalls, false);

    // Giả lập RAG đang chạy bằng Ollama embedding -> khi useWebSearch=true phải bỏ qua RAG để tránh model thrashing
    QuickChatService thrashGuardedService = new QuickChatService(
        "http://localhost:11434", "qwen3:1.7b", objectMapper, ragService, webSearch) {
      final List<Map<String, Object>> payloads = new ArrayList<>();

      @Override
      protected boolean isRagUsingOllamaEmbedding() {
        return true;
      }

      @Override
      protected String callOllama(Map<String, Object> payload) {
        payloads.add(payload);
        return "Java 25 là bản LTS mới nhất.";
      }

      @Override
      public QuickChatResult chat(String message, String responseLanguage, List<ChatHistory> history, String cvSessionId, boolean useWebSearch) {
        QuickChatResult res = super.chat(message, responseLanguage, history, cvSessionId, useWebSearch);
        @SuppressWarnings("unchecked")
        List<Map<String, String>> sentMessages = (List<Map<String, String>>) payloads.get(0).get("messages");
        // 1 system + tối đa 4 tin nhắn lịch sử + 1 user hiện tại = 6 messages
        assertEquals(6, sentMessages.size(), "Khi bật Web Search chỉ gửi tối đa 4 tin nhắn lịch sử gần nhất");
        return res;
      }
    };

    List<ChatHistory> longHistory = new ArrayList<>();
    for (int i = 1; i <= 6; i++) {
      ChatHistory h = new ChatHistory();
      h.setQuestion("Câu hỏi cũ " + i);
      h.setAnswer("Trả lời cũ " + i);
      longHistory.add(h);
    }

    QuickChatResult res = thrashGuardedService.chat(
        "Giải thích lỗi N+1 query trong Java Spring Boot và phiên bản Java LTS mới nhất",
        "Vietnamese",
        longHistory,
        null,
        true);

    assertTrue(res.webSearchUsed());
    assertFalse(res.ragUsed(), "Khi RAG dùng Ollama embedding, lượt có Web Search phải bỏ qua RAG để tránh nạp/xả model");
    assertEquals(0L, res.timingMs().ragMs());
  }

  @Test
  void networkFailureFallsBackGracefullyWithoutHttp500AndStatusEndpointWorks(@TempDir Path tempDir) throws Exception {
    RagService ragService = createRealLocalRagService(tempDir);
    AtomicInteger webCalls = new AtomicInteger(0);
    WebSearchService offlineWebSearch = createStubWebSearch(webCalls, true);
    CapturingQuickChatService service = new CapturingQuickChatService(
        ragService,
        offlineWebSearch,
        "Mình vẫn có thể hỗ trợ bạn từ kiến thức cục bộ về Java Spring Boot.");

    ConversationService convService = mock(ConversationService.class);
    ChatHistoryService historyService = mock(ChatHistoryService.class);
    when(convService.existsById(77L)).thenReturn(true);
    when(historyService.getChatHistory(77L)).thenReturn(List.of());

    HomePageController homeController = new HomePageController(service, historyService, convService);
    WebSearchController statusController = new WebSearchController(offlineWebSearch);

    MockMvc mockMvc = MockMvcBuilders
        .standaloneSetup(homeController, statusController)
        .setControllerAdvice(new GlobalExceptionHandler())
        .build();

    // 1. GET /api/web-search/status
    mockMvc.perform(get("/api/web-search/status"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.enabled").value(true))
        .andExpect(jsonPath("$.activeProvider").value("duckduckgo"))
        .andExpect(jsonPath("$.tavilyConfigured").value(false));

    // 2. POST /api/robot/chat với useWebSearch=true khi mạng lỗi -> HTTP 200 (không 500), fallback an toàn
    mockMvc.perform(post("/api/robot/chat")
        .param("messageContent", "Phiên bản Java LTS mới nhất năm nay là gì?")
        .param("conversationId", "77")
        .param("responseLanguage", "Vietnamese")
        .param("useWebSearch", "true"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("success"))
        .andExpect(jsonPath("$.error").value(false))
        .andExpect(jsonPath("$.webSearchUsed").value(false))
        .andExpect(jsonPath("$.webSearchStatus").value("fallback"))
        .andExpect(jsonPath("$.webSources", hasSize(0)))
        .andExpect(jsonPath("$.webSearchNote").isNotEmpty());

    assertEquals(1, webCalls.get());

    // 3. POST /api/robot/chat với useWebSearch=true khi mạng OK -> trả về webSources & webSearchNote=null
    AtomicInteger okCalls = new AtomicInteger(0);
    WebSearchService okWebSearch = createStubWebSearch(okCalls, false);
    CapturingQuickChatService okService = new CapturingQuickChatService(
        ragService,
        okWebSearch,
        "Java 25 là bản LTS mới nhất theo OpenJDK.");
    MockMvc okMvc = MockMvcBuilders
        .standaloneSetup(new HomePageController(okService, historyService, convService))
        .setControllerAdvice(new GlobalExceptionHandler())
        .build();

    okMvc.perform(post("/api/robot/chat")
        .param("messageContent", "Phiên bản Java LTS mới nhất hiện tại là gì?")
        .param("conversationId", "77")
        .param("responseLanguage", "Vietnamese")
        .param("useWebSearch", "true"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("success"))
        .andExpect(jsonPath("$.webSearchUsed").value(true))
        .andExpect(jsonPath("$.webSources", hasSize(2)))
        .andExpect(jsonPath("$.webSources[0].title").value("OpenJDK 25 LTS"))
        .andExpect(jsonPath("$.webSources[0].url").value("https://openjdk.org/projects/jdk/25/"))
        .andExpect(jsonPath("$.webSearchNote").value(nullValue()))
        .andExpect(jsonPath("$.timingMs.webSearchMs").isNumber())
        .andExpect(jsonPath("$.timingMs.ragMs").isNumber())
        .andExpect(jsonPath("$.timingMs.ollamaMs").isNumber())
        .andExpect(jsonPath("$.timingMs.totalMs").isNumber());

    assertNotNull(okService.capturedPayloads.get(0));
  }
}
