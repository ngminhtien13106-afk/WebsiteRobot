package vn.websiteRobot.Controller.user;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.http.MediaType;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import vn.websiteRobot.Domain.ChatHistory;
import vn.websiteRobot.Domain.DTO.ChatHistoryResponse;
import vn.websiteRobot.Service.ChatHistoryService;
import vn.websiteRobot.Service.ConversationService;
import vn.websiteRobot.Service.ModelQwenService;
import vn.websiteRobot.Service.SentenceChunker;

@Controller
public class HomePageController {
  private final ModelQwenService modelQwenService;
  private final ChatHistoryService chatHistoryService;
  private final ConversationService conversationService;

  public HomePageController(
      ModelQwenService modelQwenService,
      ChatHistoryService chatHistoryService,
      ConversationService conversationService) {
    this.modelQwenService = modelQwenService;
    this.chatHistoryService = chatHistoryService;
    this.conversationService = conversationService;
  }

  // Hiển thị trang chủ
  @GetMapping("/")
  public String showPage() {
    return "client/homePage/page";
  }



  @GetMapping("/chat")
  public String showChat() {
    return "client/chat/chat";
  }

  @GetMapping("/api/robot/chat/history")
  @ResponseBody
  public List<ChatHistoryResponse> getChatHistory(
      @RequestParam Long conversationId) {

    if (!conversationService.existsById(conversationId)) {
      throw new NoSuchElementException("Conversation not found");
    }

    return chatHistoryService
        .getChatHistory(conversationId)
        .stream()
        .map(item -> new ChatHistoryResponse(
            item.getQuestion(),
            item.getAnswer()))
        .toList();
  }

  // Giữ endpoint đồng bộ cũ làm fallback
  @PostMapping("/api/robot/chat")
  @ResponseBody
  public Map<String, Object> getValueMessage(
      @RequestParam("messageContent") String message,
      @RequestParam("conversationId") Long conversationId,
      @RequestParam("responseLanguage") String responseLanguage) {

    if (!conversationService.existsById(conversationId)) {
      throw new NoSuchElementException("Conversation not found");
    }

    List<ChatHistory> history = chatHistoryService.getChatHistory(conversationId);
    String answer = modelQwenService.chat(message, responseLanguage, history);

    chatHistoryService.saveChatHistory(conversationId, message, answer);

    return Map.of(
        "status", "success",
        "answer", answer,
        "conversationId", conversationId);
  }

  /**
   * Endpoint SSE streaming:
   * - event "token": đẩy từng token text ngay khi Qwen3 sinh ra
   * - event "sentence": đẩy từng câu hoàn chỉnh ngay khi đủ dấu câu để Frontend
   * gọi TTS sớm
   * - event "done": hoàn tất và đã lưu lịch sử hội thoại
   */
  @PostMapping(value = "/api/robot/chat/stream", produces = "text/event-stream;charset=UTF-8")
  public SseEmitter streamMessage(
      @RequestParam("messageContent") String message,
      @RequestParam("conversationId") Long conversationId,
      @RequestParam("responseLanguage") String responseLanguage) {

    SseEmitter emitter = new SseEmitter(180_000L) {
      @Override
      protected void extendResponse(ServerHttpResponse outputMessage) {
        super.extendResponse(outputMessage);
        outputMessage.getHeaders().setContentType(
            new MediaType("text", "event-stream", StandardCharsets.UTF_8));
      }
    };
    AtomicBoolean disconnected = new AtomicBoolean(false);

    emitter.onCompletion(() -> disconnected.set(true));
    emitter.onTimeout(() -> {
      disconnected.set(true);
      emitter.complete();
    });
    emitter.onError(ex -> disconnected.set(true));

    CompletableFuture.runAsync(() -> {
      SentenceChunker chunker = new SentenceChunker();
      AtomicInteger sentenceIndex = new AtomicInteger(0);

      try {
        if (message == null || message.isBlank()) {
          throw new IllegalArgumentException("Tin nhắn không được để trống");
        }
        if (!conversationService.existsById(conversationId)) {
          throw new NoSuchElementException("Conversation not found");
        }

        List<ChatHistory> history = chatHistoryService.getChatHistory(conversationId);
        String fullAnswer = modelQwenService.streamChat(message, responseLanguage, history, token -> {
          if (disconnected.get()) {
            return;
          }

          sendSseEvent(emitter, disconnected, "token", Map.of("token", token));

          List<String> completedSentences = chunker.append(token);
          for (String sentence : completedSentences) {
            int idx = sentenceIndex.getAndIncrement();
            sendSseEvent(
                emitter,
                disconnected,
                "sentence",
                Map.of("index", idx, "text", sentence));
          }
        });

        for (String sentence : chunker.flush()) {
          int idx = sentenceIndex.getAndIncrement();
          sendSseEvent(
              emitter,
              disconnected,
              "sentence",
              Map.of("index", idx, "text", sentence));
        }

        chatHistoryService.saveChatHistory(conversationId, message, fullAnswer);

        sendSseEvent(
            emitter,
            disconnected,
            "done",
            Map.of(
                "status", "success",
                "answer", fullAnswer,
                "conversationId", conversationId));

        if (!disconnected.get()) {
          emitter.complete();
        }

      } catch (Exception e) {
        sendSseEvent(
            emitter,
            disconnected,
            "error",
            Map.of("message", e.getMessage() != null ? e.getMessage() : "Lỗi xử lý streaming"));
        if (!disconnected.get()) {
          emitter.complete();
        }
      }
    });

    return emitter;
  }

  private void sendSseEvent(
      SseEmitter emitter,
      AtomicBoolean disconnected,
      String eventName,
      Object data) {
    if (disconnected.get()) {
      return;
    }
    try {
      emitter.send(SseEmitter.event().name(eventName).data(data));
    } catch (IOException | IllegalStateException e) {
      disconnected.set(true);
    }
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
