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
import vn.websiteRobot.Service.rag.RagModels.RagContextResult;
import vn.websiteRobot.Service.rag.RagService;

/**
 * Điều phối trạng thái buổi phỏng vấn trực tiếp:
 * - Bối cảnh (ngành, cấp độ, tính cách, 4 ngôn ngữ, 5-7 gạch đầu dòng JD/CV).
 * - Hỏi xoáy 1 nhịp khi câu trả lời ngắn/chung chung rồi mới chuyển câu khung kế tiếp.
 * - Giới hạn tối đa 8 lượt hội thoại gần nhất gửi lên model "interview-bot".
 */
@Service
public class InterviewSessionService {

  // Tối đa 4 cặp hỏi-đáp (8 tin nhắn gần nhất) để giữ KV cache gọn trên máy 8 GB RAM
  private static final int MAX_RECENT_TURNS = 4;
  private static final long SESSION_TTL_MS = 2 * 60 * 60 * 1000L; // 2 giờ
  private static final int MAX_ACTIVE_SESSIONS = 200;

  private static final class SessionState {
    final String sessionId;
    final Long conversationId;
    final String industry;
    final String level;
    final String language;
    final String personality;
    final double speechRate;
    final boolean bilingualMode;
    final List<String> jdBullets;
    final List<String> cvSkills;
    final List<CvProjectDto> cvProjects;
    final Map<String, CvProjectDto> projectByQuestionId;
    final List<FrameworkQuestion> questions;

    int currentIndex = 0;
    int followUpCountForCurrent = 0;
    boolean completed = false;
    volatile long lastAccessedAt = System.currentTimeMillis();
    final List<Map<String, String>> recentMessages = new ArrayList<>();
    final List<AnsweredEntry> answeredEntries = new ArrayList<>();
    InterviewReportDto lastReport;

