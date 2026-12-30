package vn.websiteRobot.Domain.DTO.interview;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import vn.websiteRobot.Domain.DTO.interview.CvDtos.CvProfileDto;

public final class InterviewDtos {

  private InterviewDtos() {
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record StartInterviewRequest(
      String industry,
      String language,
      Double speechRate,
      Boolean bilingualMode,
      String jdSummary,
      CvProfileDto cvProfile,
      String cvSessionId) {
  }

  public record SubmitAnswerRequest(
      String sessionId,
      String answerText,
      Integer durationSeconds) {
  }

  public record EvaluateInterviewRequest(
      String sessionId) {
  }

  public record RetryQuestionRequest(
      String sessionId,
      String questionId,
      String answerText,
      Integer durationSeconds) {
  }

  public record TranslateRequest(
      String text,
      String sourceLanguage) {
  }

  public record SpeechMetricsDto(
      int wordCount,
      int durationSeconds,
      int wpm,
      boolean overTimeWarning,
      int totalFillerCount,
      Map<String, Integer> fillerCounts,
      String styleNote) {
  }

  public record InterviewTurnResponse(
      String sessionId,
      Long conversationId,
      String questionId,
      int questionIndex,
      int totalQuestions,
      boolean isFollowUp,
      boolean completed,
      String robotMessage,
      String vietnameseTranslation,
      List<String> hints,
      SpeechMetricsDto metrics,
      String modelUsed,
      String cvFocusProject,
      String ragContextLabel) {

    @JsonProperty("sessionCompleted")
    public boolean sessionCompleted() {
      return completed;
    }
  }

  public record StarScoresDto(
      int situation,
      int task,
      int action,
      int result) {
  }

  public record QuestionReviewDto(
      String questionId,
      String questionText,
      String originalAnswer,
      String improvedAnswer,
      int score,
      String feedback,
      String starMissing,
      SpeechMetricsDto metrics) {
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record InterviewReportDto(
      String sessionId,
      String industry,
      String language,
      int overallScore,
      StarScoresDto starScores,
      int relevanceScore,
      int fluencyScore,
      int averageWpm,
      int totalFillerCount,
      Map<String, Integer> fillerCounts,
      String languageStyleNote,
      List<String> strengths,
      List<String> improvements,
      List<QuestionReviewDto> questionReviews,
      boolean evaluatedByAi,
      String createdAt) {
  }
}
