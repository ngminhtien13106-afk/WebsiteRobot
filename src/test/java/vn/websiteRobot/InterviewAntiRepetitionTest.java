package vn.websiteRobot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import vn.websiteRobot.Domain.DTO.interview.InterviewDtos.InterviewTurnResponse;
import vn.websiteRobot.Domain.DTO.interview.InterviewDtos.StartInterviewRequest;
import vn.websiteRobot.Domain.DTO.interview.InterviewDtos.SubmitAnswerRequest;
import vn.websiteRobot.Service.ChatHistoryService;
import vn.websiteRobot.Service.ConversationService;
import vn.websiteRobot.Service.interview.InterviewEvaluationService;
import vn.websiteRobot.Service.interview.InterviewQuestionBank;
import vn.websiteRobot.Service.interview.InterviewSessionService;
import vn.websiteRobot.Service.interview.InterviewSessionService.SessionStateSnapshot;
import vn.websiteRobot.Service.interview.OllamaInterviewClient;
import vn.websiteRobot.Service.interview.PlainTextJdExtractor;
import vn.websiteRobot.Service.interview.QuestionDeduplicationGuard;
import vn.websiteRobot.Service.interview.QuestionDeduplicationGuard.DuplicateCheckResult;
import vn.websiteRobot.Service.interview.SpeechMetricsAnalyzer;
import vn.websiteRobot.Service.rag.KeywordOnlyEmbeddingProvider;
import vn.websiteRobot.Service.rag.LocalVectorStore;
import vn.websiteRobot.Service.rag.OllamaEmbeddingProvider;
import vn.websiteRobot.Service.rag.OnnxE5EmbeddingProvider;
import vn.websiteRobot.Service.rag.RagModels.RagChunk;
import vn.websiteRobot.Service.rag.RagModels.RagContextResult;
import vn.websiteRobot.Service.rag.RagProperties;
import vn.websiteRobot.Service.rag.RagService;
import vn.websiteRobot.Service.rag.RoutingEmbeddingProvider;
import vn.websiteRobot.Service.rag.TextChunker;

class InterviewAntiRepetitionTest {

