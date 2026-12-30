package vn.websiteRobot.Service.interview;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Service;

import vn.websiteRobot.Domain.DTO.interview.CvDtos.CvProfileDto;
import vn.websiteRobot.Domain.DTO.interview.CvDtos.CvProjectDto;
import vn.websiteRobot.Domain.DTO.interview.InterviewDtos.InterviewReportDto;
import vn.websiteRobot.Domain.DTO.interview.InterviewDtos.InterviewTurnResponse;
import vn.websiteRobot.Domain.DTO.interview.InterviewDtos.QuestionReviewDto;
import vn.websiteRobot.Domain.DTO.interview.InterviewDtos.RetryQuestionRequest;
import vn.websiteRobot.Domain.DTO.interview.InterviewDtos.SpeechMetricsDto;
import vn.websiteRobot.Domain.DTO.interview.InterviewDtos.StartInterviewRequest;
import vn.websiteRobot.Domain.DTO.interview.InterviewDtos.SubmitAnswerRequest;
import vn.websiteRobot.Service.ChatHistoryService;
import vn.websiteRobot.Service.ConversationService;
import vn.websiteRobot.Service.interview.InterviewEvaluationService.AnsweredEntry;
import vn.websiteRobot.Service.interview.InterviewQuestionBank.FrameworkQuestion;
import vn.websiteRobot.Service.interview.QuestionDeduplicationGuard.DuplicateCheckResult;
import vn.websiteRobot.Service.rag.RagModels.RagContextResult;
import vn.websiteRobot.Service.rag.RagService;

/**
 * Điều phối trạng thái buổi phỏng vấn trực tiếp với 4 cơ chế chống lặp triệt để:
 * 1) State Machine khóa cứng do Java kiểm soát: 4 câu chính × tối đa 1 nhịp hỏi xoáy/câu,
 *    kết thúc gọn sau câu 4/4 (sessionCompleted = true).
 * 2) Chống vòng lặp RAG: theo dõi usedChunkIds để loại trừ đoạn kiến thức đã bơm và
 *    tách query tìm kiếm mới khi chuyển câu chính.
 * 3) Prompt chống nhại khuôn mẫu cho qwen3:1.7b: cửa sổ ngắn 2-4 tin nhắn đúng câu hiện tại,
 *    reset ngữ cảnh khi sang câu chính mới, cấm lặp câu đã hỏi / cụm mở đầu và luân phiên 4 góc hỏi xoáy.
 * 4) Bộ lọc Deduplication Guard phía Java chặn câu trùng >= 0.55 hoặc trùng 6 từ mở đầu.
 */
@Service
public class InterviewSessionService {

  private static final int MAX_FOLLOWUP_WINDOW_MESSAGES = 4;
  private static final int MAX_ASKED_IN_PROMPT = 5;
  private static final double FOLLOWUP_TEMPERATURE = 0.52;
  private static final double TRANSITION_TEMPERATURE = 0.50;
  private static final double RETRY_TEMPERATURE = 0.55;
  private static final double DEFAULT_REPEAT_PENALTY = 1.22;
  private static final double RETRY_REPEAT_PENALTY = 1.25;
  private static final long SESSION_TTL_MS = 2 * 60 * 60 * 1000L; // 2 giờ
  private static final int MAX_ACTIVE_SESSIONS = 200;

  public record SessionStateSnapshot(
      String sessionId,
      int currentQuestionIndex,
      int totalQuestions,
      boolean followUpUsedOnCurrentQuestion,
      boolean completed,
      List<String> askedQuestions,
      Set<String> usedChunkIds) {
  }

  private enum FollowUpAngle {
    CHALLENGE_GAP(
        "CHALLENGE_GAP",
        "Phản biện trực tiếp một chi tiết mơ hồ, đáng nghi hoặc thiếu logic trong câu trả lời ứng viên vừa nhập."),
    CONCRETE_BUG(
        "CONCRETE_BUG",
        "Hỏi về một tình huống lỗi cụ thể / sự cố thực tế đã gặp và cách ứng viên khoanh vùng, xử lý."),
    ARCHITECTURE_TRADEOFF(
        "ARCHITECTURE_TRADEOFF",
        "Hỏi về đánh đổi kiến trúc hoặc lựa chọn giải pháp (trade-off) so với phương án khác."),
    REAL_METRICS(
        "REAL_METRICS",
        "Hỏi con số đo lường thực tế, ngưỡng hiệu năng hoặc bằng chứng kiểm chứng kết quả.");

    final String code;
    final String directive;

    FollowUpAngle(String code, String directive) {
      this.code = code;
      this.directive = directive;
    }
  }

  private static final class SessionState {
    final String sessionId;
    final Long conversationId;
    final String industry;
    final String language;
    final double speechRate;
    final boolean bilingualMode;
    final List<String> jdBullets;
    final List<String> cvSkills;
    final List<CvProjectDto> cvProjects;
    final Map<String, CvProjectDto> projectByQuestionId;
    final List<FrameworkQuestion> questions;

    // State Machine khóa cứng (1-based: 1..totalQuestions)
    int currentQuestionIndex = 1;
    boolean followUpUsedOnCurrentQuestion = false;
    boolean completed = false;
    int followUpAngleCursor = 0;

    volatile long lastAccessedAt = System.currentTimeMillis();
    final List<String> askedQuestions = new ArrayList<>();
    final Set<String> usedChunkIds = new LinkedHashSet<>();
    final List<String> previousCandidateAnswers = new ArrayList<>();
    final List<Map<String, String>> currentQuestionMessages = new ArrayList<>();
    final List<String> askedTopicSummaries = new ArrayList<>();
    final Set<String> exploitedProjectNames = new LinkedHashSet<>();
    final List<AnsweredEntry> answeredEntries = new ArrayList<>();
    InterviewReportDto lastReport;

    SessionState(
        String sessionId,
        Long conversationId,
        String industry,
        String language,
        double speechRate,
        boolean bilingualMode,
        List<String> jdBullets,
        List<String> cvSkills,
        List<CvProjectDto> cvProjects,
        Map<String, CvProjectDto> projectByQuestionId,
        List<FrameworkQuestion> questions) {
      this.sessionId = sessionId;
      this.conversationId = conversationId;
      this.industry = industry;
      this.language = language;
      this.speechRate = speechRate;
      this.bilingualMode = bilingualMode;
      this.jdBullets = jdBullets;
      this.cvSkills = cvSkills;
      this.cvProjects = cvProjects;
      this.projectByQuestionId = projectByQuestionId;
      this.questions = questions;
    }
  }

  private final Map<String, SessionState> sessions = new ConcurrentHashMap<>();
  private final InterviewQuestionBank questionBank;
  private final DocumentSummaryExtractor jdExtractor;
  private final SpeechMetricsAnalyzer metricsAnalyzer;
  private final OllamaInterviewClient ollamaClient;
  private final InterviewEvaluationService evaluationService;
  private final ConversationService conversationService;
  private final ChatHistoryService chatHistoryService;
  private final RagService ragService;
  private final QuestionDeduplicationGuard deduplicationGuard;

