package vn.websiteRobot;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import vn.websiteRobot.Config.GlobalExceptionHandler;
import vn.websiteRobot.Controller.user.ConversationController;
import vn.websiteRobot.Controller.user.CvIntakeController;
import vn.websiteRobot.Controller.user.HomePageController;
import vn.websiteRobot.Controller.user.InterviewController;
import vn.websiteRobot.Controller.user.RagController;
import vn.websiteRobot.Domain.Conversation;
import vn.websiteRobot.Service.ChatHistoryService;
import vn.websiteRobot.Service.ConversationService;
import vn.websiteRobot.Service.QuickChatService;
import vn.websiteRobot.Service.interview.CvDocumentTextExtractor;
import vn.websiteRobot.Service.interview.CvSummarizationService;
import vn.websiteRobot.Service.interview.InterviewEvaluationService;
import vn.websiteRobot.Service.interview.InterviewQuestionBank;
import vn.websiteRobot.Service.interview.InterviewSessionService;
import vn.websiteRobot.Service.interview.OllamaInterviewClient;
import vn.websiteRobot.Service.interview.PlainTextJdExtractor;
import vn.websiteRobot.Service.interview.QuestionDeduplicationGuard;
import vn.websiteRobot.Service.interview.SpeechMetricsAnalyzer;
import vn.websiteRobot.Service.rag.KeywordOnlyEmbeddingProvider;
import vn.websiteRobot.Service.rag.LocalVectorStore;
import vn.websiteRobot.Service.rag.OllamaEmbeddingProvider;
import vn.websiteRobot.Service.rag.OnnxE5EmbeddingProvider;
import vn.websiteRobot.Service.rag.RagProperties;
import vn.websiteRobot.Service.rag.RagService;
import vn.websiteRobot.Service.rag.RoutingEmbeddingProvider;
import vn.websiteRobot.Service.rag.TextChunker;

/**
 * Kiểm thử tích hợp tầng Controller + Service cho 4 tuyến chính (/, /chat,
 * /interview, /history|/page/conversation)
 * cùng các API CV (/api/cv/*), RAG (/api/rag/*), Interview (/api/interview/*)
 * và Quick Chat (/api/robot/chat).
 */
class CvAndWebEndpointsTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    private RagService buildLocalRagService(Path tempDir) {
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

