package vn.websiteRobot.Controller.user;


import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import vn.websiteRobot.Service.GeminiService;

@RestController 
@RequestMapping("/api/ai")
public class ChatController {
  private final GeminiService geminiService;

  public ChatController(GeminiService geminiService) {
    this.geminiService = geminiService;
  }

  @PostMapping("/chat")
  public String chat(@RequestBody ChatRequest request) {
    return geminiService.chat(request.message());
  }

  public record ChatRequest(String message) {
  }

}