  public InterviewSessionService(
      InterviewQuestionBank questionBank,
      DocumentSummaryExtractor jdExtractor,
      SpeechMetricsAnalyzer metricsAnalyzer,
      OllamaInterviewClient ollamaClient,
      InterviewEvaluationService evaluationService,
      ConversationService conversationService,
      ChatHistoryService chatHistoryService,
      RagService ragService,
      QuestionDeduplicationGuard deduplicationGuard) {
    this.questionBank = questionBank;
    this.jdExtractor = jdExtractor;
    this.metricsAnalyzer = metricsAnalyzer;
    this.ollamaClient = ollamaClient;
    this.evaluationService = evaluationService;
    this.conversationService = conversationService;
    this.chatHistoryService = chatHistoryService;
    this.ragService = ragService;
    this.deduplicationGuard = deduplicationGuard;
  }

  public InterviewTurnResponse startSession(StartInterviewRequest req) {
    evictExpiredSessions();
    String industry = questionBank.normalizeIndustry(req.industry());
    String language = questionBank.normalizeLanguage(req.language());
    double speechRate = req.speechRate() != null ? req.speechRate() : 1.0;
    boolean bilingual = req.bilingualMode() != null && req.bilingualMode();

    List<String> jdBullets = mergeJdAndCvBullets(req.jdSummary(), req.cvProfile());
    List<String> cvSkills = extractCvSkills(req.cvProfile());
    List<CvProjectDto> cvProjects = extractCvProjects(req.cvProfile());

    List<FrameworkQuestion> bankQuestions = questionBank.getQuestions(industry, language);
    Map<String, CvProjectDto> projectByQuestionId = new LinkedHashMap<>();
    List<FrameworkQuestion> questions = buildSessionQuestions(
        industry, language, bankQuestions, cvProjects, projectByQuestionId);

    String sessionId = UUID.randomUUID().toString();
    Long conversationId = tryCreateConversation();

    // Gắn kho CV_JD đã lập chỉ mục ở bước setup vào đúng sessionId buổi phỏng vấn,
    // hoặc tự lập chỉ mục văn bản JD/CV người dùng dán tay trong textarea.
    boolean boundDraft = ragService.bindDraftCvSession(req.cvSessionId(), sessionId);
    if (!boundDraft && req.jdSummary() != null && !req.jdSummary().isBlank()) {
      ragService.indexCvForSession(sessionId, req.jdSummary(), "JD/CV dán trực tiếp", industry);
    }

    SessionState state = new SessionState(
        sessionId, conversationId, industry, language,
        speechRate, bilingual, jdBullets, cvSkills, cvProjects, projectByQuestionId, questions);
    sessions.put(sessionId, state);

    FrameworkQuestion firstQ = questions.get(0);
    CvProjectDto firstProject = projectByQuestionId.get(firstQ.id());
    if (firstProject != null) {
      state.exploitedProjectNames.add(firstProject.name());
    }

    String openingMessage = buildOpeningQuestion(state, firstQ);
    recordAskedQuestion(state, openingMessage);
    recordCurrentQuestionAssistantTurn(state, openingMessage);
    state.askedTopicSummaries.add(summarizeTopic(1, firstQ, firstProject));

    return new InterviewTurnResponse(
        sessionId,
        conversationId,
        firstQ.id(),
        state.currentQuestionIndex - 1,
        questions.size(),
        false,
        false,
        openingMessage,
        firstQ.vietnameseTranslation(),
        firstQ.hints(),
        null,
        firstProject != null ? "cv-project-bank" : "framework-bank",
        firstProject != null ? firstProject.name() : null,
        firstProject != null ? "Đối chiếu chi tiết CV" : null);
  }

  public InterviewTurnResponse submitAnswer(SubmitAnswerRequest req) {
    SessionState state = requireSession(req.sessionId());
    synchronized (state) {
      return submitAnswerLocked(state, req);
    }
  }

  private InterviewTurnResponse submitAnswerLocked(SessionState state, SubmitAnswerRequest req) {
    int totalQuestions = state.questions.size();

    // Nếu phiên đã hoàn tất, không bao giờ sinh thêm câu hỏi mới
    if (state.completed) {
      FrameworkQuestion lastQ = state.questions.get(totalQuestions - 1);
      return buildCompletedResponse(state, lastQ, null);
    }

    String answerText = req.answerText() == null ? "" : req.answerText().trim();
    if (answerText.isEmpty()) {
      throw new IllegalArgumentException("Câu trả lời không được để trống");
    }

    int duration = req.durationSeconds() != null ? Math.max(1, req.durationSeconds()) : 15;
    SpeechMetricsDto metrics = metricsAnalyzer.analyze(answerText, duration, state.language);

    FrameworkQuestion currentQ = state.questions.get(Math.min(state.currentQuestionIndex - 1, totalQuestions - 1));
    CvProjectDto currentProject = state.projectByQuestionId.get(currentQ.id());

    boolean repeatedCandidateAnswer = deduplicationGuard.isRepeatedCandidateAnswer(
        answerText, state.previousCandidateAnswers);

    recordAnswer(state, currentQ, answerText, metrics);
    state.previousCandidateAnswers.add(answerText);
    recordCurrentQuestionUserTurn(state, answerText);

    // =========================================================
    // QUY TẮC CHUYỂN TRẠNG THÁI BẮT BUỘC (KHÓA CỨNG BỞI JAVA)
    // =========================================================

    // Nhánh 1: Đang ở câu chính và CHƯA hỏi xoáy -> Bắt buộc hỏi ĐÚNG 1 nhịp hỏi xoáy
    if (!state.followUpUsedOnCurrentQuestion) {
      state.followUpUsedOnCurrentQuestion = true;

      // Truy xuất RAG dựa trên câu trả lời mới nhất + chủ đề hiện tại, loại trừ usedChunkIds
      RagContextResult ragCtx = ragService.retrieveForInterviewTurn(
          state.sessionId,
          state.industry,
          currentQ.questionText(),
          answerText,
          state.usedChunkIds);
      state.usedChunkIds.addAll(ragCtx.chunkIds());

      FollowUpAngle angle = nextFollowUpAngle(state, repeatedCandidateAnswer);
      OllamaInterviewClient.GenerationResult followUp = generateFollowUpWithGuard(
          state, currentQ, currentProject, answerText, angle, repeatedCandidateAnswer, ragCtx);

      recordAskedQuestion(state, followUp.text());
      recordCurrentQuestionAssistantTurn(state, followUp.text());
      trySaveHistory(state.conversationId, answerText, followUp.text());

      return new InterviewTurnResponse(
          state.sessionId,
          state.conversationId,
          currentQ.id(),
          state.currentQuestionIndex - 1,
          totalQuestions,
          true,
          false,
          followUp.text(),
          null,
          currentQ.hints(),
          metrics,
          followUp.modelUsed(),
          currentProject != null ? currentProject.name() : null,
          ragCtx.badgeLabel());
    }

    // Nhánh 2: Đã dùng nhịp hỏi xoáy trên câu hiện tại
    // 2a: Đã xong câu cuối (currentQuestionIndex == totalQuestions) -> Kết thúc phiên, KHÔNG sinh câu hỏi mới
    if (state.currentQuestionIndex >= totalQuestions) {
      state.completed = true;
      String closing = buildClosingMessage(state.language);
      trySaveHistory(state.conversationId, answerText, closing);
      return buildCompletedResponse(state, currentQ, metrics);
    }

    // 2b: Còn câu chính tiếp theo -> Tăng currentQuestionIndex, reset followUpUsedOnCurrentQuestion & cửa sổ chat
    state.currentQuestionIndex++;
    state.followUpUsedOnCurrentQuestion = false;
    state.currentQuestionMessages.clear();

    FrameworkQuestion nextQ = state.questions.get(state.currentQuestionIndex - 1);
    CvProjectDto nextProject = state.projectByQuestionId.get(nextQ.id());
    if (nextProject != null) {
      state.exploitedProjectNames.add(nextProject.name());
    }

    // Truy xuất RAG riêng cho câu hỏi mới + phần CV chưa khai thác, KHÔNG ghép câu hỏi/câu trả lời cũ
    String unexploitedCvHint = buildUnexploitedCvHint(state, nextProject);
    RagContextResult nextRagCtx = ragService.retrieveForNewMainQuestion(
        state.sessionId,
        state.industry,
        nextQ.questionText(),
        unexploitedCvHint,
        state.usedChunkIds);
    state.usedChunkIds.addAll(nextRagCtx.chunkIds());

    OllamaInterviewClient.GenerationResult nextTurn = generateTransitionWithGuard(
        state, nextQ, nextProject, answerText, repeatedCandidateAnswer, nextRagCtx);

    recordAskedQuestion(state, nextTurn.text());
    recordCurrentQuestionAssistantTurn(state, nextTurn.text());
    state.askedTopicSummaries.add(summarizeTopic(state.currentQuestionIndex, nextQ, nextProject));
    trySaveHistory(state.conversationId, answerText, nextTurn.text());

    return new InterviewTurnResponse(
        state.sessionId,
        state.conversationId,
        nextQ.id(),
        state.currentQuestionIndex - 1,
        totalQuestions,
        false,
        false,
        nextTurn.text(),
        nextQ.vietnameseTranslation(),
        nextQ.hints(),
        metrics,
        nextTurn.modelUsed(),
        nextProject != null ? nextProject.name() : null,
        nextRagCtx.badgeLabel());
  }

