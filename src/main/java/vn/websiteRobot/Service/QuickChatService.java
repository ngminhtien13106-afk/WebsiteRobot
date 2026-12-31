package vn.websiteRobot.Service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import vn.websiteRobot.Domain.ChatHistory;
import vn.websiteRobot.Domain.DTO.WebSearchResult;
import vn.websiteRobot.Service.WebSearchService.WebSearchOutcome;
import vn.websiteRobot.Service.rag.RagModels.RagContextResult;
import vn.websiteRobot.Service.rag.RagModels.RetrievedChunk;
import vn.websiteRobot.Service.rag.RagService;

/**
 * Luồng trò chuyện tự do chuyên biệt cho trang "Phòng trò chuyện" (/chat):
 * - Gọi trực tiếp model gốc qwen3:1.7b trên Ollama (stream=false, think=false),
 * TUYỆT ĐỐI không dùng model interview-bot hay kịch bản phỏng vấn cứng.
 * - Tích hợp thông minh RagService (bỏ qua câu xã giao ngắn, chỉ bơm top-2 đoạn
 * >= 0.50, <= 900 ký tự).
 * - Gửi tối đa 8 tin nhắn lịch sử gần nhất để nhẹ RAM và giữ ngữ cảnh tự nhiên.
 */
@Service
public class QuickChatService {

  private static final Logger log = LoggerFactory.getLogger(QuickChatService.class);

  public static final String DEFAULT_QUICK_CHAT_MODEL = "qwen3:1.7b";
  public static final int MAX_HISTORY_MESSAGES = 8;
  public static final int MAX_HISTORY_MESSAGES_WEB_SEARCH = 4;
  public static final int RAG_TOP_K = 2;
  public static final double RAG_MIN_SCORE = 0.50;
  public static final int RAG_MAX_CONTEXT_CHARS = 900;
  public static final int COMBINED_CONTEXT_MAX_CHARS = 750;
  public static final int MIN_WEB_SEARCH_QUERY_LENGTH = 8;
  private static final int MIN_RAG_QUERY_LENGTH = 12;

  private static final ExecutorService PARALLEL_CONTEXT_EXECUTOR = Executors.newCachedThreadPool(new ThreadFactory() {
    private final AtomicInteger seq = new AtomicInteger(1);

    @Override
    public Thread newThread(Runnable r) {
      Thread t = new Thread(r, "quickchat-ctx-" + seq.getAndIncrement());
      t.setDaemon(true);
      return t;
    }
  });

  private static final Pattern THINK_BLOCK_PATTERN = Pattern.compile("<think>[\\s\\S]*?</think>",
      Pattern.CASE_INSENSITIVE);
  private static final Pattern UNCLOSED_THINK_PATTERN = Pattern.compile("<think>[\\s\\S]*$", Pattern.CASE_INSENSITIVE);
  private static final Pattern MARKDOWN_LINK_PATTERN = Pattern.compile("\\[([^\\]]+)\\]\\(\\s*https?://[^\\s)]+\\s*\\)",
      Pattern.CASE_INSENSITIVE);
  private static final Pattern RAW_URL_PATTERN = Pattern.compile("(?i)\\(?\\b(?:https?://|www\\.)[^\\s)\\]<>\"']+\\)?");
  private static final Pattern PUNCTUATION_PATTERN = Pattern.compile("[\\p{Punct}？！。、，]+");
  private static final Pattern GREETING_COMPOSITE_PATTERN = Pattern.compile(
      "^(?:xin chao|chao|chao ban|chao robot|chao lingoprep|hello|hi|hey|good morning|good afternoon|good evening)"
          + "(?:\\s+(?:ban ten la gi|ban ten gi|ten ban la gi|ban la ai|ban khoe khong|khoe khong|ban lam duoc gi"
          + "|what is your name|whats your name|who are you|how are you|nice to meet you))?$");

  private static final Set<String> SMALL_TALK_EXACT = Set.of(
      "xin chao", "chao", "chao ban", "chao robot", "chao lingoprep", "chao em", "chao anh", "chao chi",
      "ban la ai", "ban ten gi", "ban ten la gi", "ten ban la gi", "ten cua ban la gi",
      "ban khoe khong", "khoe khong", "hom nay the nao", "ban lam duoc gi", "gioi thieu ve ban",
      "cam on", "cam on ban", "cam on nhieu", "cam on nhe", "cam on nha",
      "tam biet", "hen gap lai", "ok", "oke", "okay", "uk", "u", "um", "vang", "da", "ro roi", "hieu roi",
      "tot qua", "hay qua", "tuyet voi", "duoc roi",
      "hi", "hello", "hey", "good morning", "good afternoon", "good evening",
      "who are you", "what is your name", "whats your name", "how are you", "nice to meet you",
      "thank you", "thanks", "thanks a lot", "bye", "goodbye", "see you", "cool", "great", "got it", "sure",
      "こんにちは", "こんばんは", "おはよう", "おはようございます", "ありがとう", "ありがとうございます",
      "お名前は", "あなたは誰", "はじめまして", "さようなら", "はい", "わかりました",
      "안녕", "안녕하세요", "고마워", "감사합니다", "이름이 뭐예요", "누구세요", "반갑습니다", "네", "알겠습니다", "잘 가요");

