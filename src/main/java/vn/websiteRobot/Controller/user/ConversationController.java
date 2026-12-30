package vn.websiteRobot.Controller.user;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import vn.websiteRobot.Domain.Conversation;
import vn.websiteRobot.Service.ConversationService;

@Controller
public class ConversationController {
  private final ConversationService conversationService;

  public ConversationController(ConversationService conversationService) {
    this.conversationService = conversationService;
  }

  @RequestMapping({ "/page/conversation", "/history" })
  public String showConversationPage(Model model, @RequestParam(name = "page", defaultValue = "1") int page) {
    int safePage = Math.max(1, page);
    Pageable pageable = PageRequest.of(safePage - 1, 10);
    Page<Conversation> pagesize = conversationService.getAllConversation(pageable);

    int totalPages = pagesize.getTotalPages();
    if (totalPages > 0 && safePage > totalPages) {
      safePage = totalPages;
      pagesize = conversationService.getAllConversation(PageRequest.of(safePage - 1, 10));
    }

    List<Conversation> listConver = pagesize.getContent();
    model.addAttribute("currentPage", safePage);
    model.addAttribute("AllConversations", listConver);
    model.addAttribute("totalPage", totalPages);

    return "client/ConversationPage/conversationPage";
  }

  @PostMapping("/page/conversation/delete/{id}")
  public String deleteConversationPage(@PathVariable("id") Long id) {
    conversationService.deleteConversation(id);
    return "redirect:/page/conversation";
  }

  @GetMapping("/page/conversation/view/{id}")
  public String viewConversation(
      @PathVariable("id") Long id,
      Model model) {

    if (!conversationService.existsById(id)) {
      return "redirect:/page/conversation";
    }

    model.addAttribute("conversationId", id);

    return "client/chat/chat";
  }
}