  public SessionStateSnapshot getSessionSnapshot(String sessionId) {
    SessionState state = requireSession(sessionId);
    return new SessionStateSnapshot(
        state.sessionId,
        state.currentQuestionIndex,
        state.questions.size(),
        state.followUpUsedOnCurrentQuestion,
        state.completed,
        List.copyOf(state.askedQuestions),
        Set.copyOf(state.usedChunkIds));
  }

  public InterviewReportDto evaluateSession(String sessionId) {
    SessionState state = requireSession(sessionId);
    InterviewReportDto report = evaluationService.evaluateSession(
        state.sessionId,
        state.industry,
        state.language,
        state.answeredEntries);
    state.lastReport = report;
    return report;
  }

  public InterviewReportDto retrySingleQuestion(RetryQuestionRequest req) {
    SessionState state = requireSession(req.sessionId());
    String answerText = req.answerText() == null ? "" : req.answerText().trim();
    if (answerText.isEmpty()) {
      throw new IllegalArgumentException("Câu trả lời luyện lại không được để trống");
    }

    FrameworkQuestion targetQ = state.questions.stream()
        .filter(q -> q.id().equals(req.questionId()))
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy câu hỏi cần luyện lại"));

    int duration = req.durationSeconds() != null ? Math.max(1, req.durationSeconds()) : 20;
    SpeechMetricsDto metrics = metricsAnalyzer.analyze(answerText, duration, state.language);
    AnsweredEntry updatedEntry = new AnsweredEntry(targetQ, answerText, metrics);

    boolean replaced = false;
    for (int i = 0; i < state.answeredEntries.size(); i++) {
      if (state.answeredEntries.get(i).question().id().equals(targetQ.id())) {
        state.answeredEntries.set(i, updatedEntry);
        replaced = true;
        break;
      }
    }
    if (!replaced) {
      state.answeredEntries.add(updatedEntry);
    }

    trySaveHistory(state.conversationId, "[Retry " + targetQ.id() + "] " + answerText, "Đã cập nhật câu trả lời luyện lại.");

    if (state.lastReport != null) {
      QuestionReviewDto newReview = evaluationService.evaluateSingleRetry(
          state.industry, state.language, updatedEntry);

      boolean reviewFound = false;
      List<QuestionReviewDto> updatedReviews = new ArrayList<>();
      for (QuestionReviewDto r : state.lastReport.questionReviews()) {
        if (r.questionId().equals(targetQ.id())) {
          updatedReviews.add(newReview);
          reviewFound = true;
        } else {
          updatedReviews.add(r);
        }
      }
      if (!reviewFound) {
        updatedReviews.add(newReview);
      }

      state.lastReport = evaluationService.recalculateReportAfterRetry(
          state.lastReport, state.answeredEntries, updatedReviews);
      return state.lastReport;
    }

    return evaluateSession(state.sessionId);
  }

  public String translateText(String text, String sourceLanguage) {
    if (text == null || text.isBlank()) {
      return "";
    }
    if ("vi-VN".equals(sourceLanguage)) {
      return text;
    }
    try {
      return ollamaClient.translateToVietnamese(text, sourceLanguage);
    } catch (Exception e) {
      return "Chưa thể dịch tự động (Ollama chưa kết nối). Nội dung gốc: " + text;
    }
  }

  public List<FrameworkQuestion> previewQuestions(String industry, String language) {
    return questionBank.getQuestions(industry, language);
  }

  // =========================================================
  // GENERATION + DEDUPLICATION GUARD (FOLLOW-UP & TRANSITION)
  // =========================================================

  private OllamaInterviewClient.GenerationResult generateFollowUpWithGuard(
      SessionState state,
      FrameworkQuestion currentQ,
      CvProjectDto currentProject,
      String candidateAnswer,
      FollowUpAngle primaryAngle,
      boolean repeatedCandidateAnswer,
      RagContextResult ragCtx) {

    String firstPrompt = buildFollowUpInstruction(
        state, currentQ, currentProject, primaryAngle, repeatedCandidateAnswer, ragCtx, false, null);

    try {
      List<Map<String, String>> messages = buildCurrentQuestionWindow(state, firstPrompt);
      OllamaInterviewClient.GenerationResult res = ollamaClient.generateInterviewTurn(
          messages, FOLLOWUP_TEMPERATURE, DEFAULT_REPEAT_PENALTY);

      if (res != null && res.text() != null && !res.text().isBlank()) {
        String candidateText = ensureRepeatNoticeIfNeeded(res.text(), state.language, repeatedCandidateAnswer);
        DuplicateCheckResult check = deduplicationGuard.checkRobotQuestion(candidateText, state.askedQuestions);
        if (!check.duplicate()) {
          return new OllamaInterviewClient.GenerationResult(candidateText, res.modelUsed());
        }

        // Trùng >= 0.55 hoặc trùng 6 từ đầu -> thử gọi lại Ollama TỐI ĐA 1 lần kèm lệnh ép đổi góc & cách diễn đạt
        FollowUpAngle retryAngle = nextFollowUpAngle(state, true);
        String retryPrompt = buildFollowUpInstruction(
            state, currentQ, currentProject, retryAngle, repeatedCandidateAnswer, ragCtx, true, res.text());
        List<Map<String, String>> retryMessages = buildCurrentQuestionWindow(state, retryPrompt);

        OllamaInterviewClient.GenerationResult retryRes = ollamaClient.generateInterviewTurn(
            retryMessages, RETRY_TEMPERATURE, RETRY_REPEAT_PENALTY);
        if (retryRes != null && retryRes.text() != null && !retryRes.text().isBlank()) {
          String retryCandidate = ensureRepeatNoticeIfNeeded(retryRes.text(), state.language, repeatedCandidateAnswer);
          DuplicateCheckResult retryCheck = deduplicationGuard.checkRobotQuestion(retryCandidate, state.askedQuestions);
          if (!retryCheck.duplicate()) {
            return new OllamaInterviewClient.GenerationResult(retryCandidate, retryRes.modelUsed());
          }
        }
      }
    } catch (Exception ignored) {
      // Fallback sang câu hỏi xoáy dự phòng theo góc hỏi khác
    }

    String fallbackText = buildNonDuplicateFallbackFollowUp(
        state, currentQ, currentProject, primaryAngle, repeatedCandidateAnswer);
    return new OllamaInterviewClient.GenerationResult(fallbackText, "fallback-dedup-guard");
  }