    SessionState(
        String sessionId,
        Long conversationId,
        String industry,
        String level,
        String language,
        String personality,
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
      this.level = level;
      this.language = language;
      this.personality = personality;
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

  public InterviewSessionService(
      InterviewQuestionBank questionBank,
      DocumentSummaryExtractor jdExtractor,
      SpeechMetricsAnalyzer metricsAnalyzer,
      OllamaInterviewClient ollamaClient,
      InterviewEvaluationService evaluationService,
      ConversationService conversationService,
      ChatHistoryService chatHistoryService,
      RagService ragService) {
    this.questionBank = questionBank;
    this.jdExtractor = jdExtractor;
    this.metricsAnalyzer = metricsAnalyzer;
    this.ollamaClient = ollamaClient;
    this.evaluationService = evaluationService;
    this.conversationService = conversationService;
    this.chatHistoryService = chatHistoryService;
    this.ragService = ragService;
  }

  public InterviewTurnResponse startSession(StartInterviewRequest req) {
    evictExpiredSessions();
    String industry = questionBank.normalizeIndustry(req.industry());
    String level = normalizeLevel(req.level());
    String language = questionBank.normalizeLanguage(req.language());
    String personality = normalizePersonality(req.personality());
    double speechRate = req.speechRate() != null ? req.speechRate() : 1.0;
    boolean bilingual = req.bilingualMode() != null && req.bilingualMode();

    List<String> jdBullets = mergeJdAndCvBullets(req.jdSummary(), req.cvProfile());
    List<String> cvSkills = extractCvSkills(req.cvProfile());
    List<CvProjectDto> cvProjects = extractCvProjects(req.cvProfile());

    List<FrameworkQuestion> bankQuestions = questionBank.getQuestions(industry, language, level);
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
        sessionId, conversationId, industry, level, language, personality,
        speechRate, bilingual, jdBullets, cvSkills, cvProjects, projectByQuestionId, questions);
    sessions.put(sessionId, state);

    FrameworkQuestion firstQ = questions.get(0);
    CvProjectDto firstProject = projectByQuestionId.get(firstQ.id());
    String openingMessage = buildOpeningQuestion(state, firstQ);
    recordAssistantTurn(state, openingMessage);

    return new InterviewTurnResponse(
        sessionId,
        conversationId,
        firstQ.id(),
        0,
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
    String answerText = req.answerText() == null ? "" : req.answerText().trim();
    if (answerText.isEmpty()) {
      throw new IllegalArgumentException("Câu trả lời không được để trống");
    }

    int duration = req.durationSeconds() != null ? Math.max(1, req.durationSeconds()) : 15;
    SpeechMetricsDto metrics = metricsAnalyzer.analyze(answerText, duration, state.language);

    FrameworkQuestion currentQ = state.questions.get(Math.min(state.currentIndex, state.questions.size() - 1));
    CvProjectDto currentProject = state.projectByQuestionId.get(currentQ.id());
    recordAnswer(state, currentQ, answerText, metrics);
    recordUserTurn(state, answerText);

    boolean needsFollowUp = shouldAskFollowUp(state, currentProject, answerText, metrics);

    // Truy xuất RAG ghép (câu hỏi hiện tại + câu trả lời vừa nói) để không mất ngữ cảnh khi ứng viên nói ngắn
    RagContextResult ragCtx = ragService.retrieveForInterviewTurn(
        state.sessionId, state.industry, currentQ.questionText(), answerText);

    if (needsFollowUp) {
      state.followUpCountForCurrent++;
      OllamaInterviewClient.GenerationResult followUp = generateFollowUpTurn(
          state, currentQ, currentProject, answerText, state.followUpCountForCurrent, ragCtx);
      recordAssistantTurn(state, followUp.text());
      trySaveHistory(state.conversationId, answerText, followUp.text());

      return new InterviewTurnResponse(
          state.sessionId,
          state.conversationId,
          currentQ.id(),
          state.currentIndex,
          state.questions.size(),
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

    // Chuyển sang câu hỏi khung kế tiếp hoặc kết thúc buổi phỏng vấn
    state.currentIndex++;
    state.followUpCountForCurrent = 0;

    if (state.currentIndex >= state.questions.size()) {
      state.completed = true;
      String closing = buildClosingMessage(state.language);
      recordAssistantTurn(state, closing);
      trySaveHistory(state.conversationId, answerText, closing);

      return new InterviewTurnResponse(
          state.sessionId,
          state.conversationId,
          currentQ.id(),
          state.questions.size() - 1,
          state.questions.size(),
          false,
          true,
          closing,
          "Buổi phỏng vấn đã hoàn tất. Bạn có thể xem báo cáo chấm điểm STAR chi tiết ngay bây giờ.",
          List.of(),
          metrics,
          "session-complete",
          null,
          null);
    }

    FrameworkQuestion nextQ = state.questions.get(state.currentIndex);
    CvProjectDto nextProject = state.projectByQuestionId.get(nextQ.id());
    OllamaInterviewClient.GenerationResult nextTurn = generateTransitionToNextQuestion(state, nextQ, nextProject, ragCtx);
    recordAssistantTurn(state, nextTurn.text());
    trySaveHistory(state.conversationId, answerText, nextTurn.text());

    return new InterviewTurnResponse(
        state.sessionId,
        state.conversationId,
        nextQ.id(),
        state.currentIndex,
        state.questions.size(),
        false,
        false,
        nextTurn.text(),
        nextQ.vietnameseTranslation(),
        nextQ.hints(),
        metrics,
        nextTurn.modelUsed(),
        nextProject != null ? nextProject.name() : null,
        ragCtx.badgeLabel());
  }

  public InterviewReportDto evaluateSession(String sessionId) {
    SessionState state = requireSession(sessionId);
    InterviewReportDto report = evaluationService.evaluateSession(
        state.sessionId,
        state.industry,
        state.level,
        state.language,
        state.personality,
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

    // Nếu đã có báo cáo trước đó, chấm lại nhanh câu vừa sửa và tính lại tổng điểm
    if (state.lastReport != null) {
      QuestionReviewDto newReview = evaluationService.evaluateSingleRetry(
          state.industry, state.level, state.language, updatedEntry);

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

  public List<FrameworkQuestion> previewQuestions(String industry, String language, String level) {
    return questionBank.getQuestions(industry, language, level);
  }

  private boolean shouldAskFollowUp(
      SessionState state,
      CvProjectDto currentProject,
      String answerText,
      SpeechMetricsDto metrics) {

    String lower = answerText.toLowerCase(Locale.ROOT);
    boolean hasConcreteOutcome = hasOutcomeSignal(lower);
    boolean hasPersonalRole = hasPersonalContributionSignal(lower);
    boolean hasTradeOff = hasTradeOffSignal(lower);

    // Câu hỏi đào sâu dự án CV: cho phép hỏi xoáy 1-2 nhịp
    if (currentProject != null) {
      if (state.followUpCountForCurrent == 0) {
        if ("FRIENDLY".equals(state.personality)) {
          return metrics.wordCount() < 34 || !hasConcreteOutcome;
        }
        return metrics.wordCount() < 50 || !hasConcreteOutcome || !hasPersonalRole;
      }
      if (state.followUpCountForCurrent == 1) {
        if ("STRICT".equals(state.personality)) {
          return !hasConcreteOutcome || !hasTradeOff || metrics.wordCount() < 35;
        }
        if ("STANDARD".equals(state.personality)) {
          return metrics.wordCount() < 26 || (!hasConcreteOutcome && !hasTradeOff);
        }
        return false;
      }
      return false;
    }

    // Câu hỏi khung tiêu chuẩn: giữ nguyên tối đa 1 nhịp hỏi xoáy
    if (state.followUpCountForCurrent >= 1) {
      return false;
    }

    if (metrics.wordCount() < 28) {
      return true;
    }
    if ("STRICT".equals(state.personality)) {
      return !hasConcreteOutcome || metrics.wordCount() < 45;
    }
    if ("STANDARD".equals(state.personality)) {
      return !hasConcreteOutcome && metrics.wordCount() < 38;
    }
    return metrics.wordCount() < 24;
  }

  private boolean hasOutcomeSignal(String lower) {
    return lower.matches(".*\\d+.*")
        || lower.contains("kết quả") || lower.contains("giảm") || lower.contains("tăng")
        || lower.contains("result") || lower.contains("improved") || lower.contains("reduced")
        || lower.contains("結果") || lower.contains("改善") || lower.contains("短縮")
        || lower.contains("결과") || lower.contains("개선") || lower.contains("줄였");
  }

  private boolean hasPersonalContributionSignal(String lower) {
    return lower.contains("tôi trực tiếp") || lower.contains("tôi phụ trách") || lower.contains("tôi tự")
        || lower.contains("i built") || lower.contains("i owned") || lower.contains("my role")
        || lower.contains("i implemented") || lower.contains("i designed")
        || lower.contains("私が担当") || lower.contains("自分で実装")
        || lower.contains("제가 직접") || lower.contains("제가 맡");
  }

  private boolean hasTradeOffSignal(String lower) {
    return lower.contains("vì") || lower.contains("so với") || lower.contains("thay vì") || lower.contains("đánh đổi")
        || lower.contains("instead of") || lower.contains("trade-off") || lower.contains("compared to") || lower.contains("because")
        || lower.contains("比較") || lower.contains("選んだ理由") || lower.contains("トレードオフ")
        || lower.contains("비교") || lower.contains("선택한 이유") || lower.contains("대신");
  }

  private OllamaInterviewClient.GenerationResult generateFollowUpTurn(
      SessionState state,
      FrameworkQuestion currentQ,
      CvProjectDto currentProject,
      String candidateAnswer,
      int followUpStep,
      RagContextResult ragCtx) {

    String ragBlock = (ragCtx != null && ragCtx.hasContext())
        ? "\n\n" + ragCtx.promptBlock()
        : "";

    String instruction;
    if (currentProject != null) {
      String probeFocus = selectCvProbeAspect(candidateAnswer, followUpStep);
      instruction = buildLiveSystemPrompt(state)
          + "\nActive CV Project (stay strictly grounded in this project):\n"
          + formatCompactProjectContext(currentProject)
          + ragBlock
          + "\nCurrent task: Acknowledge the candidate's answer in 1 short sentence, then ask ONE sharp follow-up question about project \""
          + currentProject.name() + "\" focusing on: " + probeFocus
          + "\nReference angle: " + currentProject.probeAngle();
    } else {
      instruction = buildLiveSystemPrompt(state)
          + ragBlock
          + "\nCurrent task: The candidate's answer is brief or missing concrete role/metrics. "
          + "Acknowledge in 1 short sentence and ask ONE focused follow-up question probing their personal action or measurable result on the SAME topic. "
          + "Reference follow-up idea: " + currentQ.followUpPrompt();
    }

    try {
      List<Map<String, String>> messages = buildWindowedMessages(state, instruction);
      OllamaInterviewClient.GenerationResult res = ollamaClient.generateInterviewTurn(messages);
      if (res.text() != null && !res.text().isBlank()) {
        return res;
      }
    } catch (Exception ignored) {
      // Fallback sang câu hỏi xoáy chuẩn
    }

    String fallbackFollowUp = currentProject != null
        ? buildFallbackCvFollowUp(currentProject, state.language, followUpStep)
        : currentQ.followUpPrompt();
    return new OllamaInterviewClient.GenerationResult(fallbackFollowUp, "fallback-bank");
  }

  private OllamaInterviewClient.GenerationResult generateTransitionToNextQuestion(
      SessionState state,
      FrameworkQuestion nextQ,
      CvProjectDto nextProject,
      RagContextResult ragCtx) {

    String projectHint = nextProject != null
        ? "\nNext question targets CV project:\n" + formatCompactProjectContext(nextProject)
        : "";
    String ragBlock = (ragCtx != null && ragCtx.hasContext())
        ? "\n\n" + ragCtx.promptBlock()
        : "";

    String instruction = buildLiveSystemPrompt(state)
        + projectHint
        + ragBlock
        + "\nCurrent task: Give a 1-sentence natural acknowledgement of the candidate's previous answer, "
        + "then ask this EXACT next interview question (keep its project name and meaning intact): \""
        + nextQ.questionText() + "\"";

    try {
      List<Map<String, String>> messages = buildWindowedMessages(state, instruction);
      OllamaInterviewClient.GenerationResult res = ollamaClient.generateInterviewTurn(messages);
      if (res.text() != null && !res.text().isBlank()) {
        boolean missingProjectName = nextProject != null
            && !res.text().toLowerCase(Locale.ROOT).contains(nextProject.name().toLowerCase(Locale.ROOT));
        if (!missingProjectName) {
          return res;
        }
      }
    } catch (Exception ignored) {
      // Fallback thẳng sang câu khung kế tiếp
    }

    return new OllamaInterviewClient.GenerationResult(nextQ.questionText(), "fallback-bank");
  }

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
   * Khi ứng viên có CV kèm dự án, dành ít nhất 2 câu trong 4 câu khung để hỏi trực tiếp
   * vào dự án thật trong CV, giữ 2 câu còn lại từ ngân hàng khung cho cân bằng.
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

    CvProjectDto secondProject = cvProjects.size() >= 2 ? cvProjects.get(1) : primaryProject;
    String secondAngle = cvProjects.size() >= 2 ? "challenge_tradeoff" : "deep_tradeoff";
    FrameworkQuestion cvQ2 = buildCvProjectQuestion(industry, language, secondProject, 2, secondAngle);
    tailored.add(cvQ2);
    projectByQuestionId.put(cvQ2.id(), secondProject);

    // Giữ 2 câu khung còn lại (ưu tiên câu 3 & 4 của ngân hàng để tránh trùng câu giới thiệu dự án)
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

    String followUp = buildFallbackCvFollowUp(project, language, 1);
    String sample = "Trong dự án " + name + techPhraseVi
        + ", tôi trực tiếp phụ trách phần xử lý lõi và tối ưu hiệu năng. Khi gặp nút thắt về tốc độ phản hồi, tôi đối chiếu hai phương án thiết kế, chọn giải pháp gọn dễ bảo trì hơn và kiểm thử tải thực tế, giúp giảm thời gian phản hồi đáng kể.";

    return new FrameworkQuestion(id, industry, language, questionText, viTranslation, hints, followUp, sample);
  }

  private String selectCvProbeAspect(String candidateAnswer, int followUpStep) {
    String lower = candidateAnswer == null ? "" : candidateAnswer.toLowerCase(Locale.ROOT);
    if (!hasPersonalContributionSignal(lower)) {
      return "personal contribution vs what teammates built (ask specifically what they wrote/decided alone)";
    }
    if (!hasOutcomeSignal(lower)) {
      return "measurable result, concrete metrics, or what they would improve if redoing the project";
    }
    if (!hasTradeOffSignal(lower) || followUpStep >= 2) {
      return "why they chose that technology/architecture over an alternative (trade-offs)";
    }
    return "the toughest technical or business bug encountered and the exact debugging steps taken";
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

  private String buildFallbackCvFollowUp(CvProjectDto p, String language, int step) {
    String name = p.name();
    return switch (language) {
      case "en-US" -> step <= 1
          ? "In \"" + name + "\", what exact part did you implement yourself, and what concrete metric proved it worked?"
          : "Why did you choose that architecture in \"" + name + "\" instead of a simpler alternative, and what would you change today?";
      case "ja-JP" -> step <= 1
          ? "「" + name + "」の中で、あなた自身が特に工夫した実装と数値で確認した成果を教えていただけますか？"
          : "「" + name + "」でその技術構成を選んだ理由と、今作り直すなら改善したい点はありますか？";
      case "ko-KR" -> step <= 1
          ? "\"" + name + "\"에서 본인이 직접 해결한 가장 까다로운 문제와 수치로 확인한 결과는 무엇이었나요?"
          : "\"" + name + "\"에서 다른 대안 대신 그 구조를 선택한 이유와 다시 만든다면 보완하고 싶은 점은 무엇인가요?";
      default -> step <= 1
          ? "Trong dự án \"" + name + "\", phần nào là do chính bạn tự làm và bạn đo kết quả thực tế bằng con số nào?"
          : "Vì sao bạn chọn kiến trúc/công nghệ đó cho \"" + name + "\" thay vì phương án khác, và nếu làm lại bạn sẽ sửa điểm nào?";
    };
  }

  private List<Map<String, String>> buildWindowedMessages(SessionState state, String systemPrompt) {
    List<Map<String, String>> out = new ArrayList<>();
    out.add(Map.of("role", "system", "content", systemPrompt));
    int maxMessages = MAX_RECENT_TURNS * 2;
    int start = Math.max(0, state.recentMessages.size() - maxMessages);
    out.addAll(state.recentMessages.subList(start, state.recentMessages.size()));
    return out;
  }

  private String buildLiveSystemPrompt(SessionState state) {
    String langRule = switch (state.language) {
      case "en-US" -> "Reply ONLY in polite, natural English.";
      case "ja-JP" -> "Reply ONLY in polite Japanese (です・ます調).";
      case "ko-KR" -> "Reply ONLY in polite formal Korean (존댓말).";
      default -> "Chỉ trả lời bằng Tiếng Việt lịch sự, xưng 'tôi' và gọi ứng viên là 'bạn'.";
    };

    String personaRule = switch (state.personality) {
      case "FRIENDLY" -> "Tone: warm, encouraging, supportive for beginners.";
      case "STRICT" -> "Tone: direct, rigorous, politely point out vagueness and ask for specific metrics or technical details.";
      default -> "Tone: neutral, calm, professional recruiter.";
    };

    String jdContext = state.jdBullets.isEmpty()
        ? ""
        : "\nCandidate JD/CV highlights: " + String.join(" | ", state.jdBullets);

    return "/no_think\n"
        + "You are LingoPrep interviewing a " + state.level + " candidate in " + state.industry + ".\n"
        + langRule + "\n"
        + personaRule + "\n"
        + "Constraints: Max 2-3 short spoken sentences. Ask exactly ONE question. Plain text only, no markdown, no emojis."
        + jdContext;
  }

  private String buildOpeningQuestion(SessionState state, FrameworkQuestion firstQ) {
    String greeting = switch (state.language) {
      case "en-US" -> "Hello, welcome to your " + state.level.toLowerCase(Locale.ROOT) + " interview session. ";
      case "ja-JP" -> "こんにちは、本日の模擬面接を始めます。";
      case "ko-KR" -> "안녕하세요, 오늘 모의 면접을 시작하겠습니다. ";
      default -> "Chào bạn, chúng ta bắt đầu buổi phỏng vấn vị trí " + state.level + " nhé. ";
    };
    return greeting + firstQ.questionText();
  }

  private String buildClosingMessage(String language) {
    return switch (language) {
      case "en-US" -> "Thank you for your answers today. That concludes our interview, and your STAR report is ready.";
      case "ja-JP" -> "以上で本日の模擬面接は終了です。お疲れ様でした。結果レポートを確認できます。";
      case "ko-KR" -> "오늘 면접은 여기까지입니다. 수고하셨습니다. 지금 바로 STAR 평가 리포트를 확인해 보세요.";
      default -> "Cảm ơn bạn đã hoàn thành các câu hỏi hôm nay. Buổi phỏng vấn kết thúc, bạn có thể xem báo cáo STAR chi tiết ngay bây giờ.";
    };
  }

  private void recordAnswer(
      SessionState state,
      FrameworkQuestion question,
      String answerText,
      SpeechMetricsDto metrics) {
    // Nếu đây là lượt follow-up của cùng 1 câu hỏi, gộp thêm vào câu trả lời của câu đó để chấm STAR đầy đủ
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

  private void recordUserTurn(SessionState state, String text) {
    state.recentMessages.add(Map.of("role", "user", "content", text));
  }

  private void recordAssistantTurn(SessionState state, String text) {
    state.recentMessages.add(Map.of("role", "assistant", "content", text));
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

  private String normalizeLevel(String level) {
    if (level == null) return "FRESHER";
    return switch (level.trim().toUpperCase(Locale.ROOT)) {
      case "INTERN" -> "INTERN";
      case "JUNIOR" -> "JUNIOR";
      case "SENIOR" -> "SENIOR";
      default -> "FRESHER";
    };
  }

  private String normalizePersonality(String personality) {
    if (personality == null) return "STANDARD";
    return switch (personality.trim().toUpperCase(Locale.ROOT)) {
      case "FRIENDLY" -> "FRIENDLY";
      case "STRICT" -> "STRICT";
      default -> "STANDARD";
    };
  }
}
