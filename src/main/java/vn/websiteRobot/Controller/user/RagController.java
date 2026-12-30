package vn.websiteRobot.Controller.user;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import vn.websiteRobot.Service.rag.RagModels.RagDebugRequest;
import vn.websiteRobot.Service.rag.RagModels.RagDebugResponse;
import vn.websiteRobot.Service.rag.RagModels.RagStatusResponse;
import vn.websiteRobot.Service.rag.RagService;

@RestController
@RequestMapping("/api/rag")
public class RagController {

  private final RagService ragService;

  public RagController(RagService ragService) {
    this.ragService = ragService;
  }

  @GetMapping("/status")
  public ResponseEntity<RagStatusResponse> status() {
    return ResponseEntity.ok(ragService.getStatus());
  }

  @PostMapping("/debug-retrieve")
  public ResponseEntity<RagDebugResponse> debugRetrieve(@RequestBody RagDebugRequest request) {
    return ResponseEntity.ok(ragService.debugRetrieve(request));
  }
}
