package vn.websiteRobot.Controller.user;

import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import vn.websiteRobot.Domain.DTO.interview.CvDtos.CvSummaryResponse;
import vn.websiteRobot.Domain.DTO.interview.CvDtos.SummarizeTextRequest;
import vn.websiteRobot.Service.interview.CvSummarizationService;
import vn.websiteRobot.Service.rag.RagService;

@RestController
@RequestMapping("/api/cv")
public class CvIntakeController {

  private final CvSummarizationService cvSummarizationService;
  private final RagService ragService;

  public CvIntakeController(
      CvSummarizationService cvSummarizationService,
      RagService ragService) {
    this.cvSummarizationService = cvSummarizationService;
    this.ragService = ragService;
  }

  @PostMapping(value = "/extract-and-summarize", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public ResponseEntity<CvSummaryResponse> extractAndSummarize(
      @RequestParam("file") MultipartFile file,
      @RequestParam(value = "sessionId", required = false) String sessionId,
      @RequestParam(value = "industry", required = false) String industry) {
    return ResponseEntity.ok(cvSummarizationService.extractAndSummarize(file, sessionId, industry));
  }

  @PostMapping("/summarize-text")
  public ResponseEntity<CvSummaryResponse> summarizeText(
      @RequestBody SummarizeTextRequest request) {
    if (request == null || request.rawText() == null || request.rawText().isBlank()) {
      throw new IllegalArgumentException("Nội dung CV cần tóm tắt không được để trống.");
    }
    return ResponseEntity.ok(
        cvSummarizationService.summarizeRawText(
            request.rawText(),
            request.sourceName(),
            request.sessionId(),
            request.industry()));
  }

  @DeleteMapping("/session/{sessionId}")
  public ResponseEntity<Map<String, String>> clearDraftCvSession(@PathVariable("sessionId") String sessionId) {
    ragService.clearSessionCv(sessionId);
    return ResponseEntity.ok(Map.of("status", "cleared"));
  }
}