  private OllamaInterviewClient.GenerationResult generateTransitionWithGuard(
      SessionState state,
      FrameworkQuestion nextQ,
      CvProjectDto nextProject,
      String previousCandidateAnswer,
      boolean repeatedCandidateAnswer,
      RagContextResult ragCtx) {

    // Nếu ứng viên vừa gửi lại gần y hệt câu trả lời cũ (>80%), nhận xét thẳng và chuyển thẳng sang câu mới
    if (repeatedCandidateAnswer) {
      String directTransition = buildSafeTransitionFallback(state, nextQ, true);
      return new OllamaInterviewClient.GenerationResult(directTransition, "transition-repeat-pivot");
    }

    // Chỉ xin Ollama 1 câu chuyển tiếp ngắn (KHÔNG chứa câu hỏi), còn câu hỏi khung MỚI do Java ghép cứng
    // để qwen3:1.7b tuyệt đối không thể kéo ngược về chủ đề cũ hoặc tự bịa câu hỏi lặp.
    String firstPrompt = buildTransitionAckInstruction(state, nextQ, nextProject, ragCtx, false, null);

    try {
      List<Map<String, String>> messages = buildFreshTransitionMessages(firstPrompt, previousCandidateAnswer);
      OllamaInterviewClient.GenerationResult res = ollamaClient.generateInterviewTurn(
          messages, TRANSITION_TEMPERATURE, DEFAULT_REPEAT_PENALTY);

      String ack = sanitizeTransitionAck(res != null ? res.text() : null);
      String combined = combineTransition(ack, nextQ.questionText());
      if (isValidTransitionOutput(combined, nextQ, nextProject, state.askedQuestions)) {
        return new OllamaInterviewClient.GenerationResult(combined, res.modelUsed());
      }

      // Thử gọi lại Ollama tối đa 1 lần ép đổi hoàn toàn câu dẫn mở đầu
      String retryPrompt = buildTransitionAckInstruction(state, nextQ, nextProject, ragCtx, true, ack);
      List<Map<String, String>> retryMessages = buildFreshTransitionMessages(retryPrompt, previousCandidateAnswer);

      OllamaInterviewClient.GenerationResult retryRes = ollamaClient.generateInterviewTurn(
          retryMessages, RETRY_TEMPERATURE, RETRY_REPEAT_PENALTY);
      String retryAck = sanitizeTransitionAck(retryRes != null ? retryRes.text() : null);
      String retryCombined = combineTransition(retryAck, nextQ.questionText());
      if (isValidTransitionOutput(retryCombined, nextQ, nextProject, state.askedQuestions)) {
        return new OllamaInterviewClient.GenerationResult(retryCombined, retryRes.modelUsed());
      }
    } catch (Exception ignored) {
      // Fallback thẳng sang câu hỏi khung tiếp theo
    }

    String safeFallback = buildSafeTransitionFallback(state, nextQ, false);
    return new OllamaInterviewClient.GenerationResult(safeFallback, "fallback-framework-bank");
  }

  private String sanitizeTransitionAck(String rawAck) {
    if (rawAck == null || rawAck.isBlank()) {
      return "";
    }
    // Chỉ giữ tối đa 1 câu trần thuật ngắn, loại bỏ mọi câu có dấu hỏi để tránh ghép thành 2 câu hỏi
    String[] sentences = rawAck.trim().split("(?<=[.!?。！？])\\s+");
    for (String sentence : sentences) {
      String s = sentence.trim();
      if (s.isEmpty() || s.contains("?") || s.contains("？")) {
        continue;
      }
      if (s.length() > 140) {
        continue;
      }
      char lastChar = s.charAt(s.length() - 1);
      if (lastChar != '.' && lastChar != '!' && lastChar != '。' && lastChar != '！') {
        s = s + ".";
      }
      return s;
    }
    return "";
  }

  private String combineTransition(String ack, String nextQuestionText) {
    if (ack == null || ack.isBlank()) {
      return nextQuestionText;
    }
    return ack.trim() + " " + nextQuestionText.trim();
  }

  private boolean isValidTransitionOutput(
      String combined,
      FrameworkQuestion nextQ,
      CvProjectDto nextProject,
      List<String> askedQuestions) {
    if (combined == null || combined.isBlank()) {
      return false;
    }
    if (!combined.contains(nextQ.questionText())) {
      return false;
    }
    if (nextProject != null
        && !combined.toLowerCase(Locale.ROOT).contains(nextProject.name().toLowerCase(Locale.ROOT))) {
      return false;
    }
    return !deduplicationGuard.checkRobotQuestion(combined, askedQuestions).duplicate();
  }

  private String buildFollowUpInstruction(
      SessionState state,
      FrameworkQuestion currentQ,
      CvProjectDto currentProject,
      FollowUpAngle angle,
      boolean repeatedCandidateAnswer,
      RagContextResult ragCtx,
      boolean forceRephrase,
      String rejectedDraft) {

    StringBuilder sb = new StringBuilder();
    sb.append(buildLiveSystemPrompt(state));

    if (currentProject != null) {
      sb.append("\nActive CV Project (stay strictly grounded in this project):\n")
          .append(formatCompactProjectContext(currentProject));
    }

    if (ragCtx != null && ragCtx.hasContext()) {
      sb.append("\n\n").append(ragCtx.promptBlock());
    }

    sb.append("\n\nCurrent turn: Follow-up on Question ")
        .append(state.currentQuestionIndex).append("/").append(state.questions.size())
        .append(" (this is the ONLY follow-up for this topic).");

    sb.append("\nSelected follow-up angle [").append(angle.code).append("]: ").append(angle.directive);

    if (repeatedCandidateAnswer) {
      sb.append("\nIMPORTANT: The candidate's latest answer is >80% identical to an earlier answer and adds no new details. "
          + "Directly and politely point out in 1 short sentence that the answer has not added new details, "
          + "then immediately pivot the single question to a completely different angle: ")
          .append(angle.directive);
    } else {
      sb.append("\nTask: React directly to a specific detail or gap in the candidate's latest answer in 1 short sentence, "
          + "then ask ONE sharp follow-up question strictly using the selected angle above. "
          + "Reference topic: ").append(currentQ.questionText());
    }

    if (forceRephrase) {
      sb.append("\nRETRY OVERRIDE: Your previous draft was TOO SIMILAR to an already asked question. "
          + "Completely change the sentence structure, opening words, and probing angle.");
      if (rejectedDraft != null && !rejectedDraft.isBlank()) {
        sb.append(" Rejected draft (DO NOT reuse): \"").append(rejectedDraft).append("\"");
      }
    }

    return sb.toString();
  }

