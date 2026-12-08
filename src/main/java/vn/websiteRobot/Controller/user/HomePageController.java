package vn.websiteRobot.Controller.user;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.ui.Model;

import vn.websiteRobot.Service.ChatHistoryService;
import vn.websiteRobot.Service.GeminiService;

@Controller
public class HomePageController {
  private final GeminiService geminiService;
  private final ChatHistoryService chatHistoryService;

  public HomePageController(GeminiService geminiService, ChatHistoryService chatHistoryService) {
    this.geminiService = geminiService;
    this.chatHistoryService = chatHistoryService;
  }

  @RequestMapping("/")
  public String showHomePage(Model model) {
    model.addAttribute("chatHistory", chatHistoryService.getChatHistory());
    return "client/homePage/homePage";
  }

  @PostMapping("/api/robot/chat")
  public String getValueMessage(
      @RequestParam("messageContent") String message,
      RedirectAttributes redirectAttributes) {
    if (message == null || message.isBlank()) {
      return "redirect:/";

    } else {
      String answer = geminiService.chat(message);
      chatHistoryService.saveChatHistory(message, answer);
    }
    return "redirect:/";
  }

  @RequestMapping("/robot/chat/delete")
  public String deleteChatHistory() {
    this.chatHistoryService.deleteChatHistory();

    return "redirect:/";
  }
}
