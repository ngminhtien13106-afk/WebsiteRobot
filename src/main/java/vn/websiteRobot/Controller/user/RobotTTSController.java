package vn.websiteRobot.Controller.user;

import vn.websiteRobot.Domain.DTO.TTSRequest;
import vn.websiteRobot.Service.TTSService;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
public class RobotTTSController {

    private final TTSService ttsService;

    public RobotTTSController(TTSService ttsService) {
        this.ttsService = ttsService;
    }

    @PostMapping("/api/robot/tts")
    public ResponseEntity<byte[]> generateTTS(
            @RequestBody TTSRequest request) {

        if (request == null || request.getText() == null || request.getText().isBlank()) {
            throw new IllegalArgumentException("Nội dung cần tổng hợp giọng nói không được để trống");
        }

        byte[] audio = ttsService.generateSpeech(
                request.getText(),
                request.getLanguage(),
                request.getSpeed());

        if (audio == null || audio.length == 0) {
            return ResponseEntity.noContent().build();
        }

        return ResponseEntity.ok()
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "inline; filename=robomate.wav")
                .contentType(MediaType.parseMediaType("audio/wav"))
                .body(audio);
    }

}
