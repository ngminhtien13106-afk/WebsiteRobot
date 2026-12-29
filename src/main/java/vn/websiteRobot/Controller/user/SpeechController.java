package vn.websiteRobot.Controller.user;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import vn.websiteRobot.Service.WhisperService;

@RestController
public class SpeechController {

  private final WhisperService whisperService;

  public SpeechController(WhisperService whisperService) {
    this.whisperService = whisperService;
  }

  @PostMapping(value = "/api/robot/stt", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public ResponseEntity<Map<String, Object>> speechToText(
      @RequestParam("audio") MultipartFile audioFile,
      @RequestParam(value = "language", defaultValue = "auto") String language) {

    try {
      String transcript = whisperService.speechToText(audioFile, language);

      return ResponseEntity.ok(Map.of(
          "status", "success",
          "transcript", transcript));
    } catch (IllegalArgumentException e) {
      return ResponseEntity.badRequest().body(Map.of(
          "status", "error",
          "message", e.getMessage() != null ? e.getMessage() : "File âm thanh không hợp lệ"));
    } catch (RuntimeException e) {
      return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(Map.of(
          "status", "error",
          "message", e.getMessage() != null ? e.getMessage() : "Không thể nhận diện giọng nói"));
    }
  }
}