  private static final Set<String> DOMAIN_KEYWORDS = Set.of(
      "java", "spring", "springboot", "boot", "sql", "mysql", "postgres", "postgresql", "database",
      "index", "n+1", "jpa", "hibernate", "rest", "api", "restful", "jwt", "auth", "authentication",
      "authorization", "oauth", "csrf", "xss", "redis", "cache", "caching", "docker", "kafka",
      "transaction", "transactional", "acid", "lock", "concurrency", "debug", "logging", "latency",
      "performance", "backend", "frontend", "microservice", "microservices", "http", "idempotent", "idempotency",
      "star", "cv", "jd", "resume", "portfolio", "roas", "cac", "kpi", "roi", "crm", "seo", "sem",
      "sales", "marketing", "cskh", "admin", "keigo", "kinh ngu", "phong van", "interview",
      "tuyen dung", "ung tuyen", "du an", "project", "kinh nghiem", "ky nang", "skill",
      "b2b", "b2c", "funnel", "conversion", "sla", "ticket", "explain", "bcrypt", "argon2",
      "ioc", "bean", "singleton", "controller", "exception");

  public record WebSource(String title, String url) {
  }

  public record ChatTiming(
      long webSearchMs,
      long ragMs,
      long ollamaMs,
      long totalMs) {
    public static ChatTiming zero() {
      return new ChatTiming(0L, 0L, 0L, 0L);
    }
  }

  public record QuickChatResult(
      String answer,
      boolean ragUsed,
      List<String> ragSources,
      String ragBadge,
      boolean webSearchUsed,
      List<WebSource> webSources,
      String webSearchNote,
      String webSearchStatus,
      ChatTiming timingMs,
      boolean error,
      String errorCode) {

    public static QuickChatResult success(String answer, boolean ragUsed, List<String> ragSources, String ragBadge) {
      return success(answer, ragUsed, ragSources, ragBadge, false, List.of(), null, "unused", ChatTiming.zero());
    }

    public static QuickChatResult success(
        String answer,
        boolean ragUsed,
        List<String> ragSources,
        String ragBadge,
        boolean webSearchUsed,
        List<WebSource> webSources,
        String webSearchNote,
        String webSearchStatus) {
      return success(answer, ragUsed, ragSources, ragBadge, webSearchUsed, webSources, webSearchNote, webSearchStatus,
          ChatTiming.zero());
    }

    public static QuickChatResult success(
        String answer,
        boolean ragUsed,
        List<String> ragSources,
        String ragBadge,
        boolean webSearchUsed,
        List<WebSource> webSources,
        String webSearchNote,
        String webSearchStatus,
        ChatTiming timingMs) {
      return new QuickChatResult(
          answer,
          ragUsed,
          ragSources != null ? List.copyOf(ragSources) : List.of(),
          ragBadge,
          webSearchUsed,
          webSources != null ? List.copyOf(webSources) : List.of(),
          webSearchNote,
          webSearchStatus,
          timingMs != null ? timingMs : ChatTiming.zero(),
          false,
          null);
    }

    public static QuickChatResult ollamaError(String localizedMessage) {
      return ollamaError(localizedMessage, ChatTiming.zero());
    }

    public static QuickChatResult ollamaError(String localizedMessage, ChatTiming timingMs) {
      return new QuickChatResult(
          localizedMessage,
          false,
          List.of(),
          null,
          false,
          List.of(),
          null,
          "unused",
          timingMs != null ? timingMs : ChatTiming.zero(),
          true,
          "OLLAMA_UNAVAILABLE");
    }
  }

  private final HttpClient httpClient;
  private final ObjectMapper objectMapper;
  private final RagService ragService;
  private final WebSearchService webSearchService;
  private final String apiUrl;
  private final String model;

  public QuickChatService(
      String apiUrl,
      String configuredModel,
      ObjectMapper objectMapper,
      RagService ragService) {
    this(apiUrl, configuredModel, objectMapper, ragService, null);
  }

  @Autowired
  public QuickChatService(
      @Value("${ollama.api.url:http://localhost:11434}") String apiUrl,
      @Value("${ollama.quick-chat.model:qwen3:1.7b}") String configuredModel,
      ObjectMapper objectMapper,
      RagService ragService,
      WebSearchService webSearchService) {
    this.apiUrl = apiUrl;
    this.model = resolveSafeModel(configuredModel);
    this.objectMapper = objectMapper;
    this.ragService = ragService;
    this.webSearchService = webSearchService;
    this.httpClient = HttpClient.newBuilder()
        .version(HttpClient.Version.HTTP_1_1)
        .connectTimeout(Duration.ofSeconds(10))
        .build();
  }

  public QuickChatResult chat(String message, String responseLanguage, List<ChatHistory> history) {
    return chat(message, responseLanguage, history, null, false);
  }

  public QuickChatResult chat(
      String message,
      String responseLanguage,
      List<ChatHistory> history,
      String cvSessionId) {
    return chat(message, responseLanguage, history, cvSessionId, false);
  }

