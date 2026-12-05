package vn.websiteRobot.Controller.user;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
public class HomePageController {

  @RequestMapping("/")
  public String showHomePage() {
    return "client/homePage/homePage";
  }

  @RequestMapping(value = "/api/robot/chat", method = RequestMethod.POST)
  public String getValueMessage(@RequestParam("message") String message) {
    System.out.println("Tin nhắn người dùng: " + message);
    return "redirect:/";
  }
}