  private String buildTransitionAckInstruction(
      SessionState state,
      FrameworkQuestion nextQ,
      CvProjectDto nextProject,
      RagContextResult ragCtx,
      boolean forceRephrase,
      String rejectedDraft) {

    StringBuilder sb = new StringBuilder();
    sb.append(buildLiveSystemPrompt(state));

    if (!state.askedTopicSummaries.isEmpty()) {
      sb.append("\nAlready covered topics (DO NOT ask about these again): ")
          .append(String.join(" ; ", state.askedTopicSummaries));
    }

    if (nextProject != null) {
      sb.append("\nUpcoming NEW CV project: ").append(nextProject.name());
    }

    if (ragCtx != null && ragCtx.hasContext()) {
      sb.append("\n\n").append(ragCtx.promptBlock());
    }

    sb.append("\n\nCurrent turn: Write ONLY ONE very short polite acknowledgement sentence (8-18 words) "
        + "closing the candidate's previous answer before moving to Question ")
        .append(state.currentQuestionIndex).append("/").append(state.questions.size())
        .append(".\nSTRICT: Do NOT ask any question and do NOT include '?'. Do NOT repeat the upcoming question.");

    if (forceRephrase) {
      sb.append("\nRETRY OVERRIDE: Use completely fresh opening words sharing ZERO words with previous openings.");
      if (rejectedDraft != null && !rejectedDraft.isBlank()) {
        sb.append(" Rejected draft: \"").append(rejectedDraft).append("\"");
      }
    }

    return sb.toString();
  }

  private FollowUpAngle nextFollowUpAngle(SessionState state, boolean forceAdvance) {
    FollowUpAngle[] angles = FollowUpAngle.values();
    int idx = state.followUpAngleCursor % angles.length;
    if (forceAdvance) {
      idx = (idx + 1) % angles.length;
    }
    state.followUpAngleCursor = (idx + 1) % angles.length;
    return angles[idx];
  }

  private String buildNonDuplicateFallbackFollowUp(
      SessionState state,
      FrameworkQuestion currentQ,
      CvProjectDto currentProject,
      FollowUpAngle preferredAngle,
      boolean repeatedCandidateAnswer) {

    FollowUpAngle[] angles = FollowUpAngle.values();
    int startIdx = preferredAngle.ordinal();
    String repeatPrefix = repeatedCandidateAnswer ? buildRepeatNoticePrefix(state.language) : "";

    for (int offset = 0; offset < angles.length; offset++) {
      FollowUpAngle candidateAngle = angles[(startIdx + offset) % angles.length];
      String candidate = repeatPrefix + buildAngleFallbackQuestion(
          state.language, currentProject, candidateAngle);
      if (!deduplicationGuard.checkRobotQuestion(candidate, state.askedQuestions).duplicate()) {
        return candidate;
      }
    }

    String bankFollowUp = repeatPrefix + currentQ.followUpPrompt();
    if (!deduplicationGuard.checkRobotQuestion(bankFollowUp, state.askedQuestions).duplicate()) {
      return bankFollowUp;
    }

    // Lưới an toàn cuối cùng: luôn tạo câu khác biệt hoàn toàn về cấu trúc mở đầu
    return repeatPrefix + buildAngleFallbackQuestion(
        state.language, currentProject, angles[(startIdx + 2) % angles.length]);
  }

  private String buildSafeTransitionFallback(
      SessionState state,
      FrameworkQuestion nextQ,
      boolean repeatedCandidateAnswer) {
    String prefix = repeatedCandidateAnswer ? buildRepeatMoveOnPrefix(state.language) : "";
    String candidate = prefix + nextQ.questionText();
    if (!deduplicationGuard.checkRobotQuestion(candidate, state.askedQuestions).duplicate()) {
      return candidate;
    }
    return nextQ.questionText();
  }

  private String ensureRepeatNoticeIfNeeded(String text, String language, boolean repeatedCandidateAnswer) {
    if (!repeatedCandidateAnswer || text == null || text.isBlank()) {
      return text;
    }
    String lower = text.toLowerCase(Locale.ROOT);
    boolean alreadyMentionsRepeat = lower.contains("lặp")
        || lower.contains("trùng")
        || lower.contains("giống")
        || lower.contains("chưa bổ sung")
        || lower.contains("chi tiết mới")
        || lower.contains("repeat")
        || lower.contains("same")
        || lower.contains("new detail")
        || lower.contains("同じ")
        || lower.contains("같");
    return alreadyMentionsRepeat ? text : buildRepeatNoticePrefix(language) + text;
  }

  private String buildRepeatNoticePrefix(String language) {
    return switch (language) {
      case "en-US" -> "Your latest answer repeats your earlier point without adding new details, so let us look from a different angle. ";
      case "ja-JP" -> "先ほどとほぼ同じ内容で新しい詳細が加わっていないため、別の観点から伺います。";
      case "ko-KR" -> "방금 답변이 이전 내용과 거의 같아 새로운 구체 정보가 보이지 않네요. 다른 각도에서 여쭤보겠습니다. ";
      default -> "Câu trả lời vừa rồi gần như lặp lại ý trước và chưa bổ sung chi tiết mới, nên tôi sẽ chuyển sang một góc hỏi khác. ";
    };
  }

  private String buildRepeatMoveOnPrefix(String language) {
    return switch (language) {
      case "en-US" -> "Since no new details were added on the previous point, let us move directly to the next topic. ";
      case "ja-JP" -> "新しい詳細が追加されなかったため、次のテーマへ進みます。";
      case "ko-KR" -> "이전 주제에 새로운 내용이 추가되지 않아 바로 다음 질문으로 넘어가겠습니다. ";
      default -> "Vì câu trả lời vừa rồi chưa bổ sung thêm chi tiết mới, chúng ta chuyển thẳng sang chủ đề tiếp theo nhé. ";
    };
  }

