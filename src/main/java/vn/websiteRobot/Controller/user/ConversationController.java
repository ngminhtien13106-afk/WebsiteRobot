package vn.websiteRobot.Controller.user;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;

import vn.websiteRobot.Service.ConversationService;

@Controller
public class ConversationController {
  private final ConversationService conversationService;

  public ConversationController(ConversationService conversationService) {
    this.conversationService = conversationService;
  }

  @RequestMapping("/page/conversation")
  public String showConversationPage(Model model) {
    model.addAttribute("AllConversations", conversationService.getAllConversation());

    return "client/ConversationPage/conversationPage";
  }

  @RequestMapping("/page/conversation/delete/{id}")
  public String deleteConversationPage(@PathVariable("id") Long id) {
    conversationService.deleteConversation(id);
    return "redirect:/page/conversation";
  }

  @GetMapping("/page/conversation/view/{id}")
  public String viewConversation(
      @PathVariable("id") Long id,
      Model model) {

    model.addAttribute("conversationId", id);

    return "client/homePage/homePage";
  }
}