  public QuickChatResult chat(
      String message,
      String responseLanguage,
      List<ChatHistory> history,
      String cvSessionId,
      boolean useWebSearch) {

    if (message == null || message.isBlank()) {
      throw new IllegalArgumentException("Tin nhắn không được để trống");
    }

    long totalStartNs = System.nanoTime();
    String trimmedMessage = message.trim();
    String targetLanguage = normalizeResponseLanguage(responseLanguage);

    AtomicLong webSearchMsRef = new AtomicLong(0L);
    AtomicLong ragMsRef = new AtomicLong(0L);

    boolean willRunWebSearch = useWebSearch
        && webSearchService != null
        && webSearchService.isEnabled()
        && shouldTriggerWebSearch(trimmedMessage);

    // Tránh Model Thrashing trên máy 8 GB RAM:
    // Nếu đang bật Web Search và RAG đang dùng Ollama embedding -> BỎ QUA RAG để
    // Ollama không gỡ qwen3:1.7b khỏi RAM.
    boolean ragUsesOllama = ragService != null && isRagUsingOllamaEmbedding();
    boolean willRunRag = ragService != null
        && shouldTriggerRag(trimmedMessage)
        && !(useWebSearch && ragUsesOllama);

    WebSearchOutcome webOutcome = null;
    RagContextResult ragContext = RagContextResult.empty();

    if (willRunWebSearch && willRunRag) {
      // Chạy Web Search và RAG cục bộ (ONNX/keyword) SONG SONG để cắt giảm tối đa
      // thời gian chờ
      String searchQuery = buildWebSearchQuery(trimmedMessage);
      CompletableFuture<WebSearchOutcome> webFuture = CompletableFuture.supplyAsync(() -> {
        long t0 = System.nanoTime();
        try {
          return webSearchService.search(searchQuery);
        } catch (Exception e) {
          log.warn("Lỗi bất ngờ khi tìm kiếm web cho /chat, tự fallback: {}", e.getMessage());
          return WebSearchOutcome.fallback(
              webSearchService.getActiveProvider(),
              "Tìm kiếm web tạm chậm hoặc bị giới hạn, đã trả lời bằng kiến thức cục bộ.");
        } finally {
          webSearchMsRef.set(nanosToMillis(System.nanoTime() - t0));
        }
      }, PARALLEL_CONTEXT_EXECUTOR);

      CompletableFuture<RagContextResult> ragFuture = CompletableFuture.supplyAsync(() -> {
        long t0 = System.nanoTime();
        try {
          return ragService.retrieveForQuickChat(
              cvSessionId,
              trimmedMessage,
              1,
              RAG_MIN_SCORE,
              Math.min(RAG_MAX_CONTEXT_CHARS, 350));
        } catch (Exception e) {
          log.warn("Bỏ qua truy xuất RAG cho /chat do lỗi cục bộ: {}", e.getMessage());
          return RagContextResult.empty();
        } finally {
          ragMsRef.set(nanosToMillis(System.nanoTime() - t0));
        }
      }, PARALLEL_CONTEXT_EXECUTOR);

      CompletableFuture.allOf(webFuture, ragFuture).join();
      webOutcome = webFuture.join();
      ragContext = ragFuture.join();
    } else {
      if (willRunWebSearch) {
        String searchQuery = buildWebSearchQuery(trimmedMessage);
        long t0 = System.nanoTime();
        try {
          webOutcome = webSearchService.search(searchQuery);
        } catch (Exception e) {
          log.warn("Lỗi bất ngờ khi tìm kiếm web cho /chat, tự fallback: {}", e.getMessage());
          webOutcome = WebSearchOutcome.fallback(
              webSearchService.getActiveProvider(),
              "Tìm kiếm web tạm chậm hoặc bị giới hạn, đã trả lời bằng kiến thức cục bộ.");
        } finally {
          webSearchMsRef.set(nanosToMillis(System.nanoTime() - t0));
        }
      }

      if (willRunRag) {
        long t0 = System.nanoTime();
        try {
          ragContext = ragService.retrieveForQuickChat(
              cvSessionId,
              trimmedMessage,
              useWebSearch ? 1 : RAG_TOP_K,
              RAG_MIN_SCORE,
              useWebSearch ? Math.min(RAG_MAX_CONTEXT_CHARS, 350) : RAG_MAX_CONTEXT_CHARS);
        } catch (Exception e) {
          log.warn("Bỏ qua truy xuất RAG cho /chat do lỗi cục bộ: {}", e.getMessage());
          ragContext = RagContextResult.empty();
        } finally {
          ragMsRef.set(nanosToMillis(System.nanoTime() - t0));
        }
      }
    }

    String webContextBlock = "";
    boolean webSearchUsed = false;
    List<WebSource> webSources = List.of();
    String webSearchNote = null;
    String webSearchStatus = "unused";
    String webProvider = "none";

    if (useWebSearch) {
      if (webSearchService == null || !webSearchService.isEnabled()) {
        webSearchStatus = WebSearchService.STATUS_DISABLED;
      } else if (!shouldTriggerWebSearch(trimmedMessage)) {
        webSearchStatus = WebSearchService.STATUS_SKIPPED;
      } else if (webOutcome != null) {
        webSearchStatus = webOutcome.status();
        webSearchNote = webOutcome.note();
        webProvider = webOutcome.providerUsed() != null ? webOutcome.providerUsed() : "none";
        if (webOutcome.hasResults()) {
          webContextBlock = webSearchService.buildPromptContextBlock(webOutcome.results(), currentDate());
          if (!webContextBlock.isBlank()) {
            webSearchUsed = true;
            webSources = toWebSources(webOutcome.results());
            webSearchNote = null;
          }
        }
      }
    }

    Map<String, Object> payload = buildOllamaPayload(
        trimmedMessage,
        targetLanguage,
        history,
        ragContext,
        webContextBlock,
        useWebSearch);

    long ollamaStartNs = System.nanoTime();
    try {
      String rawContent = callOllama(payload);
      long ollamaMs = nanosToMillis(System.nanoTime() - ollamaStartNs);
      long totalMs = nanosToMillis(System.nanoTime() - totalStartNs);
      ChatTiming timing = new ChatTiming(webSearchMsRef.get(), ragMsRef.get(), ollamaMs, totalMs);

      log.info("[QuickChat Timing] webSearchMs={}, ragMs={}, ollamaMs={}, totalMs={}, provider={}",
          timing.webSearchMs(), timing.ragMs(), timing.ollamaMs(), timing.totalMs(), webProvider);

      String cleanedAnswer = cleanReply(rawContent);
      if (cleanedAnswer.isBlank()) {
        return QuickChatResult.ollamaError(buildOllamaUnavailableMessage(targetLanguage), timing);
      }

      boolean ragUsed = ragContext != null && ragContext.hasContext();
      List<String> ragSources = ragUsed ? extractRagSources(ragContext) : List.of();
      String ragBadge = ragUsed ? ragContext.badgeLabel() : null;

      return QuickChatResult.success(
          cleanedAnswer,
          ragUsed,
          ragSources,
          ragBadge,
          webSearchUsed,
          webSources,
          webSearchNote,
          webSearchStatus,
          timing);
    } catch (Exception e) {
      long ollamaMs = nanosToMillis(System.nanoTime() - ollamaStartNs);
      long totalMs = nanosToMillis(System.nanoTime() - totalStartNs);
      ChatTiming timing = new ChatTiming(webSearchMsRef.get(), ragMsRef.get(), ollamaMs, totalMs);

      log.info("[QuickChat Timing] webSearchMs={}, ragMs={}, ollamaMs={}, totalMs={}, provider={}",
          timing.webSearchMs(), timing.ragMs(), timing.ollamaMs(), timing.totalMs(), webProvider);
      log.warn("Không thể gọi Ollama ({}) cho /chat: {}", model, e.getMessage());
      return QuickChatResult.ollamaError(buildOllamaUnavailableMessage(targetLanguage), timing);
    }
  }