  private String buildAngleFallbackQuestion(String language, CvProjectDto project, FollowUpAngle angle) {
    String targetVi = project != null ? "dự án \"" + project.name() + "\"" : "tình huống bạn vừa nêu";
    String targetEn = project != null ? "project \"" + project.name() + "\"" : "the case you just described";
    String targetJa = project != null ? "プロジェクト「" + project.name() + "」" : "今のお話";
    String targetKo = project != null ? "프로젝트 \"" + project.name() + "\"" : "방금 말씀하신 사례";

    return switch (language) {
      case "en-US" -> switch (angle) {
        case CHALLENGE_GAP -> "One part still sounds vague in " + targetEn
            + ": which exact decision did you make yourself rather than following the team?";
        case CONCRETE_BUG -> "Tell me about one real failure or unexpected edge case you hit in " + targetEn
            + ", and how you traced its root cause.";
        case ARCHITECTURE_TRADEOFF -> "What alternative design did you reject in " + targetEn
            + ", and what concrete trade-off made your chosen approach better?";
        case REAL_METRICS -> "What hard numbers, latency targets, or before-and-after metrics verified your work in "
            + targetEn + "?";
      };
      case "ja-JP" -> switch (angle) {
        case CHALLENGE_GAP -> targetJa + "について、チーム全体ではなくあなた自身が直接判断し実装した具体的な箇所はどこですか？";
        case CONCRETE_BUG -> targetJa + "で実際に発生した想定外の不具合や障害を一つ挙げ、原因特定の流れを教えてください。";
        case ARCHITECTURE_TRADEOFF -> targetJa + "で別の案ではなくその設計を選んだ理由と、考慮したトレードオフは何ですか？";
        case REAL_METRICS -> targetJa + "の成果を裏付ける具体的な数値や改善前後の計測結果を教えてください。";
      };
      case "ko-KR" -> switch (angle) {
        case CHALLENGE_GAP -> targetKo + "에서 팀 전체가 아니라 본인이 직접 결정하고 책임진 핵심 부분은 정확히 무엇이었나요?";
        case CONCRETE_BUG -> targetKo + "를 진행하며 실제로 겪은 까다로운 장애나 예외 상황 하나와 원인 추적 과정을 말씀해 주세요.";
        case ARCHITECTURE_TRADEOFF -> targetKo + "에서 다른 대안 대신 현재 구조를 선택한 결정적 트레이드오프는 무엇이었나요?";
        case REAL_METRICS -> targetKo + "의 효과를 검증한 구체적인 수치나 전후 성능 비교 결과가 있다면 말씀해 주세요.";
      };
      default -> switch (angle) {
        case CHALLENGE_GAP -> "Điểm tôi thấy còn khá chung chung ở " + targetVi
            + " là vai trò trực tiếp của bạn: phần quyết định hoặc xử lý nào hoàn toàn do chính bạn tự làm?";
        case CONCRETE_BUG -> "Khi thực hiện " + targetVi
            + ", sự cố hoặc lỗi cụ thể nào từng khiến hệ thống trục trặc và bạn đã gỡ từng bước ra sao?";
        case ARCHITECTURE_TRADEOFF -> "Ở " + targetVi
            + ", bạn từng cân nhắc phương án thiết kế nào khác và vì sao chấp nhận đánh đổi theo hướng hiện tại?";
        case REAL_METRICS -> "Với " + targetVi
            + ", bạn đã đo kết quả thực tế bằng con số cụ thể nào trước và sau khi triển khai?";
      };
    };
  }

  // =========================================================
  // PROMPT & WINDOW MANAGEMENT (ANTI-PARROTING)
  // =========================================================

  private List<Map<String, String>> buildCurrentQuestionWindow(SessionState state, String systemPrompt) {
    List<Map<String, String>> out = new ArrayList<>();
    out.add(Map.of("role", "system", "content", systemPrompt));
    int start = Math.max(0, state.currentQuestionMessages.size() - MAX_FOLLOWUP_WINDOW_MESSAGES);
    out.addAll(state.currentQuestionMessages.subList(start, state.currentQuestionMessages.size()));
    return out;
  }

  private List<Map<String, String>> buildFreshTransitionMessages(String systemPrompt, String lastUserAnswer) {
    List<Map<String, String>> out = new ArrayList<>();
    out.add(Map.of("role", "system", "content", systemPrompt));
    String clipped = lastUserAnswer == null ? "" : lastUserAnswer.trim();
    if (clipped.length() > 260) {
      clipped = clipped.substring(0, 260) + "...";
    }
    if (!clipped.isEmpty()) {
      out.add(Map.of("role", "user", "content", clipped));
    }
    return out;
  }

  private String buildLiveSystemPrompt(SessionState state) {
    String langRule = switch (state.language) {
      case "en-US" -> "Reply ONLY in polite, natural English.";
      case "ja-JP" -> "Reply ONLY in polite Japanese (です・ます調).";
      case "ko-KR" -> "Reply ONLY in polite formal Korean (존댓말).";
      default -> "Chỉ trả lời bằng Tiếng Việt lịch sự, xưng 'tôi' và gọi ứng viên là 'bạn'.";
    };

    String jdContext = state.jdBullets.isEmpty()
        ? ""
        : "\nCandidate JD/CV highlights: " + String.join(" | ", state.jdBullets);

    StringBuilder antiRepeatBlock = new StringBuilder();
    if (!state.askedQuestions.isEmpty()) {
      int start = Math.max(0, state.askedQuestions.size() - MAX_ASKED_IN_PROMPT);
      List<String> recentAsked = state.askedQuestions.subList(start, state.askedQuestions.size());
      antiRepeatBlock.append("\nTUYỆT ĐỐI KHÔNG hỏi lại ý đã hỏi trong danh sách sau:\n");
      for (int i = 0; i < recentAsked.size(); i++) {
        antiRepeatBlock.append(i + 1).append(". ").append(recentAsked.get(i)).append('\n');
      }

      String latestAsked = state.askedQuestions.get(state.askedQuestions.size() - 1);
      String forbiddenOpening = deduplicationGuard.extractOpeningPhrase(latestAsked, 6);
      antiRepeatBlock.append("CẤM lặp lại cùng cụm mở đầu câu như lượt trước");
      if (!forbiddenOpening.isBlank()) {
        antiRepeatBlock.append(" (KHÔNG bắt đầu bằng: \"").append(forbiddenOpening).append("\")");
      }
      antiRepeatBlock.append(". CẤM nhại các cụm mở đầu sáo rỗng lặp lại như \"Bạn có thể chia sẻ thêm về...\" nếu đã dùng.");
    }

    return "/no_think\n"
        + "You are LingoPrep conducting a " + formatDomainLabel(state.industry, "en-US") + " job interview.\n"
        + langRule + "\n"
        + "Tone: neutral, professional recruiter going straight into domain expertise and real CV projects.\n"
        + "Constraints: Max 2-3 short spoken sentences. Ask exactly ONE question. Plain text only, no markdown, no emojis."
        + jdContext
        + antiRepeatBlock;
  }

  // =========================================================
  // SESSION QUESTIONS & CV CONTEXT HELPERS
  // =========================================================

  private List<String> mergeJdAndCvBullets(String jdSummary, CvProfileDto cvProfile) {
    Set<String> merged = new LinkedHashSet<>();
    if (jdSummary != null && !jdSummary.isBlank()) {
      merged.addAll(jdExtractor.extractKeyBullets(jdSummary, 7));
    }
    if (cvProfile != null && cvProfile.summaryBullets() != null) {
      for (String bullet : cvProfile.summaryBullets()) {
        if (bullet != null && !bullet.isBlank() && merged.size() < 7) {
          merged.add(bullet.trim());
        }
      }
    }
    return new ArrayList<>(merged);
  }

  private List<String> extractCvSkills(CvProfileDto cvProfile) {
    if (cvProfile == null || cvProfile.coreSkills() == null) {
      return List.of();
    }
    return cvProfile.coreSkills().stream()
        .filter(s -> s != null && !s.isBlank())
        .map(String::trim)
        .limit(8)
        .toList();
  }

  private List<CvProjectDto> extractCvProjects(CvProfileDto cvProfile) {
    if (cvProfile == null || cvProfile.projects() == null) {
      return List.of();
    }
    return cvProfile.projects().stream()
        .filter(p -> p != null && p.name() != null && !p.name().isBlank())
        .limit(3)
        .toList();
  }