  private RagService createKeywordRagService(Path tempDir) {
    RagProperties props = new RagProperties(
        true, "keyword-only", "paraphrase-multilingual", "30s",
        tempDir.resolve("no-onnx").toString(),
        tempDir.resolve("rag-store").toString(),
        2, 0.45, 1100);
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

  private InterviewSessionService createSessionService(
      Path tempDir,
      OllamaInterviewClient mockOllama,
      RagService ragService) {
    InterviewQuestionBank bank = new InterviewQuestionBank();
    PlainTextJdExtractor jdExtractor = new PlainTextJdExtractor();
    SpeechMetricsAnalyzer metrics = new SpeechMetricsAnalyzer();
    InterviewEvaluationService evalService = mock(InterviewEvaluationService.class);
    ConversationService convService = mock(ConversationService.class);
    ChatHistoryService historyService = mock(ChatHistoryService.class);
    QuestionDeduplicationGuard guard = new QuestionDeduplicationGuard();

    return new InterviewSessionService(
        bank, jdExtractor, metrics, mockOllama, evalService, convService, historyService, ragService, guard);
  }

  @Test
  void stateMachineEnforces4QuestionsWithMax1FollowUpAndCompletesCleanlyAfterQ4(@TempDir Path tempDir) throws Exception {
    RagService ragService = createKeywordRagService(tempDir);
    OllamaInterviewClient mockOllama = mock(OllamaInterviewClient.class);

    // Giả lập Ollama trả về câu hợp lệ không trùng lặp cho từng lượt
    AtomicInteger turnCounter = new AtomicInteger(0);
    List<String> distinctReplies = List.of(
        "Điểm tôi muốn làm rõ thêm: phần xử lý xác thực nào hoàn toàn do chính bạn thiết kế?",
        "Ghi nhận cách bạn làm việc. Kể về một lỗi nghiêm trọng bạn từng gặp khi chạy thực tế hoặc kiểm thử. Bạn đã khoanh vùng nguyên nhân gốc như thế nào?",
        "Khi gặp sự cố đó, bạn đã đọc loại log hoặc dùng công cụ giám sát nào để tái hiện chính xác?",
        "Cảm ơn góc nhìn vừa rồi. Khi đồng đội đề xuất một giải pháp kỹ thuật khác với hướng bạn chọn, bạn trao đổi thế nào để đi đến thống nhất?",
        "Trong cuộc tranh luận đó, con số đo lường hiệu năng nào đã giúp nhóm chốt phương án cuối cùng?",
        "Rất rõ ràng. Nếu được giao một tính năng mới nhưng yêu cầu ban đầu còn chưa rõ ràng, bước đầu tiên bạn sẽ làm gì?",
        "Nếu yêu cầu thay đổi đột ngột sát ngày bàn giao, bạn đánh đổi phạm vi và kiểm thử ra sao?");

    when(mockOllama.generateInterviewTurn(anyList(), anyDouble(), anyDouble())).thenAnswer(inv -> {
      int idx = turnCounter.getAndIncrement();
      String text = idx < distinctReplies.size()
          ? distinctReplies.get(idx)
          : "Câu hỏi phụ bổ sung số " + idx + " về hiệu năng hệ thống thực tế?";
      return new OllamaInterviewClient.GenerationResult(text, "qwen3:1.7b");
    });

    InterviewSessionService service = createSessionService(tempDir, mockOllama, ragService);

    // Start -> Q1 main (index 0, 1-based state = 1, followUp = false)
    InterviewTurnResponse start = service.startSession(new StartInterviewRequest(
        "IT", "vi-VN", 1.0, false,
        "Spring Boot, MySQL, Redis caching, REST API", null, null));

    assertEquals(0, start.questionIndex());
    assertEquals(4, start.totalQuestions());
    assertFalse(start.isFollowUp());
    assertFalse(start.sessionCompleted());
    assertFalse(start.robotMessage().toUpperCase().contains("FRESHER"),
        "Lời chào mở đầu không được nhắc tới cấp độ: " + start.robotMessage());
    assertTrue(start.robotMessage().contains("IT / Lập trình"),
        "Lời chào mở đầu phải gọi đúng lĩnh vực ngành nghề: " + start.robotMessage());

    String sid = start.sessionId();
    SessionStateSnapshot snap0 = service.getSessionSnapshot(sid);
    assertEquals(1, snap0.currentQuestionIndex());
    assertFalse(snap0.followUpUsedOnCurrentQuestion());

    String[] answers = {
        "Tôi làm dự án quản lý đặt lịch bằng Spring Boot và MySQL, phụ trách API đặt lịch.",
        "Tôi tự thiết kế bảng lịch hẹn, thêm chỉ mục và giảm độ trễ từ 1.2 giây xuống 220ms.",
        "Tôi gặp lỗi timeout khi upload file đồng thời do chưa đóng HTTP stream.",
        "Tôi kiểm tra thread dump, thêm timeout 30s và chạy load test 50 request song song.",
        "Tôi so sánh polling và SSE bằng bảng tải server cho 20 kết nối thử nghiệm.",
        "Kết quả SSE giảm 70 phần trăm số request thừa và code dễ bảo trì hơn.",
        "Tôi liệt kê trường hợp biên và xác nhận API contract ngắn trước khi viết code.",
        "Khi sát deadline, tôi chốt phạm vi MVP cốt lõi và giữ đủ unit test cho luồng chính."
    };

    // 4 câu × 2 lượt (1 câu chính + 1 nhịp hỏi xoáy) = 8 lượt trả lời
    for (int q = 1; q <= 4; q++) {
      // Trả lời câu chính q -> Bắt buộc nhận ĐÚNG 1 câu hỏi xoáy của câu q
      InterviewTurnResponse followUpTurn = service.submitAnswer(
          new SubmitAnswerRequest(sid, answers[(q - 1) * 2], 18));
      assertEquals(q - 1, followUpTurn.questionIndex(), "Phải giữ đúng câu " + q + " ở nhịp hỏi xoáy");
      assertTrue(followUpTurn.isFollowUp(), "Nhịp đầu sau câu chính " + q + " phải là follow-up");
      assertFalse(followUpTurn.sessionCompleted());

      SessionStateSnapshot snapFollow = service.getSessionSnapshot(sid);
      assertEquals(q, snapFollow.currentQuestionIndex());
      assertTrue(snapFollow.followUpUsedOnCurrentQuestion());

      // Trả lời nhịp hỏi xoáy q -> Nếu q < 4 phải chuyển sang câu chính q+1; nếu q == 4 phải kết thúc phiên
      InterviewTurnResponse nextOrEnd = service.submitAnswer(
          new SubmitAnswerRequest(sid, answers[(q - 1) * 2 + 1], 20));
      if (q < 4) {
        assertEquals(q, nextOrEnd.questionIndex(), "Sau follow-up câu " + q + " phải sang câu " + (q + 1));
        assertFalse(nextOrEnd.isFollowUp(), "Câu chính mới không được gắn cờ follow-up");
        assertFalse(nextOrEnd.sessionCompleted());

        SessionStateSnapshot snapNext = service.getSessionSnapshot(sid);
        assertEquals(q + 1, snapNext.currentQuestionIndex());
        assertFalse(snapNext.followUpUsedOnCurrentQuestion());
      } else {
        assertTrue(nextOrEnd.sessionCompleted(), "Sau nhịp hỏi xoáy câu 4/4 phải trả về sessionCompleted = true");
        assertTrue(nextOrEnd.completed());
        assertFalse(nextOrEnd.isFollowUp());
        assertEquals("session-complete", nextOrEnd.modelUsed());

        // Kiểm tra JSON serialization chứa cả "sessionCompleted": true và "completed": true
        JsonNode json = new ObjectMapper().valueToTree(nextOrEnd);
        assertTrue(json.path("sessionCompleted").asBoolean());
        assertTrue(json.path("completed").asBoolean());
      }
    }

    // Gửi thêm request sau khi đã hoàn tất -> tuyệt đối không sinh câu hỏi mới
    int callsBeforeExtra = turnCounter.get();
    InterviewTurnResponse extraAfterDone = service.submitAnswer(
        new SubmitAnswerRequest(sid, "Tôi muốn trả lời thêm", 10));
    assertTrue(extraAfterDone.sessionCompleted());
    assertEquals(callsBeforeExtra, turnCounter.get(), "Không được gọi Ollama sau khi phiên đã hoàn tất");
  }

  @Test
  void ragRetrieveExcludesUsedChunkIdsAndAvoidsConsecutiveRepetition(@TempDir Path tempDir) {
    RagProperties props = new RagProperties(
        true, "keyword-only", "paraphrase-multilingual", "30s",
        tempDir.resolve("no-onnx").toString(),
        tempDir.resolve("rag-store").toString(),
        2, 0.25, 1100);
    ObjectMapper mapper = new ObjectMapper();
    OnnxE5EmbeddingProvider onnx = new OnnxE5EmbeddingProvider(props);
    OllamaEmbeddingProvider ollamaDown = new OllamaEmbeddingProvider("http://127.0.0.1:19999", props, mapper);
    KeywordOnlyEmbeddingProvider keyword = new KeywordOnlyEmbeddingProvider();
    RoutingEmbeddingProvider router = new RoutingEmbeddingProvider(props, onnx, ollamaDown, keyword);
    LocalVectorStore store = new LocalVectorStore(props, mapper);

    // Nạp 2 chunk KB cùng domain IT để kiểm chứng loại trừ tuyệt đối chunk đã dùng
    RagChunk kb1 = new RagChunk(
        "kb-it-1", "KNOWLEDGE_BASE", "it", "all", null,
        "Spring Boot & MySQL Index",
        "Tối ưu truy vấn MySQL bằng composite index và xử lý lỗi N+1 query trong Spring Boot.",
        null);
    RagChunk kb2 = new RagChunk(
        "kb-it-2", "KNOWLEDGE_BASE", "it", "all", null,
        "Spring Boot & MySQL Transaction",
        "Kiểm soát transaction MySQL, deadlock và tối ưu kết nối pool trong Spring Boot.",
        null);
    store.replaceKnowledgeBase(List.of(kb1, kb2), "hash-dedup", "keyword-only", "keyword-only");

    RagChunk cv1 = new RagChunk(
        "cv-sess-1", "CV_JD", "it", "all", "sess-excl",
        "Dự án ClinicBook",
        "Spring Boot MySQL đặt lịch khám bệnh với composite index.",
        null);
    RagChunk cv2 = new RagChunk(
        "cv-sess-2", "CV_JD", "it", "all", "sess-excl",
        "Dự án PayGate",
        "Spring Boot MySQL xử lý giao dịch và chống deadlock.",
        null);
    store.replaceSessionChunks("sess-excl", List.of(cv1, cv2));

    RagService ragService = new RagService(props, router, new TextChunker(), store);

    // Lượt 1: không loại trừ -> lấy được chunk đầu
    RagContextResult turn1 = ragService.retrieve(
        "sess-excl", "IT", "Spring Boot MySQL composite index transaction", Set.of(), true);
    assertTrue(turn1.hasContext());
    Set<String> usedIds = new HashSet<>(turn1.chunkIds());
    assertFalse(usedIds.isEmpty());

    // Lượt 2: truyền usedIds vào excludedChunkIds -> KHÔNG được lặp lại bất kỳ chunk nào của lượt 1
    RagContextResult turn2 = ragService.retrieve(
        "sess-excl", "IT", "Spring Boot MySQL composite index transaction", usedIds, true);
    assertTrue(turn2.hasContext());
    for (String id : turn2.chunkIds()) {
      assertFalse(usedIds.contains(id), "Chunk đã dùng " + id + " không được lặp lại ở lượt tiếp theo");
    }
  }

  @Test
  void deduplicationGuardBlocksSimilarQuestionsAndSameSixWordOpening() {
    QuestionDeduplicationGuard guard = new QuestionDeduplicationGuard();

    List<String> asked = List.of(
        "Trong dự án ClinicBook, bạn có thể chia sẻ thêm về cách tối ưu truy vấn MySQL không?");

    // 1. Câu trùng ý >= 0.55 (đảo trật tự + thêm lời mở đầu xã giao)
    String paraphrasedDuplicate = "Cảm ơn bạn đã trả lời. Bạn có thể chia sẻ thêm về cách tối ưu truy vấn MySQL trong dự án ClinicBook được không?";
    DuplicateCheckResult dupRes = guard.checkRobotQuestion(paraphrasedDuplicate, asked);
    assertTrue(dupRes.duplicate(), "Phải chặn câu trùng độ tương đồng >= 0.55, thực tế sim=" + dupRes.maxSimilarity());
    assertTrue(dupRes.maxSimilarity() >= QuestionDeduplicationGuard.DUPLICATE_SIMILARITY_THRESHOLD);

    // 2. Câu khác nội dung nhưng trùng đúng 6 từ mở đầu với câu đã hỏi trước đó (kể cả cách 1 lượt câu chính)
    List<String> askedOpening = List.of(
        "Bạn có thể chia sẻ thêm về kiến trúc hệ thống đặt lịch không?",
        "Khi đồng đội đề xuất giải pháp kỹ thuật khác, bạn trao đổi thế nào?");
    String sameOpeningDifferentTopic = "Bạn có thể chia sẻ thêm về quy trình kiểm thử tự động trong nhóm không?";
    DuplicateCheckResult openingRes = guard.checkRobotQuestion(sameOpeningDifferentTopic, askedOpening);
    assertTrue(openingRes.duplicate(), "Phải chặn khi lặp lại cùng 6 từ mở đầu đã dùng trong phiên");
    assertTrue(openingRes.sameOpeningPrefix());

    // 3. Câu hỏi xoáy góc khác hoàn toàn -> phải cho qua
    String distinctFollowUp = "Khi lưu lượng tăng đột biến, sự cố deadlock nào từng xảy ra và bạn đo thời gian phục hồi bao nhiêu giây?";
    DuplicateCheckResult distinctRes = guard.checkRobotQuestion(distinctFollowUp, asked);
    assertFalse(distinctRes.duplicate(), "Câu hỏi khác góc phải được chấp nhận, sim=" + distinctRes.maxSimilarity());

    // 4. Phát hiện ứng viên gửi lặp gần y hệt câu trả lời cũ (> 80%)
    String prevAns = "Tôi trực tiếp xây dựng REST API bằng Spring Boot và MySQL để tối ưu tốc độ truy vấn lịch hẹn.";
    String sameAns = "Tôi trực tiếp xây dựng REST API bằng Spring Boot và MySQL để tối ưu tốc độ truy vấn lịch hẹn";
    assertTrue(guard.isRepeatedCandidateAnswer(sameAns, List.of(prevAns)));
    assertFalse(guard.isRepeatedCandidateAnswer("Tôi đã dùng Redis distributed lock và đo được p95 giảm xuống 180ms.", List.of(prevAns)));
  }

  @Test
  void deduplicationGuardRetriesOnceAndFallsBackWhenOllamaRepeatsSameQuestion(@TempDir Path tempDir) {
    RagService ragService = createKeywordRagService(tempDir);
    OllamaInterviewClient mockOllama = mock(OllamaInterviewClient.class);

    InterviewSessionService service = createSessionService(tempDir, mockOllama, ragService);

    InterviewTurnResponse start = service.startSession(new StartInterviewRequest(
        "IT", "vi-VN", 1.0, false, "", null, null));

    // Giả lập Ollama cố chấp trả về y hệt câu mở đầu ở cả lần gọi đầu lẫn lần thử lại
    when(mockOllama.generateInterviewTurn(anyList(), anyDouble(), anyDouble()))
        .thenReturn(new OllamaInterviewClient.GenerationResult(start.robotMessage(), "qwen3:1.7b"));

    InterviewTurnResponse followUp = service.submitAnswer(new SubmitAnswerRequest(
        start.sessionId(),
        "Em làm backend Spring Boot cho dự án bán hàng.",
        12));

    // Phải thử gọi Ollama đúng 2 lần (1 lần chính + tối đa 1 lần retry) rồi dùng câu dự phòng khác hẳn
    verify(mockOllama, times(2)).generateInterviewTurn(anyList(), anyDouble(), anyDouble());
    assertTrue(followUp.isFollowUp());
    assertEquals("fallback-dedup-guard", followUp.modelUsed());
    assertNotEquals(start.robotMessage(), followUp.robotMessage());

    QuestionDeduplicationGuard guard = new QuestionDeduplicationGuard();
    assertFalse(guard.checkRobotQuestion(followUp.robotMessage(), List.of(start.robotMessage())).duplicate(),
        "Câu trả về cuối cùng cho người dùng không bao giờ được trùng câu đã hỏi");
  }

  @Test
  void repeatedCandidateAnswerTriggersDirectNoticeAndPivotWithoutLooping(@TempDir Path tempDir) {
    RagService ragService = createKeywordRagService(tempDir);
    OllamaInterviewClient mockOllama = mock(OllamaInterviewClient.class);

    // Cho Ollama ném lỗi để kiểm tra luồng fallback vẫn xử lý câu trả lời lặp >80% chuẩn xác
    List<List<Map<String, String>>> capturedPrompts = new ArrayList<>();
    when(mockOllama.generateInterviewTurn(anyList(), anyDouble(), anyDouble())).thenAnswer(inv -> {
      @SuppressWarnings("unchecked")
      List<Map<String, String>> msgs = (List<Map<String, String>>) inv.getArgument(0);
      capturedPrompts.add(msgs);
      throw new RuntimeException("Simulate offline Ollama");
    });

    InterviewSessionService service = createSessionService(tempDir, mockOllama, ragService);
    InterviewTurnResponse start = service.startSession(new StartInterviewRequest(
        "IT", "vi-VN", 1.0, false, "", null, null));

    String repeatedText = "Tôi làm backend Spring Boot và MySQL cho hệ thống quản lý lịch hẹn khách hàng.";

    // Lượt 1 (Q1 main -> Q1 follow-up)
    InterviewTurnResponse t1 = service.submitAnswer(new SubmitAnswerRequest(start.sessionId(), repeatedText, 12));
    assertTrue(t1.isFollowUp());
    assertEquals(0, t1.questionIndex());

    // Lượt 2: Cố tình gửi lại y hệt câu trả lời cũ (>80%) -> Phải nhận xét chưa bổ sung chi tiết mới và chuyển thẳng Q2
    InterviewTurnResponse t2 = service.submitAnswer(new SubmitAnswerRequest(start.sessionId(), repeatedText, 12));
    assertFalse(t2.isFollowUp());
    assertEquals(1, t2.questionIndex(), "Phải chuyển sang câu hỏi khung thứ 2");
    assertTrue(t2.robotMessage().toLowerCase().contains("chưa bổ sung"),
        "Phải nhận xét thẳng rằng câu trả lời chưa bổ sung chi tiết mới: " + t2.robotMessage());

    // Lượt 3: Tiếp tục gửi lại y hệt câu trả lời cũ ở Q2 main -> Prompt gửi Ollama phải có lệnh phản hồi lặp & đổi góc
    InterviewTurnResponse t3 = service.submitAnswer(new SubmitAnswerRequest(start.sessionId(), repeatedText, 12));
    assertTrue(t3.isFollowUp());
    assertEquals(1, t3.questionIndex());
    assertTrue(t3.robotMessage().toLowerCase().contains("lặp lại") || t3.robotMessage().toLowerCase().contains("chưa bổ sung"),
        "Ở nhịp hỏi xoáy khi lặp >80%, robot phải nhận xét thẳng và chuyển góc hỏi khác: " + t3.robotMessage());

    // Xác nhận system prompt gửi cho Ollama có chứa danh sách câu đã hỏi và cửa sổ ngắn <= 5 tin nhắn (1 system + max 4 turns)
    List<Map<String, String>> lastMsgs = capturedPrompts.get(capturedPrompts.size() - 1);
    assertTrue(lastMsgs.size() <= 5, "Cửa sổ chat gửi Ollama cho nhịp hỏi xoáy chỉ nên giữ system + tối đa 4 tin nhắn");
    String sysPrompt = lastMsgs.get(0).get("content");
    assertTrue(sysPrompt.contains("TUYỆT ĐỐI KHÔNG hỏi lại ý đã hỏi trong danh sách sau"));
  }

  @Test
  void transitionAlwaysDeliversNewFrameworkQuestionEvenIfOllamaDriftsToOldTopic(@TempDir Path tempDir) {
    RagService ragService = createKeywordRagService(tempDir);
    OllamaInterviewClient mockOllama = mock(OllamaInterviewClient.class);

    // Giả lập qwen3:1.7b cố tình drift hỏi lại câu cũ khi đến lượt chuyển câu 2
    when(mockOllama.generateInterviewTurn(anyList(), anyDouble(), anyDouble()))
        .thenReturn(new OllamaInterviewClient.GenerationResult(
            "Rất tốt. Bạn hãy nói thêm về dự án cũ vừa rồi nhé?", "qwen3:1.7b"));

    InterviewSessionService service = createSessionService(tempDir, mockOllama, ragService);
    InterviewTurnResponse start = service.startSession(new StartInterviewRequest(
        "IT", "vi-VN", 1.0, false, "", null, null));

    // Lượt 1: Q1 follow-up
    service.submitAnswer(new SubmitAnswerRequest(start.sessionId(), "Tôi làm API Spring Boot cho dự án đặt lịch.", 15));

    // Lượt 2: Bắt buộc chuyển sang Q2 khung mới, KHÔNG được drift về câu cũ
    InterviewTurnResponse q2Turn = service.submitAnswer(
        new SubmitAnswerRequest(start.sessionId(), "Tôi giảm latency từ 1.2 giây xuống 200ms nhờ composite index.", 18));

    assertEquals(1, q2Turn.questionIndex());
    assertFalse(q2Turn.isFollowUp());
    assertTrue(q2Turn.robotMessage().contains("lỗi nghiêm trọng"),
        "Lượt chuyển câu phải giữ nguyên câu hỏi khung MỚI của Q2, thực tế: " + q2Turn.robotMessage());
    assertFalse(q2Turn.robotMessage().contains("dự án cũ"),
        "Không được giữ lại câu hỏi lạc đề của LLM trong câu chuyển tiếp: " + q2Turn.robotMessage());
  }

  @Test
  void openingGreetingsAcrossFourLanguagesUseDomainLabelWithoutLevelOrPersona(@TempDir Path tempDir) {
    RagService ragService = createKeywordRagService(tempDir);
    OllamaInterviewClient mockOllama = mock(OllamaInterviewClient.class);
    InterviewSessionService service = createSessionService(tempDir, mockOllama, ragService);

    for (String lang : List.of("vi-VN", "en-US", "ja-JP", "ko-KR")) {
      InterviewTurnResponse turn = service.startSession(
          new StartInterviewRequest("IT", lang, 1.0, false, "", null, null));
      String upper = turn.robotMessage().toUpperCase();
      assertFalse(upper.contains("FRESHER"), "Không được xuất hiện FRESHER ở " + lang + ": " + turn.robotMessage());
      assertFalse(upper.contains("INTERN"), "Không được xuất hiện INTERN ở " + lang + ": " + turn.robotMessage());
      assertFalse(upper.contains("JUNIOR"), "Không được xuất hiện JUNIOR ở " + lang + ": " + turn.robotMessage());
      assertFalse(upper.contains("SENIOR"), "Không được xuất hiện SENIOR ở " + lang + ": " + turn.robotMessage());
    }
  }
}
