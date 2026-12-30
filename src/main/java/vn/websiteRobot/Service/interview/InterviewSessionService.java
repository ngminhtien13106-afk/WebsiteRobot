package vn.websiteRobot.Service.interview;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Service;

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

/**
 * Điều phối trạng thái buổi phỏng vấn trực tiếp:
 * - Bối cảnh (ngành, cấp độ, tính cách, 4 ngôn ngữ, 5-7 gạch đầu dòng JD/CV).
 * - Hỏi xoáy 1 nhịp khi câu trả lời ngắn/chung chung rồi mới chuyển câu khung kế tiếp.
 * - Giới hạn tối đa 8 lượt hội thoại gần nhất gửi lên model "interview-bot".
 */
@Service
public class InterviewSessionService {

  private static final int MAX_RECENT_TURNS = 8;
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
    final List<FrameworkQuestion> questions;

    int currentIndex = 0;
    boolean followUpAskedForCurrent = false;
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

  public InterviewSessionService(
      InterviewQuestionBank questionBank,
      DocumentSummaryExtractor jdExtractor,
      SpeechMetricsAnalyzer metricsAnalyzer,
      OllamaInterviewClient ollamaClient,
      InterviewEvaluationService evaluationService,
      ConversationService conversationService,
      ChatHistoryService chatHistoryService) {
    this.questionBank = questionBank;
    this.jdExtractor = jdExtractor;
    this.metricsAnalyzer = metricsAnalyzer;
    this.ollamaClient = ollamaClient;
    this.evaluationService = evaluationService;
    this.conversationService = conversationService;
    this.chatHistoryService = chatHistoryService;
  }

  public InterviewTurnResponse startSession(StartInterviewRequest req) {
    evictExpiredSessions();
    String industry = questionBank.normalizeIndustry(req.industry());
    String level = normalizeLevel(req.level());
    String language = questionBank.normalizeLanguage(req.language());
    String personality = normalizePersonality(req.personality());
    double speechRate = req.speechRate() != null ? req.speechRate() : 1.0;
    boolean bilingual = req.bilingualMode() != null && req.bilingualMode();

    List<String> jdBullets = jdExtractor.extractKeyBullets(req.jdSummary(), 6);
    List<FrameworkQuestion> questions = questionBank.getQuestions(industry, language, level);

    String sessionId = UUID.randomUUID().toString();
    Long conversationId = tryCreateConversation();

    SessionState state = new SessionState(
        sessionId, conversationId, industry, level, language, personality,
        speechRate, bilingual, jdBullets, questions);
    sessions.put(sessionId, state);

    FrameworkQuestion firstQ = questions.get(0);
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
        "framework-bank");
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
    recordAnswer(state, currentQ, answerText, metrics);
    recordUserTurn(state, answerText);

    boolean needsFollowUp = !state.followUpAskedForCurrent && shouldAskFollowUp(state, answerText, metrics);

    if (needsFollowUp) {
      state.followUpAskedForCurrent = true;
      OllamaInterviewClient.GenerationResult followUp = generateFollowUpTurn(state, currentQ, answerText);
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
          followUp.modelUsed());
    }

    // Chuyển sang câu hỏi khung kế tiếp hoặc kết thúc buổi phỏng vấn
    state.currentIndex++;
    state.followUpAskedForCurrent = false;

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
          "session-complete");
    }

    FrameworkQuestion nextQ = state.questions.get(state.currentIndex);
    OllamaInterviewClient.GenerationResult nextTurn = generateTransitionToNextQuestion(state, nextQ);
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
        nextTurn.modelUsed());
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

  private boolean shouldAskFollowUp(SessionState state, String answerText, SpeechMetricsDto metrics) {
    if (metrics.wordCount() < 28) {
      return true;
    }
    String lower = answerText.toLowerCase(Locale.ROOT);
    boolean hasConcreteOutcome = lower.matches(".*\\d+.*")
        || lower.contains("kết quả") || lower.contains("giảm") || lower.contains("tăng")
        || lower.contains("result") || lower.contains("improved") || lower.contains("reduced")
        || lower.contains("結果") || lower.contains("결과");

    if ("STRICT".equals(state.personality)) {
      return !hasConcreteOutcome || metrics.wordCount() < 45;
    }
    if ("STANDARD".equals(state.personality)) {
      return !hasConcreteOutcome && metrics.wordCount() < 38;
    }
    // FRIENDLY: chỉ hỏi xoáy khi quá ngắn hoặc quá chung chung
    return metrics.wordCount() < 24;
  }

  private OllamaInterviewClient.GenerationResult generateFollowUpTurn(
      SessionState state,
      FrameworkQuestion currentQ,
      String candidateAnswer) {

    String instruction = buildLiveSystemPrompt(state)
        + "\nCurrent task: The candidate's answer is brief or missing concrete role/metrics. "
        + "Acknowledge in 1 short sentence and ask ONE focused follow-up question probing their personal action or measurable result on the SAME topic. "
        + "Reference follow-up idea: " + currentQ.followUpPrompt();

    try {
      List<Map<String, String>> messages = buildWindowedMessages(state, instruction);
      OllamaInterviewClient.GenerationResult res = ollamaClient.generateInterviewTurn(messages);
      if (res.text() != null && !res.text().isBlank()) {
        return res;
      }
    } catch (Exception ignored) {
      // Fallback sang câu hỏi xoáy chuẩn trong ngân hàng
    }

    return new OllamaInterviewClient.GenerationResult(currentQ.followUpPrompt(), "fallback-bank");
  }

  private OllamaInterviewClient.GenerationResult generateTransitionToNextQuestion(
      SessionState state,
      FrameworkQuestion nextQ) {

    String instruction = buildLiveSystemPrompt(state)
        + "\nCurrent task: Give a 1-sentence natural acknowledgement of the candidate's previous answer, "
        + "then ask this EXACT next interview question (keep its meaning intact): \"" + nextQ.questionText() + "\"";

    try {
      List<Map<String, String>> messages = buildWindowedMessages(state, instruction);
      OllamaInterviewClient.GenerationResult res = ollamaClient.generateInterviewTurn(messages);
      if (res.text() != null && !res.text().isBlank()) {
        return res;
      }
    } catch (Exception ignored) {
      // Fallback thẳng sang câu khung kế tiếp
    }

    return new OllamaInterviewClient.GenerationResult(nextQ.questionText(), "fallback-bank");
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
    sessions.entrySet().removeIf(entry -> entry.getValue().lastAccessedAt < cutoff);
    if (sessions.size() > MAX_ACTIVE_SESSIONS) {
      sessions.entrySet().stream()
          .sorted((a, b) -> Long.compare(a.getValue().lastAccessedAt, b.getValue().lastAccessedAt))
          .limit(sessions.size() - MAX_ACTIVE_SESSIONS)
          .map(Map.Entry::getKey)
          .toList()
          .forEach(sessions::remove);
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
