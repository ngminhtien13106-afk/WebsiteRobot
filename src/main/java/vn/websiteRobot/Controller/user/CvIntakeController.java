package vn.websiteRobot.Controller.user;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import vn.websiteRobot.Domain.DTO.interview.CvDtos.CvSummaryResponse;
import vn.websiteRobot.Domain.DTO.interview.CvDtos.SummarizeTextRequest;
import vn.websiteRobot.Service.interview.CvSummarizationService;

@RestController
@RequestMapping("/api/cv")
public class CvIntakeController {

  private final CvSummarizationService cvSummarizationService;

  public CvIntakeController(CvSummarizationService cvSummarizationService) {
    this.cvSummarizationService = cvSummarizationService;
  }

  @PostMapping(value = "/extract-and-summarize", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public ResponseEntity<CvSummaryResponse> extractAndSummarize(
      @RequestParam("file") MultipartFile file) {
    return ResponseEntity.ok(cvSummarizationService.extractAndSummarize(file));
  }

  @PostMapping("/summarize-text")
  public ResponseEntity<CvSummaryResponse> summarizeText(
      @RequestBody SummarizeTextRequest request) {
    if (request == null || request.rawText() == null || request.rawText().isBlank()) {
      throw new IllegalArgumentException("Nội dung CV cần tóm tắt không được để trống.");
    }
    return ResponseEntity.ok(
        cvSummarizationService.summarizeRawText(request.rawText(), request.sourceName()));
  }
}