    @Test
    void mainPageRoutesAndQuickChatEndpointsReturnOk(@TempDir Path tempDir) throws Exception {
        RagService ragService = buildLocalRagService(tempDir);

        QuickChatService stubQuickChat = new QuickChatService(
                "http://127.0.0.1:19999", "qwen3:1.7b", objectMapper, ragService) {
            @Override
            protected String callOllama(Map<String, Object> payload) {
                return "Xin chào! Mình là LingoPrep, trợ lý trò chuyện tự do của bạn.";
            }
        };

        ConversationService convService = mock(ConversationService.class);
        ChatHistoryService historyService = mock(ChatHistoryService.class);
        when(convService.createConversation()).thenReturn(42L);
        when(convService.existsById(42L)).thenReturn(true);
        when(historyService.getChatHistory(42L)).thenReturn(List.of());
        when(convService.getAllConversation(any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(new Conversation())));

        HomePageController homeController = new HomePageController(stubQuickChat, historyService, convService);
        ConversationController convController = new ConversationController(convService);

        MockMvc mockMvc = MockMvcBuilders
                .standaloneSetup(homeController, convController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        // 1. Trang chủ, Phòng trò chuyện, Lịch sử (/page/conversation & /history)
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(view().name("client/homePage/page"));

        mockMvc.perform(get("/chat"))
                .andExpect(status().isOk())
                .andExpect(view().name("client/chat/chat"));

        mockMvc.perform(get("/page/conversation"))
                .andExpect(status().isOk())
                .andExpect(view().name("client/ConversationPage/conversationPage"));

        mockMvc.perform(get("/history"))
                .andExpect(status().isOk())
                .andExpect(view().name("client/ConversationPage/conversationPage"));

        // 2. Tạo phiên chat & gửi câu chào xã giao -> không gọi RAG
        mockMvc.perform(post("/robot/chat/createConver"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("success"))
                .andExpect(jsonPath("$.conversationId").value(42));

        mockMvc.perform(post("/api/robot/chat")
                .param("messageContent", "xin chào bạn tên là gì")
                .param("conversationId", "42")
                .param("responseLanguage", "Vietnamese"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("success"))
                .andExpect(jsonPath("$.ragUsed").value(false))
                .andExpect(jsonPath("$.error").value(false));

        // 3. Gửi câu hỏi chuyên môn -> kích hoạt RAG & có ragSources
        mockMvc.perform(post("/api/robot/chat")
                .param("messageContent", "Giải thích lỗi N+1 query trong Java Spring Boot và composite index MySQL")
                .param("conversationId", "42")
                .param("responseLanguage", "Vietnamese"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("success"))
                .andExpect(jsonPath("$.ragUsed").value(true))
                .andExpect(jsonPath("$.ragSources", hasSize(greaterThanOrEqualTo(1))));
    }

    @Test
    void cvEndpointsExtractSummarizeFallbackTo5To7BulletsAndIndexRag(@TempDir Path tempDir) throws Exception {
        RagService ragService = buildLocalRagService(tempDir);
        // Trỏ tới cổng không mở để ép fallback cục bộ khi Ollama tắt
        OllamaInterviewClient offlineOllama = new OllamaInterviewClient(
                "http://127.0.0.1:19999", "interview-bot", "qwen3:1.7b", objectMapper);

        CvSummarizationService cvService = new CvSummarizationService(
                new CvDocumentTextExtractor(),
                offlineOllama,
                new PlainTextJdExtractor(),
                ragService);

        CvIntakeController cvController = new CvIntakeController(cvService, ragService);
        RagController ragController = new RagController(ragService);

        MockMvc mockMvc = MockMvcBuilders
                .standaloneSetup(cvController, ragController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        String sampleCv = """
                KỸ NĂNG
                Java, Spring Boot, MySQL, Redis, Docker, REST API, Git

                DỰ ÁN
                Dự án ClinicBook - Hệ thống đặt lịch khám bệnh trực tuyến
                Vai trò Backend Developer: thiết kế REST API với Spring Boot và MySQL.
                Tối ưu truy vấn đặt lịch bằng composite index, giảm latency từ 1.2s xuống 180ms.
                Dùng Redis distributed lock để chống double-booking khi nhiều bệnh nhân đặt cùng khung giờ.

                Dự án ShopFlow - Hệ thống quản lý đơn hàng và tồn kho
                Xây dựng dịch vụ đồng bộ tồn kho với JPA, Transaction và kiểm thử tích hợp JUnit.
                Thiết lập pipeline CI/CD trên Docker phục vụ 500 người dùng mỗi ngày.
                """;

        // 1. POST /api/cv/extract-and-summarize (upload file .txt) -> fallback 5-7 ý,
        // có skills & projects & RAG chunks
        MockMultipartFile file = new MockMultipartFile(
                "file", "cv-backend-java.txt", "text/plain", sampleCv.getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/api/cv/extract-and-summarize")
                .file(file)
                .param("sessionId", "cv-sess-test-1")
                .param("industry", "IT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summarized_by_ai").value(false))
                .andExpect(jsonPath("$.summary_bullets", hasSize(greaterThanOrEqualTo(5))))
                .andExpect(jsonPath("$.summary_bullets", hasSize(lessThanOrEqualTo(7))))
                .andExpect(jsonPath("$.core_skills", hasSize(greaterThanOrEqualTo(3))))
                .andExpect(jsonPath("$.projects", hasSize(greaterThanOrEqualTo(1))))
                .andExpect(jsonPath("$.rag_chunk_count", greaterThanOrEqualTo(1)));

        // 2. GET /api/rag/status & POST /api/rag/debug-retrieve -> tìm thấy CV của đúng
        // sessionId
        mockMvc.perform(get("/api/rag/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.kbChunkCount", greaterThanOrEqualTo(10)))
                .andExpect(jsonPath("$.activeSessionChunks", greaterThanOrEqualTo(1)));

        mockMvc.perform(post("/api/rag/debug-retrieve")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                        """
                                {"query":"ClinicBook Spring Boot Redis lock","domain":"it","sessionId":"cv-sess-test-1","topK":3}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalMatches", greaterThanOrEqualTo(1)));

        // 3. DELETE /api/cv/session/{id} -> xóa sạch chunk CV của phiên
        mockMvc.perform(delete("/api/cv/session/cv-sess-test-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("cleared"));

        mockMvc.perform(get("/api/rag/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeSessionChunks").value(0));

        // 4. POST /api/cv/summarize-text -> cũng trả 5-7 ý khi Ollama tắt
        String summarizePayload = objectMapper.writeValueAsString(Map.of(
                "rawText", sampleCv,
                "sourceName", "ocr-camera.txt",
                "sessionId", "cv-sess-test-2",
                "industry", "IT"));

        mockMvc.perform(post("/api/cv/summarize-text")
                .contentType(MediaType.APPLICATION_JSON)
                .content(summarizePayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary_bullets", hasSize(greaterThanOrEqualTo(5))))
                .andExpect(jsonPath("$.summary_bullets", hasSize(lessThanOrEqualTo(7))));
    }

    @Test
    void interviewControllerFullLifecycleWorksWithFallback(@TempDir Path tempDir) throws Exception {
        RagService ragService = buildLocalRagService(tempDir);
        OllamaInterviewClient offlineOllama = new OllamaInterviewClient(
                "http://127.0.0.1:19999", "interview-bot", "qwen3:1.7b", objectMapper);

        InterviewQuestionBank questionBank = new InterviewQuestionBank();
        SpeechMetricsAnalyzer metricsAnalyzer = new SpeechMetricsAnalyzer();
        InterviewEvaluationService evalService = new InterviewEvaluationService(
                offlineOllama, metricsAnalyzer, ragService);
        ConversationService convService = mock(ConversationService.class);
        ChatHistoryService historyService = mock(ChatHistoryService.class);
        when(convService.createConversation()).thenReturn(99L);

        InterviewSessionService sessionService = new InterviewSessionService(
                questionBank,
                new PlainTextJdExtractor(),
                metricsAnalyzer,
                offlineOllama,
                evalService,
                convService,
                historyService,
                ragService,
                new QuestionDeduplicationGuard());

        InterviewController interviewController = new InterviewController(sessionService);
        MockMvc mockMvc = MockMvcBuilders
                .standaloneSetup(interviewController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        mockMvc.perform(get("/interview"))
                .andExpect(status().isOk())
                .andExpect(view().name("client/interviewPage/interviewPage"));

        mockMvc.perform(get("/api/interview/questions")
                .param("industry", "IT")
                .param("language", "vi-VN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(4)));

        // Start interview (giữ tương thích nếu payload cũ vẫn có field lạ nhờ
        // @JsonIgnoreProperties)
        MvcResult startRes = mockMvc.perform(post("/api/interview/start")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                        """
                                {"industry":"IT","language":"vi-VN","speechRate":1.0,"bilingualMode":false,"jdSummary":"Spring Boot MySQL REST API"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionId", notNullValue()))
                .andExpect(jsonPath("$.questionIndex").value(0))
                .andExpect(jsonPath("$.totalQuestions").value(4))
                .andReturn();

        JsonNode startJson = objectMapper.readTree(startRes.getResponse().getContentAsString(StandardCharsets.UTF_8));
        String sessionId = startJson.path("sessionId").asText();
        assertFalse(startJson.path("robotMessage").asText().toUpperCase().contains("FRESHER"));

        // Trả lời 1 lượt (Q1 main -> Q1 follow-up)
        String ansReq = objectMapper.writeValueAsString(Map.of(
                "sessionId", sessionId,
                "answerText",
                "Trong dự án đặt lịch khám bằng Spring Boot và MySQL, tôi trực tiếp thiết kế REST API và tối ưu truy vấn giảm độ trễ từ 1.2 giây xuống 200ms.",
                "durationSeconds", 18));

        MvcResult followUpRes = mockMvc.perform(post("/api/interview/answer")
                .contentType(MediaType.APPLICATION_JSON)
                .content(ansReq))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isFollowUp").value(true))
                .andExpect(jsonPath("$.questionIndex").value(0))
                .andReturn();

        JsonNode followJson = objectMapper
                .readTree(followUpRes.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertFalse(followJson.path("sessionCompleted").asBoolean());

        // Chấm điểm cuối phiên (evaluate fallback khi Ollama offline)
        MvcResult evalRes = mockMvc.perform(post("/api/interview/evaluate")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("sessionId", sessionId))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.overallScore", greaterThanOrEqualTo(0)))
                .andExpect(jsonPath("$.questionReviews", hasSize(1)))
                .andReturn();

        JsonNode evalJson = objectMapper.readTree(evalRes.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertEquals(sessionId, evalJson.path("sessionId").asText());
        assertTrue(evalJson.path("starScores").path("action").asInt() >= 0);
    }
}