  public void emitAsTokens(String text, Consumer<String> onToken, BooleanSupplier isCancelled) {
    if (text == null || text.isEmpty() || onToken == null) {
      return;
    }
    BooleanSupplier cancelCheck = isCancelled != null ? isCancelled : () -> false;
    int i = 0;
    int len = text.length();
    while (i < len) {
      if (cancelCheck.getAsBoolean()) {
        return;
      }
      int next = i;
      while (next < len && !Character.isWhitespace(text.charAt(next))) {
        next++;
      }
      while (next < len && Character.isWhitespace(text.charAt(next))) {
        next++;
      }
      onToken.accept(text.substring(i, next));
      i = next;
    }
  }

  /**
   * Quyết định thông minh có nên gọi RAG hay không:
   * - Bỏ qua câu chào hỏi / cảm ơn / xã giao ngắn.
   * - Bỏ qua câu ngắn dưới 12 ký tự nếu không chứa từ khóa chuyên môn/CV.
   * - Kích hoạt cho câu hỏi kiến thức, công việc, phỏng vấn hoặc CV.
   */
  public boolean shouldTriggerRag(String message) {
    if (message == null || message.isBlank()) {
      return false;
    }

    String trimmed = message.trim();
    String normalized = normalizeForMatch(trimmed);
    String ascii = stripVietnameseAccents(normalized);

    if (normalized.isEmpty()) {
      return false;
    }

    boolean hasDomainKeyword = containsDomainKeyword(normalized) || containsDomainKeyword(ascii);
    if (hasDomainKeyword) {
      return true;
    }

    if (SMALL_TALK_EXACT.contains(normalized) || SMALL_TALK_EXACT.contains(ascii)) {
      return false;
    }

    if (ascii.length() <= 50 && GREETING_COMPOSITE_PATTERN.matcher(ascii).matches()) {
      return false;
    }

    return trimmed.length() >= MIN_RAG_QUERY_LENGTH;
  }

  /**
   * Quyết định có gọi Web Search khi người dùng bật cờ useWebSearch hay không:
   * - Bỏ qua câu xã giao quá ngắn dưới 8 ký tự (như "hi", "ok", "cảm ơn").
   * - Bỏ qua các câu chào/cảm ơn thuần túy không chứa câu hỏi kiến thức.
   */
  public boolean shouldTriggerWebSearch(String message) {
    if (message == null || message.isBlank()) {
      return false;
    }
    String trimmed = message.trim();
    if (trimmed.length() < MIN_WEB_SEARCH_QUERY_LENGTH) {
      return false;
    }
    String normalized = normalizeForMatch(trimmed);
    String ascii = stripVietnameseAccents(normalized);
    if (normalized.isEmpty()) {
      return false;
    }
    if (SMALL_TALK_EXACT.contains(normalized) || SMALL_TALK_EXACT.contains(ascii)) {
      return false;
    }
    return true;
  }

