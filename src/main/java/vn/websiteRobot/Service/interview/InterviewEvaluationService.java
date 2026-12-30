package vn.websiteRobot.Service.interview;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.JsonNode;

import vn.websiteRobot.Domain.DTO.interview.InterviewDtos.InterviewReportDto;
import vn.websiteRobot.Domain.DTO.interview.InterviewDtos.QuestionReviewDto;
import vn.websiteRobot.Domain.DTO.interview.InterviewDtos.SpeechMetricsDto;
import vn.websiteRobot.Domain.DTO.interview.InterviewDtos.StarScoresDto;
import vn.websiteRobot.Service.interview.InterviewQuestionBank.FrameworkQuestion;
import vn.websiteRobot.Service.rag.RagService;

/**
 * Chế độ 2: Chấm điểm cuối phiên bằng qwen3:1.7b (format="json", temperature=0.2)
 * kèm cơ chế chấm điểm dự phòng (fallback) nếu Ollama chưa chạy hoặc JSON lỗi.
 */
@Service
public class InterviewEvaluationService {

  public record AnsweredEntry(
      FrameworkQuestion question,
      String answerText,
      SpeechMetricsDto metrics) {
  }

  private final OllamaInterviewClient ollamaClient;
  private final SpeechMetricsAnalyzer metricsAnalyzer;
  private final RagService ragService;

  public InterviewEvaluationService(
      OllamaInterviewClient ollamaClient,
      SpeechMetricsAnalyzer metricsAnalyzer,
      RagService ragService) {
    this.ollamaClient = ollamaClient;
    this.metricsAnalyzer = metricsAnalyzer;
    this.ragService = ragService;
  }

  public InterviewReportDto evaluateSession(
      String sessionId,
      String industry,
      String level,
      String language,
      String personality,
      List<AnsweredEntry> entries) {

    Map<String, Integer> aggregatedFillers = new LinkedHashMap<>();
    int totalWords = 0;
    int totalDuration = 0;
    for (AnsweredEntry entry : entries) {
      totalWords += entry.metrics().wordCount();
      totalDuration += Math.max(1, entry.metrics().durationSeconds());
      entry.metrics().fillerCounts().forEach((k, v) -> aggregatedFillers.merge(k, v, Integer::sum));
    }
    int avgWpm = totalDuration > 0 ? (int) Math.round((totalWords * 60.0) / totalDuration) : 0;
    int totalFillers = aggregatedFillers.values().stream().mapToInt(Integer::intValue).sum();
    String combinedText = entries.stream().map(AnsweredEntry::answerText).reduce("", (a, b) -> a + " " + b);
    String heuristicStyleNote = metricsAnalyzer.evaluateLanguageStyle(combinedText, language, avgWpm, totalFillers);

    try {
      if (!entries.isEmpty()) {
        return evaluateWithOllama(
            sessionId, industry, level, language, personality,
            entries, avgWpm, totalFillers, aggregatedFillers, heuristicStyleNote);
      }
    } catch (Exception ignored) {
      // Fallback sang bộ chấm điểm nội bộ bên dưới
    }

    return evaluateFallback(
        sessionId, industry, level, language, personality,
        entries, avgWpm, totalFillers, aggregatedFillers, heuristicStyleNote);
  }

  public QuestionReviewDto evaluateSingleRetry(
      String industry,
      String level,
      String language,
      AnsweredEntry entry) {
    try {
      InterviewReportDto mini = evaluateWithOllama(
          "retry", industry, level, language, "STANDARD",
          List.of(entry),
          entry.metrics().wpm(),
          entry.metrics().totalFillerCount(),
          entry.metrics().fillerCounts(),
          entry.metrics().styleNote());
      if (mini.questionReviews() != null && !mini.questionReviews().isEmpty()) {
        return mini.questionReviews().get(0);
      }
    } catch (Exception ignored) {
      // Fallback
    }
    return buildFallbackReview(entry, language);
  }