  /**
   * Xây dựng 4 câu hỏi khung tách biệt chủ đề:
   * - Nếu CV có >= 2 dự án khác nhau: Q1 = dự án 1, Q2 = dự án 2, Q3-Q4 = câu 3 & 4 ngân hàng khung.
   * - Nếu CV có đúng 1 dự án: Q1 = dự án 1, Q2-Q4 = câu 2, 3, 4 ngân hàng khung (tránh lặp cùng 1 dự án).
   */
  private List<FrameworkQuestion> buildSessionQuestions(
      String industry,
      String language,
      List<FrameworkQuestion> bankQuestions,
      List<CvProjectDto> cvProjects,
      Map<String, CvProjectDto> projectByQuestionId) {

    if (cvProjects == null || cvProjects.isEmpty()) {
      return bankQuestions;
    }

    List<FrameworkQuestion> tailored = new ArrayList<>();
    CvProjectDto primaryProject = cvProjects.get(0);
    FrameworkQuestion cvQ1 = buildCvProjectQuestion(industry, language, primaryProject, 1, "ownership");
    tailored.add(cvQ1);
    projectByQuestionId.put(cvQ1.id(), primaryProject);

    if (cvProjects.size() >= 2) {
      CvProjectDto secondProject = cvProjects.get(1);
      FrameworkQuestion cvQ2 = buildCvProjectQuestion(industry, language, secondProject, 2, "challenge_tradeoff");
      tailored.add(cvQ2);
      projectByQuestionId.put(cvQ2.id(), secondProject);

      if (bankQuestions.size() >= 4) {
        tailored.add(bankQuestions.get(2));
        tailored.add(bankQuestions.get(3));
      } else {
        for (int i = 0; i < bankQuestions.size() && tailored.size() < 4; i++) {
          tailored.add(bankQuestions.get(i));
        }
      }
      return tailored;
    }

    // Đúng 1 dự án CV: bổ sung các câu 2, 3, 4 của ngân hàng để mỗi câu là một chủ đề hoàn toàn khác
    if (bankQuestions.size() >= 4) {
      tailored.add(bankQuestions.get(1));
      tailored.add(bankQuestions.get(2));
      tailored.add(bankQuestions.get(3));
    } else {
      for (int i = 0; i < bankQuestions.size() && tailored.size() < 4; i++) {
        tailored.add(bankQuestions.get(i));
      }
    }
    return tailored;
  }

  private String buildUnexploitedCvHint(SessionState state, CvProjectDto nextProject) {
    StringBuilder sb = new StringBuilder();
    if (nextProject != null) {
      sb.append(nextProject.name()).append(' ');
      if (nextProject.techStack() != null) sb.append(nextProject.techStack()).append(' ');
      if (nextProject.highlight() != null) sb.append(nextProject.highlight()).append(' ');
      return sb.toString().trim();
    }

    for (CvProjectDto p : state.cvProjects) {
      if (!state.exploitedProjectNames.contains(p.name())) {
        sb.append(p.name()).append(' ');
        if (p.techStack() != null) sb.append(p.techStack()).append(' ');
      }
    }
    if (!state.cvSkills.isEmpty()) {
      sb.append(String.join(" ", state.cvSkills));
    }
    return sb.toString().trim();
  }

  private FrameworkQuestion buildCvProjectQuestion(
      String industry,
      String language,
      CvProjectDto project,
      int slot,
      String mode) {

    String id = "cv-proj-" + slot;
    String name = project.name().trim();
    String tech = (project.techStack() != null && !project.techStack().isBlank())
        ? project.techStack().trim()
        : "";
    String techPhraseVi = tech.isEmpty() ? "" : " sử dụng " + tech;
    String techPhraseEn = tech.isEmpty() ? "" : " using " + tech;
    String techPhraseJa = tech.isEmpty() ? "" : "（" + tech + "使用）";
    String techPhraseKo = tech.isEmpty() ? "" : "(" + tech + " 사용)";

    boolean isFirstAngle = "ownership".equals(mode);

    String questionText = switch (language) {
      case "en-US" -> isFirstAngle
          ? "In your CV project \"" + name + "\"" + techPhraseEn
              + ", which exact part did you personally own and build end-to-end?"
          : "Regarding your project \"" + name + "\"" + techPhraseEn
              + ", what was the toughest technical or design trade-off you faced, and how did you verify the result?";
      case "ja-JP" -> isFirstAngle
          ? "履歴書にあるプロジェクト「" + name + "」" + techPhraseJa
              + "では、あなたが直接担当した範囲と具体的な実装内容を教えていただけますか？"
          : "プロジェクト「" + name + "」" + techPhraseJa
              + "で直面した最も難しい課題や技術選定の判断と、その結果を具体的に教えてください。";
      case "ko-KR" -> isFirstAngle
          ? "이력서에 기재된 프로젝트 \"" + name + "\"" + techPhraseKo
              + "에서 본인이 직접 맡아 구현한 핵심 부분은 무엇인가요?"
          : "프로젝트 \"" + name + "\"" + techPhraseKo
              + "를 진행하면서 가장 어려웠던 문제나 기술 선택의 이유, 그리고 검증 결과를 말씀해 주세요.";
      default -> isFirstAngle
          ? "Trong dự án \"" + name + "\"" + techPhraseVi
              + " bạn ghi trong CV, phần việc cụ thể nào là do chính bạn trực tiếp đảm nhận và triển khai?"
          : "Với dự án \"" + name + "\"" + techPhraseVi
              + ", bài toán kỹ thuật hoặc đánh đổi thiết kế nào khiến bạn phải cân nhắc nhiều nhất và kết quả đo được ra sao?";
    };

    String viTranslation = isFirstAngle
        ? "Trong dự án \"" + name + "\"" + techPhraseVi + ", phần nào bạn trực tiếp đảm nhận và triển khai?"
        : "Trong dự án \"" + name + "\"" + techPhraseVi + ", vấn đề khó nhất hoặc đánh đổi công nghệ bạn đã xử lý là gì và kết quả ra sao?";

    List<String> hints = isFirstAngle
        ? List.of(
            "Tách rõ phần bạn tự làm với phần của các thành viên khác trong " + name,
            "Nêu kiến trúc hoặc luồng xử lý chính" + (tech.isEmpty() ? "" : " với " + tech),
            "Chốt bằng 1 số liệu kết quả hoặc mức cải thiện cụ thể")
        : List.of(
            "Mô tả triệu chứng lỗi khó hoặc bài toán cần tối ưu trong " + name,
            "Giải thích lý do chọn hướng xử lý hiện tại thay vì phương án khác",
            "Nêu cách kiểm chứng và số liệu đo được sau khi hoàn thành");

    String followUp = buildAngleFallbackQuestion(language, project, FollowUpAngle.REAL_METRICS);
    String sample = "Trong dự án " + name + techPhraseVi
        + ", tôi trực tiếp phụ trách phần xử lý lõi và tối ưu hiệu năng. Khi gặp nút thắt về tốc độ phản hồi, tôi đối chiếu hai phương án thiết kế, chọn giải pháp gọn dễ bảo trì hơn và kiểm thử tải thực tế, giúp giảm thời gian phản hồi đáng kể.";

    return new FrameworkQuestion(id, industry, language, questionText, viTranslation, hints, followUp, sample);
  }

  private String formatCompactProjectContext(CvProjectDto p) {
    StringBuilder sb = new StringBuilder();
    sb.append("- Project: ").append(p.name()).append('\n');
    if (p.role() != null && !p.role().isBlank()) {
      sb.append("- Role: ").append(p.role()).append('\n');
    }
    if (p.techStack() != null && !p.techStack().isBlank()) {
      sb.append("- Tech stack: ").append(p.techStack()).append('\n');
    }
    if (p.highlight() != null && !p.highlight().isBlank()) {
      sb.append("- Highlight: ").append(p.highlight());
    }
    return sb.toString();
  }

