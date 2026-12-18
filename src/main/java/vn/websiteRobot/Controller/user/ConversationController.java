package vn.websiteRobot.Controller.user;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;

@Controller
public class ConversationController {

  @RequestMapping("/page/conversation")
  public String showConversationPage() {
    return "client/ConversationPage/conversationPage";
  }
}