  public InterviewReportDto recalculateReportAfterRetry(
      InterviewReportDto old,
      List<AnsweredEntry> entries,
      List<QuestionReviewDto> updatedReviews) {

    Map<String, Integer> aggregatedFillers = new LinkedHashMap<>();
    int totalWords = 0;
    int totalDuration = 0;
    int sSum = 0, tSum = 0, aSum = 0, rSum = 0;

    for (AnsweredEntry entry : entries) {
      totalWords += entry.metrics().wordCount();
      totalDuration += Math.max(1, entry.metrics().durationSeconds());
      entry.metrics().fillerCounts().forEach((k, v) -> aggregatedFillers.merge(k, v, Integer::sum));

      StarScoresDto itemStar = estimateStar(entry.answerText(), entry.metrics().wordCount());
      sSum += itemStar.situation();
      tSum += itemStar.task();
      aSum += itemStar.action();
      rSum += itemStar.result();
    }

    int count = Math.max(1, entries.size());
    int avgWpm = totalDuration > 0 ? (int) Math.round((totalWords * 60.0) / totalDuration) : 0;
    int totalFillers = aggregatedFillers.values().stream().mapToInt(Integer::intValue).sum();
    String combinedText = entries.stream().map(AnsweredEntry::answerText).reduce("", (a, b) -> a + " " + b);
    String updatedStyleNote = metricsAnalyzer.evaluateLanguageStyle(combinedText, old.language(), avgWpm, totalFillers);

    StarScoresDto updatedStar = entries.isEmpty()
        ? new StarScoresDto(0, 0, 0, 0)
        : new StarScoresDto(
            clamp(Math.round((float) sSum / count), 1, 10),
            clamp(Math.round((float) tSum / count), 1, 10),
            clamp(Math.round((float) aSum / count), 1, 10),
            clamp(Math.round((float) rSum / count), 1, 10));

    int updatedFluency = entries.isEmpty() ? 0 : clamp(8 - Math.min(4, totalFillers / 2), 3, 10);
    int updatedRelevance = entries.isEmpty() ? 0 : clamp(Math.round((updatedStar.situation() + updatedStar.action()) / 2.0f), 3, 10);
    int avgScore = (int) Math.round(updatedReviews.stream()
        .mapToInt(QuestionReviewDto::score)
        .average()
        .orElse(old.overallScore()));

    return new InterviewReportDto(
        old.sessionId(), old.industry(), old.level(), old.language(), old.personality(),
        avgScore, updatedStar, updatedRelevance, updatedFluency,
        avgWpm, totalFillers, aggregatedFillers,
        updatedStyleNote, old.strengths(), old.improvements(),
        updatedReviews, old.evaluatedByAi(), old.createdAt());
  }