  public String buildWebSearchQuery(String message) {
    return WebSearchService.normalizeSearchQuery(message);
  }

  protected LocalDate currentDate() {
    return LocalDate.now();
  }

  protected boolean isRagUsingOllamaEmbedding() {
    if (ragService == null) {
      return false;
    }
    try {
      String active = ragService.getStatus().activeProvider();
      return active != null && "ollama".equalsIgnoreCase(active.trim());
    } catch (Exception e) {
      return false;
    }
  }

  private static long nanosToMillis(long nanos) {
    return Math.max(0L, nanos / 1_000_000L);
  }

  Map<String, Object> buildOllamaPayload(
      String userMessage,
      String targetLanguage,
      List<ChatHistory> history,
      RagContextResult ragContext) {
    return buildOllamaPayload(userMessage, targetLanguage, history, ragContext, "", false);
  }

  Map<String, Object> buildOllamaPayload(
      String userMessage,
      String targetLanguage,
      List<ChatHistory> history,
      RagContextResult ragContext,
      String webContextBlock) {
    return buildOllamaPayload(
        userMessage,
        targetLanguage,
        history,
        ragContext,
        webContextBlock,
        webContextBlock != null && !webContextBlock.isBlank());
  }

  Map<String, Object> buildOllamaPayload(
      String userMessage,
      String targetLanguage,
      List<ChatHistory> history,
      RagContextResult ragContext,
      String webContextBlock,
      boolean fastWebMode) {

    StringBuilder systemPrompt = new StringBuilder(buildSystemPrompt(targetLanguage));
    String combinedContext = buildCombinedContextBlock(ragContext, webContextBlock);
    if (!combinedContext.isBlank()) {
      systemPrompt.append("\n\n").append(combinedContext);
    }

    int historyCap = fastWebMode ? MAX_HISTORY_MESSAGES_WEB_SEARCH : MAX_HISTORY_MESSAGES;
    List<Map<String, String>> messages = new ArrayList<>();
    messages.add(Map.of("role", "system", "content", systemPrompt.toString()));
    messages.addAll(buildRecentHistoryMessages(history, historyCap));
    messages.add(Map.of("role", "user", "content", buildUserTurnMessage(userMessage, targetLanguage)));

    Map<String, Object> options = new LinkedHashMap<>();
    options.put("temperature", fastWebMode ? 0.5 : 0.6);
    options.put("top_p", 0.9);
    options.put("repeat_penalty", 1.15);
    options.put("num_ctx", fastWebMode ? 1536 : 2048);
    options.put("num_predict", fastWebMode ? 220 : 320);

    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("model", model);
    payload.put("stream", false);
    payload.put("think", false);
    payload.put("keep_alive", "10m");
    payload.put("options", options);
    payload.put("messages", messages);
    return payload;
  }

  String buildCombinedContextBlock(RagContextResult ragContext, String webContextBlock) {
    boolean hasRag = ragContext != null && ragContext.hasContext()
        && ragContext.promptBlock() != null && !ragContext.promptBlock().isBlank();
    boolean hasWeb = webContextBlock != null && !webContextBlock.isBlank();

    if (!hasRag && !hasWeb) {
      return "";
    }
    if (hasRag && !hasWeb) {
      return ragContext.promptBlock().trim();
    }
    if (!hasRag) {
      return webContextBlock.trim();
    }

    // Khi có cả RAG cục bộ và Web Search, khóa chặt tổng <= 750 ký tự (ưu tiên giữ
    // trọn khối Web Search <= 650 ký tự)
    String web = webContextBlock.trim();
    String compactRag = compactRagForCombinedContext(ragContext);
    if (compactRag.length() + 2 + web.length() <= COMBINED_CONTEXT_MAX_CHARS) {
      return compactRag + "\n\n" + web;
    }

    int ragBudget = COMBINED_CONTEXT_MAX_CHARS - web.length() - 2;
    if (ragBudget <= 40) {
      return web.length() <= COMBINED_CONTEXT_MAX_CHARS
          ? web
          : web.substring(0, COMBINED_CONTEXT_MAX_CHARS);
    }
    String trimmedRag = compactRag.length() <= ragBudget
        ? compactRag
        : compactRag.substring(0, ragBudget - 3).trim() + "...";
    return trimmedRag + "\n\n" + web;
  }

  private String compactRagForCombinedContext(RagContextResult ragContext) {
    if (ragContext.chunks() != null && !ragContext.chunks().isEmpty()) {
      RetrievedChunk top = ragContext.chunks().get(0);
      String title = top.chunk().title() != null ? top.chunk().title().trim() : "";
      String content = top.chunk().content() != null
          ? top.chunk().content().replaceAll("\\s+", " ").trim()
          : "";
      if (!content.isEmpty()) {
        return title.isEmpty()
            ? "Tri thức cục bộ: " + content
            : "Tri thức cục bộ (" + title + "): " + content;
      }
    }
    return ragContext.promptBlock().trim();
  }

