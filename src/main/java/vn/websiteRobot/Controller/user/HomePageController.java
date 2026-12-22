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

import vn.websiteRobot.Domain.DTO.ChatHistoryResponse;
import vn.websiteRobot.Domain.DTO.RobotChatRequest;
import vn.websiteRobot.Service.ChatHistoryService;
import vn.websiteRobot.Service.ConversationService;
import vn.websiteRobot.Service.ModelQwenService;

@Controller
public class HomePageController {
  private final ModelQwenService modelQwenService;
  // private final GeminiService geminiService;
  private final ChatHistoryService chatHistoryService;
  private final ConversationService conversationService;

  public HomePageController(ModelQwenService modelQwenService,
      ChatHistoryService chatHistoryService, ConversationService conversationService) {
    this.modelQwenService = modelQwenService;
    this.chatHistoryService = chatHistoryService;
    this.conversationService = conversationService;
  }

  // Hiển thị trang chủ
  @GetMapping("/")
  public String showHomePage() {
    return "client/homePage/homePage";
  }

  @GetMapping("/api/robot/chat/history")
  @ResponseBody
  public List<ChatHistoryResponse> getChatHistory(
      @RequestParam Long conversationId) {

    return chatHistoryService
        .getChatHistory(conversationId)
        .stream()
        .map(item -> new ChatHistoryResponse(
            item.getQuestion(),
            item.getAnswer()))
        .toList();
  }

  @PostMapping("/api/robot/chat")
  @ResponseBody
  public Map<String, Object> getValueMessage(
      @RequestParam("messageContent") String message,
      @RequestParam("conversationId") Long conversationId,
      @RequestParam("responseLanguage") String responseLanguage) {

    String answer = modelQwenService.chat(
        message,
        responseLanguage);

    chatHistoryService.saveChatHistory(
        conversationId, message, answer);

    return Map.of(
        "status", "success",
        "answer", answer,
        "conversationId", conversationId);
  }

  @PostMapping("/robot/chat/createConver")
  @ResponseBody
  public Map<String, Object> createConversation() {

    Long conversationId = conversationService.createConversation();

    return Map.of(
        "status", "success",
        "conversationId", conversationId);
  }

}