  private String summarizeTopic(int qNum, FrameworkQuestion q, CvProjectDto project) {
    if (project != null) {
      return "Q" + qNum + " (CV project: " + project.name() + ")";
    }
    String shortText = q.questionText();
    if (shortText.length() > 70) {
      shortText = shortText.substring(0, 70) + "...";
    }
    return "Q" + qNum + " (" + shortText + ")";
  }

  private InterviewTurnResponse buildCompletedResponse(
      SessionState state,
      FrameworkQuestion lastQ,
      SpeechMetricsDto metrics) {
    String closing = buildClosingMessage(state.language);
    return new InterviewTurnResponse(
        state.sessionId,
        state.conversationId,
        lastQ.id(),
        state.questions.size() - 1,
        state.questions.size(),
        false,
        true,
        closing,
        "Đã hoàn tất buổi phỏng vấn. Bạn có thể bấm \"Kết thúc & chấm điểm\" để xem báo cáo STAR chi tiết.",
        List.of(),
        metrics,
        "session-complete",
        null,
        null);
  }

  private String buildOpeningQuestion(SessionState state, FrameworkQuestion firstQ) {
    boolean isGeneral = "GENERAL".equals(state.industry);
    String domainLabel = formatDomainLabel(state.industry, state.language);

    String greeting = switch (state.language) {
      case "en-US" -> isGeneral
          ? "Hello, let's begin the interview. "
          : "Hello, let's begin the " + domainLabel + " interview. ";
      case "ja-JP" -> isGeneral
          ? "こんにちは、面接を始めましょう。"
          : "こんにちは、" + domainLabel + "の面接を始めましょう。";
      case "ko-KR" -> isGeneral
          ? "안녕하세요, 면접을 시작하겠습니다. "
          : "안녕하세요, " + domainLabel + " 면접을 시작하겠습니다. ";
      default -> isGeneral
          ? "Chào bạn, chúng ta bắt đầu buổi phỏng vấn nhé. "
          : "Chào bạn, chúng ta bắt đầu buổi phỏng vấn lĩnh vực " + domainLabel + " nhé. ";
    };
    return greeting + firstQ.questionText();
  }

  private String formatDomainLabel(String industry, String language) {
    String norm = industry == null ? "GENERAL" : industry.trim().toUpperCase(Locale.ROOT);
    return switch (language) {
      case "en-US" -> switch (norm) {
        case "IT" -> "IT & Software Engineering";
        case "MARKETING" -> "Marketing & Sales";
        case "ADMIN_CS" -> "Administration & Customer Service";
        default -> "general";
      };
      case "ja-JP" -> switch (norm) {
        case "IT" -> "IT・開発";
        case "MARKETING" -> "マーケティング・営業";
        case "ADMIN_CS" -> "事務・カスタマーサポート";
        default -> "総合";
      };
      case "ko-KR" -> switch (norm) {
        case "IT" -> "IT·개발";
        case "MARKETING" -> "마케팅·영업";
        case "ADMIN_CS" -> "행정·고객지원";
        default -> "종합";
      };
      default -> switch (norm) {
        case "IT" -> "IT / Lập trình";
        case "MARKETING" -> "Kinh doanh / Marketing";
        case "ADMIN_CS" -> "Hành chính / CSKH";
        default -> "tổng hợp";
      };
    };
  }

  private String buildClosingMessage(String language) {
    return switch (language) {
      case "en-US" -> "Thank you for completing all four questions today. Your interview session is complete—click Finish & Score to view your STAR report.";
      case "ja-JP" -> "全4問へのご回答ありがとうございました。本日の模擬面接は以上です。結果レポートをご確認ください。";
      case "ko-KR" -> "4가지 질문에 모두 답변해 주셔서 감사합니다. 면접이 완료되었으니 지금 바로 STAR 평가 리포트를 확인해 보세요.";
      default -> "Cảm ơn bạn đã hoàn thành trọn vẹn 4 câu hỏi hôm nay. Buổi phỏng vấn đã hoàn tất, hãy bấm Kết thúc & chấm điểm để xem báo cáo STAR chi tiết.";
    };
  }

  private void recordAnswer(
      SessionState state,
      FrameworkQuestion question,
      String answerText,
      SpeechMetricsDto metrics) {
    for (int i = 0; i < state.answeredEntries.size(); i++) {
      AnsweredEntry existing = state.answeredEntries.get(i);
      if (existing.question().id().equals(question.id())) {
        String merged = existing.answerText() + " " + answerText;
        int mergedDur = existing.metrics().durationSeconds() + metrics.durationSeconds();
        SpeechMetricsDto mergedMetrics = metricsAnalyzer.analyze(merged, mergedDur, state.language);
        state.answeredEntries.set(i, new AnsweredEntry(question, merged, mergedMetrics));
        return;
      }
    }
    state.answeredEntries.add(new AnsweredEntry(question, answerText, metrics));
  }

  private void recordAskedQuestion(SessionState state, String text) {
    if (text != null && !text.isBlank()) {
      state.askedQuestions.add(text.trim());
    }
  }

  private void recordCurrentQuestionUserTurn(SessionState state, String text) {
    state.currentQuestionMessages.add(Map.of("role", "user", "content", text));
  }

  private void recordCurrentQuestionAssistantTurn(SessionState state, String text) {
    state.currentQuestionMessages.add(Map.of("role", "assistant", "content", text));
  }

  private SessionState requireSession(String sessionId) {
    evictExpiredSessions();
    if (sessionId == null || !sessions.containsKey(sessionId)) {
      throw new IllegalArgumentException("Phiên phỏng vấn không tồn tại hoặc đã hết hạn. Vui lòng bắt đầu phiên mới.");
    }
    SessionState state = sessions.get(sessionId);
    state.lastAccessedAt = System.currentTimeMillis();
    return state;
  }

  private void evictExpiredSessions() {
    long cutoff = System.currentTimeMillis() - SESSION_TTL_MS;
    List<String> expiredIds = sessions.entrySet().stream()
        .filter(entry -> entry.getValue().lastAccessedAt < cutoff)
        .map(Map.Entry::getKey)
        .toList();
    for (String expiredId : expiredIds) {
      sessions.remove(expiredId);
      ragService.clearSessionCv(expiredId);
    }
    if (sessions.size() > MAX_ACTIVE_SESSIONS) {
      sessions.entrySet().stream()
          .sorted((a, b) -> Long.compare(a.getValue().lastAccessedAt, b.getValue().lastAccessedAt))
          .limit(sessions.size() - MAX_ACTIVE_SESSIONS)
          .map(Map.Entry::getKey)
          .toList()
          .forEach(id -> {
            sessions.remove(id);
            ragService.clearSessionCv(id);
          });
    }
  }

  private Long tryCreateConversation() {
    try {
      return conversationService.createConversation();
    } catch (Exception ignored) {
      return null;
    }
  }

  private void trySaveHistory(Long conversationId, String question, String answer) {
    if (conversationId == null) return;
    try {
      chatHistoryService.saveChatHistory(conversationId, question, answer);
    } catch (Exception ignored) {
      // Không chặn phiên phỏng vấn nếu DB tạm thời chưa chạy
    }
  }
}