  private InterviewReportDto evaluateWithOllama(
      String sessionId,
      String industry,
      String level,
      String language,
      String personality,
      List<AnsweredEntry> entries,
      int avgWpm,
      int totalFillers,
      Map<String, Integer> aggregatedFillers,
      String heuristicStyleNote) {

    StringBuilder qaBlock = new StringBuilder();
    for (int i = 0; i < entries.size(); i++) {
      AnsweredEntry e = entries.get(i);
      qaBlock.append("Q").append(i + 1)
          .append(" (id=").append(e.question().id()).append("): ")
          .append(e.question().questionText()).append("\n")
          .append("A").append(i + 1).append(": ")
          .append(e.answerText()).append("\n")
          .append("Metrics: words=").append(e.metrics().wordCount())
          .append(", wpm=").append(e.metrics().wpm())
          .append(", fillers=").append(e.metrics().totalFillerCount()).append("\n\n");
    }

    String languageRule = switch (language) {
      case "ja-JP" -> "Check Japanese politeness/Keigo (です・ます, いたしました). Write improvedAnswer in natural polite Japanese; write feedback/strengths/improvements in Vietnamese.";
      case "en-US" -> "Check English clarity and strong action verbs. Write improvedAnswer in natural professional English; write feedback/strengths/improvements in Vietnamese.";
      case "ko-KR" -> "Check Korean formal polite endings (-습니다/-입니다). Write improvedAnswer in natural polite Korean; write feedback/strengths/improvements in Vietnamese.";
      default -> "Check Vietnamese clarity and STAR structure. Write improvedAnswer and all feedback in natural Vietnamese.";
    };

    String systemPrompt = """
        /no_think
        You are a strict interview evaluator. Output ONLY valid JSON matching this exact schema:
        {
          "overallScore": 0-100,
          "star": {"situation": 0-10, "task": 0-10, "action": 0-10, "result": 0-10},
          "relevanceScore": 0-10,
          "fluencyScore": 0-10,
          "languageStyleNote": "short note in Vietnamese",
          "strengths": ["point 1 in Vietnamese", "point 2 in Vietnamese"],
          "improvements": ["point 1 in Vietnamese", "point 2 in Vietnamese"],
          "reviews": [
            {
              "questionId": "exact id",
              "score": 0-100,
              "feedback": "1-2 short actionable sentences in Vietnamese",
              "starMissing": "e.g. Thiếu Result hoặc Đủ 4 phần STAR",
              "improvedAnswer": "concise natural rewritten answer keeping candidate core meaning in the interview language"
            }
          ]
        }
        %s
        """.formatted(languageRule);

    String ragReference = ragService.retrieveForEvaluation(sessionId, industry, entries);
    String ragSection = (ragReference == null || ragReference.isBlank())
        ? ""
        : "\n\n" + ragReference + "\n";

    String userPrompt = "Industry: " + industry + ", Level: " + level + ", Interview Language: " + language
        + "\nAverage WPM: " + avgWpm + ", Total Fillers: " + totalFillers
        + ragSection
        + "\n\nInterview Q&A:\n" + qaBlock;

    JsonNode json = ollamaClient.generateEvaluationJson(List.of(
        Map.of("role", "system", "content", systemPrompt),
        Map.of("role", "user", "content", userPrompt)));

    JsonNode starNode = json.path("star");
    StarScoresDto star = new StarScoresDto(
        clamp(starNode.path("situation").asInt(6), 1, 10),
        clamp(starNode.path("task").asInt(6), 1, 10),
        clamp(starNode.path("action").asInt(6), 1, 10),
        clamp(starNode.path("result").asInt(5), 1, 10));

    int relevance = clamp(json.path("relevanceScore").asInt(7), 1, 10);
    int fluency = clamp(json.path("fluencyScore").asInt(7), 1, 10);
    int overall = clamp(
        json.path("overallScore").asInt((star.situation() + star.task() + star.action() + star.result() + relevance + fluency) * 100 / 60),
        10, 100);

    String styleNote = json.path("languageStyleNote").asText("").trim();
    if (styleNote.isEmpty()) {
      styleNote = heuristicStyleNote;
    }

    List<String> strengths = readStringList(json.path("strengths"), List.of(
        "Trả lời bám sát câu hỏi phỏng vấn.",
        "Duy trì nhịp trả lời ổn định trong suốt phiên luyện."));
    List<String> improvements = readStringList(json.path("improvements"), List.of(
        "Bổ sung số liệu hoặc kết quả đo được ở cuối mỗi câu trả lời.",
        "Giảm từ đệm lặp và nêu rõ phần việc cá nhân bạn trực tiếp làm."));

    Map<String, JsonNode> reviewById = new LinkedHashMap<>();
    JsonNode reviewsNode = json.path("reviews");
    if (reviewsNode.isArray()) {
      for (JsonNode r : reviewsNode) {
        String qId = r.path("questionId").asText("");
        if (!qId.isBlank()) {
          reviewById.put(qId, r);
        }
      }
    }

    List<QuestionReviewDto> reviews = new ArrayList<>();
    for (int i = 0; i < entries.size(); i++) {
      AnsweredEntry entry = entries.get(i);
      JsonNode node = reviewById.get(entry.question().id());
      if (node == null && reviewsNode.isArray() && i < reviewsNode.size()) {
        node = reviewsNode.get(i);
      }

      if (node != null && !node.path("improvedAnswer").asText("").isBlank()) {
        reviews.add(new QuestionReviewDto(
            entry.question().id(),
            entry.question().questionText(),
            entry.answerText(),
            OllamaInterviewClient.cleanSpokenReply(node.path("improvedAnswer").asText()),
            clamp(node.path("score").asInt(overall), 10, 100),
            OllamaInterviewClient.cleanSpokenReply(node.path("feedback").asText("Cần nêu rõ hơn hành động cụ thể và kết quả đạt được.")),
            node.path("starMissing").asText("Cần nhấn mạnh thêm Result"),
            entry.metrics()));
      } else {
        reviews.add(buildFallbackReview(entry, language));
      }
    }

    return new InterviewReportDto(
        sessionId,
        industry,
        level,
        language,
        personality,
        overall,
        star,
        relevance,
        fluency,
        avgWpm,
        totalFillers,
        aggregatedFillers,
        styleNote,
        strengths,
        improvements,
        reviews,
        true,
        LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")));
  }

  private InterviewReportDto evaluateFallback(
      String sessionId,
      String industry,
      String level,
      String language,
      String personality,
      List<AnsweredEntry> entries,
      int avgWpm,
      int totalFillers,
      Map<String, Integer> aggregatedFillers,
      String heuristicStyleNote) {

    List<QuestionReviewDto> reviews = new ArrayList<>();
    int sSum = 0, tSum = 0, aSum = 0, rSum = 0, scoreSum = 0;

    for (AnsweredEntry entry : entries) {
      QuestionReviewDto review = buildFallbackReview(entry, language);
      reviews.add(review);
      scoreSum += review.score();

      StarScoresDto itemStar = estimateStar(entry.answerText(), entry.metrics().wordCount());
      sSum += itemStar.situation();
      tSum += itemStar.task();
      aSum += itemStar.action();
      rSum += itemStar.result();
    }

    int count = Math.max(1, entries.size());
    StarScoresDto avgStar = entries.isEmpty()
        ? new StarScoresDto(0, 0, 0, 0)
        : new StarScoresDto(
            clamp(Math.round((float) sSum / count), 1, 10),
            clamp(Math.round((float) tSum / count), 1, 10),
            clamp(Math.round((float) aSum / count), 1, 10),
            clamp(Math.round((float) rSum / count), 1, 10));

    int fluency = entries.isEmpty() ? 0 : clamp(8 - Math.min(4, totalFillers / 2), 3, 10);
    int relevance = entries.isEmpty() ? 0 : clamp(Math.round((avgStar.situation() + avgStar.action()) / 2.0f), 3, 10);
    int overall = entries.isEmpty() ? 0 : clamp(Math.round((float) scoreSum / count), 20, 96);

    List<String> strengths = new ArrayList<>();
    if (entries.isEmpty()) {
      strengths.add("Chưa có câu trả lời nào được ghi nhận trong phiên này.");
    } else {
      if (avgWpm >= 95 && avgWpm <= 165) {
        strengths.add("Tốc độ nói (" + avgWpm + " WPM) ở nhịp vừa phải, dễ nghe.");
      } else {
        strengths.add("Hoàn thành đủ các câu hỏi trong phiên luyện theo đúng ngôn ngữ đã chọn.");
      }
      if (totalFillers <= 2) {
        strengths.add("Ít lặp từ đệm, mạch nói tương đối gọn.");
      }
    }

    List<String> improvements = new ArrayList<>();
    if (avgStar.result() < 7) {
      improvements.add("Chốt rõ phần Result (kết quả đo được bằng số liệu, thời gian hoặc mức độ cải thiện).");
    }
    if (totalFillers > 2) {
      improvements.add("Giảm từ đệm lặp (" + totalFillers + " lần); dừng nghỉ nửa giây giữa các ý thay vì đệm từ.");
    }
    if (improvements.size() < 2) {
      improvements.add("Nêu rõ phần việc cá nhân bạn trực tiếp thực hiện thay vì nói chung chung về cả nhóm.");
    }

    return new InterviewReportDto(
        sessionId,
        industry,
        level,
        language,
        personality,
        overall,
        avgStar,
        relevance,
        fluency,
        avgWpm,
        totalFillers,
        aggregatedFillers,
        heuristicStyleNote + " (Chấm điểm dự phòng nội bộ do Ollama chưa phản hồi JSON.)",
        strengths,
        improvements,
        reviews,
        false,
        LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")));
  }

  private QuestionReviewDto buildFallbackReview(AnsweredEntry entry, String language) {
    String text = entry.answerText() == null ? "" : entry.answerText().trim();
    StarScoresDto star = estimateStar(text, entry.metrics().wordCount());
    int baseScore = (star.situation() + star.task() + star.action() + star.result()) * 2 + 12;
    baseScore -= Math.min(12, entry.metrics().totalFillerCount() * 3);
    if (entry.metrics().overTimeWarning()) {
      baseScore -= 6;
    }
    int score = clamp(baseScore, 25, 95);

    List<String> missing = new ArrayList<>();
    if (star.situation() < 6) missing.add("Situation");
    if (star.task() < 6) missing.add("Task");
    if (star.action() < 6) missing.add("Action");
    if (star.result() < 6) missing.add("Result");

    String starMissing = missing.isEmpty()
        ? "Đủ 4 phần STAR cơ bản"
        : "Cần bổ sung: " + String.join(", ", missing);

    String feedback;
    if (entry.metrics().wordCount() < 20) {
      feedback = "Câu trả lời còn quá ngắn, chưa đủ bối cảnh và hành động cụ thể để nhà tuyển dụng đánh giá.";
    } else if (!missing.isEmpty()) {
      feedback = "Ý chính đã rõ nhưng " + starMissing.toLowerCase(Locale.ROOT) + " để câu trả lời thuyết phục hơn.";
    } else {
      feedback = "Bố cục tương đối đầy đủ; bạn có thể rút gọn phần mở đầu và nhấn mạnh con số kết quả ở câu cuối.";
    }

    return new QuestionReviewDto(
        entry.question().id(),
        entry.question().questionText(),
        text,
        entry.question().sampleImprovedAnswer(),
        score,
        feedback,
        starMissing,
        entry.metrics());
  }

  private StarScoresDto estimateStar(String text, int wordCount) {
    String lower = text == null ? "" : text.toLowerCase(Locale.ROOT);
    int s = wordCount >= 18 ? 7 : (wordCount >= 10 ? 5 : 3);
    int t = (lower.contains("vai trò") || lower.contains("phụ trách") || lower.contains("my role")
        || lower.contains("owned") || lower.contains("担当") || lower.contains("역할")) ? 8 : (wordCount >= 22 ? 6 : 4);
    int a = (wordCount >= 35 ? 8 : (wordCount >= 20 ? 6 : 4));
    boolean hasNumber = lower.matches(".*\\d+.*");
    boolean hasResultCue = lower.contains("kết quả") || lower.contains("giúp") || lower.contains("giảm")
        || lower.contains("tăng") || lower.contains("result") || lower.contains("reduced")
        || lower.contains("improved") || lower.contains("結果") || lower.contains("결과");
    int r = (hasNumber && hasResultCue) ? 9 : (hasResultCue || hasNumber ? 7 : 4);
    return new StarScoresDto(s, t, a, r);
  }

  private List<String> readStringList(JsonNode arrayNode, List<String> fallback) {
    List<String> list = new ArrayList<>();
    if (arrayNode != null && arrayNode.isArray()) {
      for (JsonNode item : arrayNode) {
        String val = OllamaInterviewClient.cleanSpokenReply(item.asText(""));
        if (!val.isBlank()) {
          list.add(val);
        }
      }
    }
    return list.isEmpty() ? fallback : list;
  }

  private int clamp(int value, int min, int max) {
    return Math.max(min, Math.min(max, value));
  }
}
