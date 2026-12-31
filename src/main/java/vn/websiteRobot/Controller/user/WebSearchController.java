package vn.websiteRobot.Controller.user;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import vn.websiteRobot.Service.WebSearchService;
import vn.websiteRobot.Service.WebSearchService.WebSearchStatus;

@RestController
@RequestMapping("/api/web-search")
public class WebSearchController {

  private final WebSearchService webSearchService;

  public WebSearchController(WebSearchService webSearchService) {
    this.webSearchService = webSearchService;
  }

  @GetMapping("/status")
  public ResponseEntity<WebSearchStatus> status() {
    return ResponseEntity.ok(webSearchService.getStatus());
  }
}