  private List<WebSource> toWebSources(List<WebSearchResult> results) {
    if (results == null || results.isEmpty()) {
      return List.of();
    }
    List<WebSource> sources = new ArrayList<>(Math.min(results.size(), WebSearchService.DEFAULT_MAX_RESULTS));
    for (WebSearchResult r : results) {
      if (r == null || r.url() == null || r.url().isBlank()) {
        continue;
      }
      String title = (r.title() != null && !r.title().isBlank()) ? r.title().trim() : r.url().trim();
      sources.add(new WebSource(title, r.url().trim()));
      if (sources.size() >= WebSearchService.DEFAULT_MAX_RESULTS) {
        break;
      }
    }
    return sources;
  }

  protected String callOllama(Map<String, Object> payload) {
    try {
      String jsonBody = objectMapper.writeValueAsString(payload);

      HttpRequest request = HttpRequest.newBuilder()
          .uri(URI.create(apiUrl + "/api/chat"))
          .timeout(Duration.ofSeconds(60))
          .header("Content-Type", "application/json")
          .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
          .build();

      HttpResponse<String> response = httpClient.send(
          request,
          HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

      if (response.statusCode() != 200) {
        throw new RuntimeException("Ollama HTTP " + response.statusCode() + ": " + response.body());
      }

      JsonNode root = objectMapper.readTree(response.body());
      if (root.has("error")) {
        throw new RuntimeException("Ollama error: " + root.path("error").asText());
      }

      String content = root.path("message").path("content").asText("");
      if (content.isBlank()) {
        throw new RuntimeException("Ollama trả về nội dung rỗng");
      }
      return content;
    } catch (IOException e) {
      throw new RuntimeException("Không thể kết nối Ollama: " + e.getMessage(), e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new RuntimeException("Yêu cầu Ollama bị gián đoạn", e);
    }
  }

  public static String stripThinkTags(String text) {
    if (text == null) {
      return "";
    }
    String withoutClosed = THINK_BLOCK_PATTERN.matcher(text).replaceAll("");
    return UNCLOSED_THINK_PATTERN.matcher(withoutClosed).replaceAll("");
  }

  public static String cleanReply(String rawText) {
    String noThink = stripThinkTags(rawText);
    String withoutMdLinks = MARKDOWN_LINK_PATTERN.matcher(noThink).replaceAll("$1");
    String withoutRawUrls = RAW_URL_PATTERN.matcher(withoutMdLinks).replaceAll("");
    String plain = withoutRawUrls
        .replaceAll("```[\\s\\S]*?```", " ")
        .replaceAll("[*_`#]+", "")
        .replaceAll("(?m)^\\s*[-•]\\s+", "")
        .replaceAll("\\(\\s*\\)", "")
        .replaceAll("\\[\\s*\\]", "")
        .replaceAll("\\s+([.,!?;:])", "$1")
        .replaceAll("\\s+", " ")
        .trim();
    return stripEmojis(plain).replaceAll("\\s+", " ").trim();
  }

  public String buildOllamaUnavailableMessage(String responseLanguage) {
    String targetLanguage = normalizeResponseLanguage(responseLanguage);
    return switch (targetLanguage) {
      case "English" ->
        "Unable to connect to the qwen3:1.7b model on Ollama right now. Please check if Ollama is running and try sending your message again.";
      case "Japanese" ->
        "現在、Ollamaのqwen3:1.7bモデルに接続できません。Ollamaが起動しているか確認してから、もう一度送信してください。";
      case "Korean" ->
        "현재 Ollama의 qwen3:1.7b 모델에 연결할 수 없습니다. Ollama가 실행 중인지 확인한 후 다시 보내 주세요.";
      case "Chinese" ->
        "当前无法连接到 Ollama 上的 qwen3:1.7b 模型，请检查 Ollama 是否已启动后再试。";
      default ->
        "Hiện chưa kết nối được với mô hình qwen3:1.7b trên Ollama. Bạn hãy kiểm tra xem Ollama đang chạy chưa rồi thử gửi lại nhé.";
    };
  }

  String normalizeResponseLanguage(String responseLanguage) {
    if (responseLanguage == null || responseLanguage.isBlank()) {
      return "Vietnamese";
    }
    return switch (responseLanguage.trim().toLowerCase(Locale.ROOT)) {
      case "vietnamese", "vi", "vi-vn" -> "Vietnamese";
      case "japanese", "ja", "ja-jp" -> "Japanese";
      case "korean", "ko", "ko-kr" -> "Korean";
      case "chinese", "zh", "zh-cn" -> "Chinese";
      case "english", "en", "en-us" -> "English";
      default -> responseLanguage.trim();
    };
  }

  private List<Map<String, String>> buildRecentHistoryMessages(List<ChatHistory> history, int maxMessages) {
    if (history == null || history.isEmpty() || maxMessages <= 0) {
      return List.of();
    }

    List<Map<String, String>> collectedReversed = new ArrayList<>(maxMessages);
    for (int i = history.size() - 1; i >= 0 && collectedReversed.size() < maxMessages; i--) {
      ChatHistory turn = history.get(i);
      if (turn == null) {
        continue;
      }
      String answer = turn.getAnswer() != null ? turn.getAnswer().trim() : "";
      String question = turn.getQuestion() != null ? turn.getQuestion().trim() : "";

      if (!answer.isEmpty() && collectedReversed.size() < maxMessages) {
        collectedReversed.add(Map.of("role", "assistant", "content", answer));
      }
      if (!question.isEmpty() && collectedReversed.size() < maxMessages) {
        collectedReversed.add(Map.of("role", "user", "content", question));
      }
    }

    Collections.reverse(collectedReversed);
    return collectedReversed;
  }

  private String buildSystemPrompt(String targetLanguage) {
    return switch (targetLanguage) {
      case "English" ->
        """
            /no_think
            You are LingoPrep, a friendly, smart conversational assistant.
            Mandatory rules:
            - Reply strictly in natural, clear English only.
            - Answer the user's exact question directly and helpfully (for example, if they greet you or ask your name, introduce yourself naturally as LingoPrep; if they ask about work, AI, technology, or study, give practical advice and discuss directly).
            - NEVER force job interview questions and NEVER use canned interviewer templates.
            - Keep responses concise (about 2 to 5 natural spoken sentences) so they sound smooth when read aloud by TTS. Avoid heavy Markdown, bullet lists, symbols, or emojis.
            """;

      case "Japanese" -> """
          /no_think
          あなたは親しみやすく賢い会話アシスタント「LingoPrep」です。
          必須ルール：
          - 必ず自然で丁寧な日本語（です・ます調）のみで回答してください。
          - ユーザーの質問や話題に直接かつ自然に答えてください（挨拶や名前を聞かれたらLingoPrepと自然に名乗り、仕事・AI・技術・学習の相談には実用的なアドバイスを伝えてください）。
          - 無理に面接質問へ誘導したり、定型的な面接官フレーズを差し込んだりしないでください。
          - 音声読み上げ（TTS）で聞きやすいよう、2〜5文程度の簡潔な話し言葉で答え、Markdown記号や箇条書き、絵文字は使わないでください。
          """;

      case "Korean" -> """
          /no_think
          당신은 친근하고 똑똑한 대화형 어시스턴트 LingoPrep입니다.
          필수 규칙:
          - 반드시 자연스럽고 정중한 한국어로만 답변하세요.
          - 사용자가 방금 물어본 내용에 직접적이고 실용적으로 답하세요(인사나 이름을 물으면 LingoPrep이라고 자연스럽게 소개하고, 업무·AI·기술·학습 고민에는 구체적인 조언을 나누세요).
          - 억지로 면접 질문으로 돌리거나 틀에 박힌 면접관 문구를 넣지 마세요.
          - 음성 읽기(TTS)로 듣기 편하도록 2~5문장 분량의 자연스러운 구어체로 답하고, 복잡한 Markdown 기호나 이모티콘은 피하세요.
          """;

      case "Chinese" -> """
          /no_think
          你是友好、聪明的对话助手 LingoPrep。
          必须遵守的规则：
          - 仅使用自然、清晰的简体中文回答。
          - 直接、真诚地回答用户刚才的问题（打招呼或问名字时自然介绍自己是 LingoPrep；聊工作、AI或技术时给出实用建议）。
          - 绝不强行追问面试题，也不要套用死板的面试官话术。
          - 控制在2到5句简洁口语，方便语音朗读（TTS），避免复杂 Markdown 符号和表情符号。
          """;

      default ->
        """
            /no_think
            Bạn là trợ lý trò chuyện LingoPrep thân thiện, thông minh và trả lời thẳng vào câu hỏi của người dùng.
            Quy tắc bắt buộc:
            - Bắt buộc chỉ trả lời bằng Tiếng Việt tự nhiên, gần gũi và lịch sự.
            - Trả lời trực tiếp, đúng điều người dùng vừa hỏi (ví dụ: nếu người dùng chào hỏi hoặc hỏi tên thì giới thiệu tự nhiên mình là LingoPrep; nếu người dùng hỏi về khó khăn khi dùng AI vào công việc hay kiến thức chuyên môn thì trao đổi thẳng và gợi ý thực tế).
            - TUYỆT ĐỐI KHÔNG ép hỏi phỏng vấn, KHÔNG tự nhét các câu mẫu kiểu phỏng vấn như "Tôi ghi nhận hướng làm của bạn...".
            - Trả lời súc tích khoảng 2 đến 5 câu, văn phong tự nhiên dễ nghe khi đọc bằng giọng nói TTS; tránh Markdown rườm rà, ký hiệu thừa hoặc emoji.
            """;
    };
  }

  private String buildUserTurnMessage(String message, String targetLanguage) {
    if (matchesTargetLanguage(message, targetLanguage)) {
      return message;
    }
    return switch (targetLanguage) {
      case "English" -> message + "\n[Please reply strictly in natural English.]";
      case "Japanese" -> message + "\n[必ず自然な日本語のみで回答してください。]";
      case "Korean" -> message + "\n[반드시 자연스러운 한국어로만 답변해 주세요.]";
      case "Chinese" -> message + "\n[请仅用自然的简体中文回答。]";
      default -> message + "\n[Hãy trả lời bằng Tiếng Việt tự nhiên.]";
    };
  }

  private List<String> extractRagSources(RagContextResult ragContext) {
    if (ragContext == null || ragContext.chunks() == null || ragContext.chunks().isEmpty()) {
      return List.of();
    }
    Set<String> sources = new LinkedHashSet<>();
    for (RetrievedChunk hit : ragContext.chunks()) {
      String title = hit.chunk().title();
      if (title != null && !title.isBlank()) {
        sources.add(title.trim());
      } else if (hit.chunk().sourceType() != null) {
        sources.add(hit.chunk().sourceType());
      }
    }
    return new ArrayList<>(sources);
  }

  private String resolveSafeModel(String configuredModel) {
    if (configuredModel == null || configuredModel.isBlank()) {
      return DEFAULT_QUICK_CHAT_MODEL;
    }
    String trimmed = configuredModel.trim();
    if ("interview-bot".equalsIgnoreCase(trimmed)) {
      return DEFAULT_QUICK_CHAT_MODEL;
    }
    return trimmed;
  }

  private boolean containsDomainKeyword(String text) {
    if (text == null || text.isBlank()) {
      return false;
    }
    // Kiểm tra cụm từ khóa nhiều chữ
    for (String kw : DOMAIN_KEYWORDS) {
      if (kw.contains(" ") && text.contains(kw)) {
        return true;
      }
    }
    // Kiểm tra từng token
    String[] parts = text.split("\\s+");
    for (String part : parts) {
      if (DOMAIN_KEYWORDS.contains(part)) {
        return true;
      }
    }
    return false;
  }

  private String normalizeForMatch(String text) {
    String cleaned = PUNCTUATION_PATTERN.matcher(text.toLowerCase(Locale.ROOT)).replaceAll(" ");
    return cleaned.replaceAll("\\s+", " ").trim();
  }

  private String stripVietnameseAccents(String input) {
    String replaced = input.replace('đ', 'd').replace('Đ', 'D');
    String normalized = Normalizer.normalize(replaced, Normalizer.Form.NFD);
    return normalized.replaceAll("\\p{InCombiningDiacriticalMarks}+", "");
  }

  private boolean matchesTargetLanguage(String text, String targetLanguage) {
    if (text == null || text.isBlank()) {
      return false;
    }
    boolean hasHangul = false;
    boolean hasJapaneseKana = false;
    boolean hasCjkIdeograph = false;
    boolean hasVietnameseDiacritic = false;

    for (int i = 0; i < text.length();) {
      int cp = text.codePointAt(i);
      i += Character.charCount(cp);

      if ((cp >= 0xAC00 && cp <= 0xD7AF) || (cp >= 0x1100 && cp <= 0x11FF) || (cp >= 0x3130 && cp <= 0x318F)) {
        hasHangul = true;
      } else if ((cp >= 0x3040 && cp <= 0x309F) || (cp >= 0x30A0 && cp <= 0x30FF)) {
        hasJapaneseKana = true;
      } else if (cp >= 0x4E00 && cp <= 0x9FFF) {
        hasCjkIdeograph = true;
      } else if (isVietnameseChar(cp)) {
        hasVietnameseDiacritic = true;
      }
    }

    return switch (targetLanguage) {
      case "Korean" -> hasHangul;
      case "Japanese" -> hasJapaneseKana;
      case "Chinese" -> hasCjkIdeograph && !hasJapaneseKana && !hasHangul;
      case "Vietnamese" -> hasVietnameseDiacritic && !hasHangul && !hasJapaneseKana;
      default -> !hasVietnameseDiacritic && !hasHangul && !hasJapaneseKana && !hasCjkIdeograph;
    };
  }

  private boolean isVietnameseChar(int cp) {
    return (cp >= 0x1EA0 && cp <= 0x1EF9)
        || cp == 0x0102 || cp == 0x0103
        || cp == 0x0110 || cp == 0x0111
        || cp == 0x0128 || cp == 0x0129
        || cp == 0x0168 || cp == 0x0169
        || cp == 0x01A0 || cp == 0x01A1
        || cp == 0x01AF || cp == 0x01B0
        || cp == 0x00C0 || cp == 0x00E0
        || cp == 0x00C1 || cp == 0x00E1
        || cp == 0x00C2 || cp == 0x00E2
        || cp == 0x00C3 || cp == 0x00E3
        || cp == 0x00C8 || cp == 0x00E8
        || cp == 0x00C9 || cp == 0x00E9
        || cp == 0x00CA || cp == 0x00EA
        || cp == 0x00CC || cp == 0x00EC
        || cp == 0x00CD || cp == 0x00ED
        || cp == 0x00D2 || cp == 0x00F2
        || cp == 0x00D3 || cp == 0x00F3
        || cp == 0x00D4 || cp == 0x00F4
        || cp == 0x00D5 || cp == 0x00F5
        || cp == 0x00D9 || cp == 0x00F9
        || cp == 0x00DA || cp == 0x00FA
        || cp == 0x00DD || cp == 0x00FD;
  }

  private static String stripEmojis(String text) {
    if (text == null || text.isEmpty()) {
      return "";
    }
    StringBuilder sb = new StringBuilder(text.length());
    for (int i = 0; i < text.length();) {
      int cp = text.codePointAt(i);
      i += Character.charCount(cp);
      if ((cp >= 0x1F300 && cp <= 0x1FAFF) || (cp >= 0x2600 && cp <= 0x27BF) || cp == 0xFE0F || cp == 0x200D) {
        continue;
      }
      sb.appendCodePoint(cp);
    }
    return sb.toString();
  }
}
