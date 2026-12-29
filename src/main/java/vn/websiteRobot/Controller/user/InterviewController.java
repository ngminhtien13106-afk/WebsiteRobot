package vn.websiteRobot.Controller.user;

import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import vn.websiteRobot.Domain.DTO.interview.InterviewDtos.EvaluateInterviewRequest;
import vn.websiteRobot.Domain.DTO.interview.InterviewDtos.InterviewReportDto;
import vn.websiteRobot.Domain.DTO.interview.InterviewDtos.InterviewTurnResponse;
import vn.websiteRobot.Domain.DTO.interview.InterviewDtos.RetryQuestionRequest;
import vn.websiteRobot.Domain.DTO.interview.InterviewDtos.StartInterviewRequest;
import vn.websiteRobot.Domain.DTO.interview.InterviewDtos.SubmitAnswerRequest;
import vn.websiteRobot.Domain.DTO.interview.InterviewDtos.TranslateRequest;
import vn.websiteRobot.Service.interview.InterviewQuestionBank.FrameworkQuestion;
import vn.websiteRobot.Service.interview.InterviewSessionService;

@Controller
public class InterviewController {

  private final InterviewSessionService interviewSessionService;

  public InterviewController(InterviewSessionService interviewSessionService) {
    this.interviewSessionService = interviewSessionService;
  }

  @GetMapping("/interview")
  public String showInterviewStudio() {
    return "client/interviewPage/interviewPage";
  }

  @PostMapping("/api/interview/start")
  @ResponseBody
  public ResponseEntity<InterviewTurnResponse> startInterview(@RequestBody StartInterviewRequest request) {
    return ResponseEntity.ok(interviewSessionService.startSession(request));
  }

  @PostMapping("/api/interview/answer")
  @ResponseBody
  public ResponseEntity<InterviewTurnResponse> submitAnswer(@RequestBody SubmitAnswerRequest request) {
    return ResponseEntity.ok(interviewSessionService.submitAnswer(request));
  }

  @PostMapping("/api/interview/evaluate")
  @ResponseBody
  public ResponseEntity<InterviewReportDto> evaluateInterview(@RequestBody EvaluateInterviewRequest request) {
    return ResponseEntity.ok(interviewSessionService.evaluateSession(request.sessionId()));
  }

  @PostMapping("/api/interview/retry")
  @ResponseBody
  public ResponseEntity<InterviewReportDto> retryQuestion(@RequestBody RetryQuestionRequest request) {
    return ResponseEntity.ok(interviewSessionService.retrySingleQuestion(request));
  }

  @PostMapping("/api/interview/translate")
  @ResponseBody
  public ResponseEntity<Map<String, String>> translateSubtitle(@RequestBody TranslateRequest request) {
    String translated = interviewSessionService.translateText(request.text(), request.sourceLanguage());
    return ResponseEntity.ok(Map.of("translation", translated));
  }

  @GetMapping("/api/interview/questions")
  @ResponseBody
  public ResponseEntity<List<FrameworkQuestion>> previewQuestions(
      @RequestParam(defaultValue = "IT") String industry,
      @RequestParam(defaultValue = "vi-VN") String language,
      @RequestParam(defaultValue = "FRESHER") String level) {
    return ResponseEntity.ok(interviewSessionService.previewQuestions(industry, language, level));
  }
}
