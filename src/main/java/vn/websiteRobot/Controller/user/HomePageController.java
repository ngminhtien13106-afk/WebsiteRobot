package vn.websiteRobot.Controller.user;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.servlet.http.HttpSession;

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
import vn.websiteRobot.Service.QuickChatService;
import vn.websiteRobot.Service.QuickChatService.QuickChatResult;
import vn.websiteRobot.Service.SentenceChunker;

@Controller
public class HomePageController {
  private final QuickChatService quickChatService;
  private final ChatHistoryService chatHistoryService;
  private final ConversationService conversationService;

  public HomePageController(
      QuickChatService quickChatService,
      ChatHistoryService chatHistoryService,
      ConversationService conversationService) {
    this.quickChatService = quickChatService;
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

  // Endpoint đồng bộ cho /chat (trả JSON kèm ragUsed, ragSources, webSearchUsed,
  // webSources)
  @PostMapping("/api/robot/chat")
  @ResponseBody
  public Map<String, Object> getValueMessage(
      @RequestParam("messageContent") String message,
      @RequestParam("conversationId") Long conversationId,
      @RequestParam("responseLanguage") String responseLanguage,
      @RequestParam(value = "cvSessionId", required = false) String cvSessionId,
      @RequestParam(value = "useWebSearch", defaultValue = "false") boolean useWebSearch,
      HttpSession httpSession) {

    if (!conversationService.existsById(conversationId)) {
      throw new NoSuchElementException("Conversation not found");
    }

    String effectiveCvSessionId = resolveCvSessionId(cvSessionId, httpSession);
    List<ChatHistory> history = chatHistoryService.getChatHistory(conversationId);
    QuickChatResult result = quickChatService.chat(
        message,
        responseLanguage,
        history,
        effectiveCvSessionId,
        useWebSearch);

    if (!result.error()) {
      chatHistoryService.saveChatHistory(conversationId, message, result.answer());
    }

    return buildChatResponsePayload(conversationId, result);
  }

  /**
   * Endpoint SSE cho /chat (trò chuyện tự do bằng qwen3:1.7b + RAG + Web Search):
   * - event "token": đẩy từng cụm chữ để hiển thị mượt
   * - event "sentence": đẩy từng câu hoàn chỉnh để Frontend gọi TTS
   * - event "done": hoàn tất kèm ragUsed, ragSources, webSearchUsed, webSources,
   * error và đã lưu lịch sử (khi không lỗi)
   */
  @PostMapping(value = "/api/robot/chat/stream", produces = "text/event-stream;charset=UTF-8")
  public SseEmitter streamMessage(
      @RequestParam("messageContent") String message,
      @RequestParam("conversationId") Long conversationId,
      @RequestParam("responseLanguage") String responseLanguage,
      @RequestParam(value = "cvSessionId", required = false) String cvSessionId,
      @RequestParam(value = "useWebSearch", defaultValue = "false") boolean useWebSearch,
      HttpSession httpSession) {

    String effectiveCvSessionId = resolveCvSessionId(cvSessionId, httpSession);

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
        QuickChatResult result = quickChatService.chat(
            message,
            responseLanguage,
            history,
            effectiveCvSessionId,
            useWebSearch);

        if (disconnected.get()) {
          return;
        }

        if (result.error()) {
          sendSseEvent(emitter, disconnected, "done", buildChatResponsePayload(conversationId, result));
          if (!disconnected.get()) {
            emitter.complete();
          }
          return;
        }

        String fullAnswer = result.answer();
        if (fullAnswer == null || fullAnswer.isBlank()) {
          return;
        }

        quickChatService.emitAsTokens(fullAnswer, token -> {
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
        }, disconnected::get);

        if (disconnected.get()) {
          return;
        }

        for (String sentence : chunker.flush()) {
          int idx = sentenceIndex.getAndIncrement();
          sendSseEvent(
              emitter,
              disconnected,
              "sentence",
              Map.of("index", idx, "text", sentence));
        }

        chatHistoryService.saveChatHistory(conversationId, message, fullAnswer);

        sendSseEvent(emitter, disconnected, "done", buildChatResponsePayload(conversationId, result));

        if (!disconnected.get()) {
          emitter.complete();
        }

      } catch (Exception e) {
        sendSseEvent(
            emitter,
            disconnected,
            "error",
            Map.of("message", e.getMessage() != null ? e.getMessage() : "Lỗi xử lý trò chuyện"));
        if (!disconnected.get()) {
          emitter.complete();
        }
      }
    });

    return emitter;
  }

  private String resolveCvSessionId(String cvSessionId, HttpSession httpSession) {
    if (cvSessionId != null && !cvSessionId.isBlank()) {
      return cvSessionId.trim();
    }
    return httpSession != null ? httpSession.getId() : null;
  }

  private Map<String, Object> buildChatResponsePayload(Long conversationId, QuickChatResult result) {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("status", result.error() ? "error" : "success");
    payload.put("answer", result.answer());
    payload.put("conversationId", conversationId);
    payload.put("ragUsed", result.ragUsed());
    payload.put("ragSources", result.ragSources());
    payload.put("ragBadge", result.ragBadge() != null ? result.ragBadge() : "");
    payload.put("webSearchUsed", result.webSearchUsed());
    payload.put("webSources", result.webSources());
    payload.put("webSearchNote", result.webSearchNote());
    payload.put("webSearchStatus", result.webSearchStatus());
    payload.put("timingMs", result.timingMs());
    payload.put("error", result.error());
    if (result.errorCode() != null) {
      payload.put("errorCode", result.errorCode());
    }
    return payload;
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
