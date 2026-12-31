package vn.websiteRobot.Service;

import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import vn.websiteRobot.Domain.DTO.WebSearchResult;

/**
 * Dịch vụ tìm kiếm web tốc độ cao cho trang "Phòng luyện nhanh" (/chat):
 * - TUYỆT ĐỐI KHÔNG cào (crawl) nội dung trang đích; chỉ lấy title, url,
 * snippet trực tiếp.
 * - Khóa cứng 2 tầng timeout: connect 1.5s, request 2.5s, trần tổng
 * CompletableFuture.orTimeout = 3.0s.
 * - Dùng HttpClient singleton (connection pooling, không follow redirect thừa)
 * và cache RAM 15 phút / 100 mục.
 * - Hỗ trợ Tavily API (khi có key), DuckDuckGo Lite/HTML và nhánh dự phòng siêu
 * nhanh Wikipedia Search API (1.5s).
 */
@Service
public class WebSearchService {

  private static final Logger log = LoggerFactory.getLogger(WebSearchService.class);

  public static final int DEFAULT_MAX_RESULTS = 3;
  public static final int DEFAULT_MAX_CONTEXT_CHARS = 650;
  public static final int MAX_SNIPPET_CHARS = 200;
  public static final int MAX_TITLE_CHARS = 100;
  public static final int MAX_QUERY_CHARS = 120;
  public static final int CONNECT_TIMEOUT_MS = 1500;
  public static final int DEFAULT_REQUEST_TIMEOUT_MS = 2500;
  public static final long HARD_SEARCH_TIMEOUT_MS = 3000L;
  public static final int WIKIPEDIA_TIMEOUT_MS = 1500;
  public static final int CACHE_MAX_ENTRIES = 100;
  public static final long CACHE_TTL_MS = 15 * 60 * 1000L;

  private static final String TAVILY_ENDPOINT = "https://api.tavily.com/search";
  private static final String DUCKDUCKGO_LITE_BASE = "https://lite.duckduckgo.com/lite/?q=";
  private static final String WIKIPEDIA_API_TEMPLATE = "https://%s.wikipedia.org/w/api.php?action=query&list=search&srsearch=%s&srlimit=%d&utf8=1&format=json";
  private static final String WIKIPEDIA_USER_AGENT = "LingoPrep/1.0 (Local Educational Assistant)";
  private static final String BROWSER_USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36";

  // Singleton HttpClient dùng chung toàn ứng dụng (connection pooling, tắt
  // redirect thừa tránh treo vòng lặp)
  private static final HttpClient SHARED_HTTP_CLIENT = HttpClient.newBuilder()
      .version(HttpClient.Version.HTTP_1_1)
      .followRedirects(HttpClient.Redirect.NEVER)
      .connectTimeout(Duration.ofMillis(CONNECT_TIMEOUT_MS))
      .build();

  private static final ExecutorService SEARCH_EXECUTOR = Executors.newCachedThreadPool(new ThreadFactory() {
    private final AtomicInteger seq = new AtomicInteger(1);

    @Override
    public Thread newThread(Runnable r) {
      Thread t = new Thread(r, "websearch-io-" + seq.getAndIncrement());
      t.setDaemon(true);
      return t;
    }
  });

  protected static final class RateLimitException extends IOException {
    RateLimitException(String message) {
      super(message);
    }
  }

  public static final String STATUS_OK = "ok";
  public static final String STATUS_EMPTY = "empty";
  public static final String STATUS_SKIPPED = "skipped";
  public static final String STATUS_DISABLED = "disabled";
  public static final String STATUS_FALLBACK = "fallback";

  private static final String FALLBACK_NOTE_VI = "Tìm kiếm web tạm chậm hoặc bị giới hạn, đã trả lời bằng kiến thức cục bộ.";

  public record WebSearchOutcome(
      List<WebSearchResult> results,
      String status,
      String providerUsed,
      String note) {

    public boolean hasResults() {
      return results != null && !results.isEmpty();
    }

    public static WebSearchOutcome ok(List<WebSearchResult> results, String providerUsed) {
      List<WebSearchResult> safe = results != null ? List.copyOf(results) : List.of();
      return new WebSearchOutcome(safe, safe.isEmpty() ? STATUS_EMPTY : STATUS_OK, providerUsed, null);
    }

    public static WebSearchOutcome skipped() {
      return new WebSearchOutcome(List.of(), STATUS_SKIPPED, "none", null);
    }

    public static WebSearchOutcome disabled() {
      return new WebSearchOutcome(List.of(), STATUS_DISABLED, "none", null);
    }

    public static WebSearchOutcome fallback(String providerUsed, String note) {
      return new WebSearchOutcome(
          List.of(),
          STATUS_FALLBACK,
          providerUsed != null ? providerUsed : "none",
          (note == null || note.isBlank()) ? FALLBACK_NOTE_VI : note);
    }
  }

  public record WebSearchStatus(
      boolean enabled,
      String activeProvider,
      boolean tavilyConfigured) {
  }

  private record CacheEntry(WebSearchOutcome outcome, long cachedAtMs) {
    boolean isExpired(long nowMs, long ttlMs) {
      return (nowMs - cachedAtMs) > ttlMs;
    }
  }

  private record ProviderSearchResult(List<WebSearchResult> results, String providerUsed) {
  }

  private final boolean enabled;
  private final String configuredProvider;
  private final String tavilyApiKey;
  private final int maxResults;
  private final int maxContextChars;
  private final int timeoutMs;
  private final ObjectMapper objectMapper;
  private final ConcurrentHashMap<String, CacheEntry> cache = new ConcurrentHashMap<>();

  @Autowired
  public WebSearchService(
      @Value("${websearch.enabled:true}") boolean enabled,
      @Value("${websearch.provider:auto}") String configuredProvider,
      @Value("${websearch.tavily.api-key:}") String tavilyApiKey,
      @Value("${websearch.max-results:3}") int maxResults,
      @Value("${websearch.max-context-chars:650}") int maxContextChars,
      @Value("${websearch.timeout-ms:2500}") int timeoutMs,
      ObjectMapper objectMapper) {
    this.enabled = enabled;
    this.configuredProvider = configuredProvider != null ? configuredProvider.trim().toLowerCase(Locale.ROOT) : "auto";
    this.tavilyApiKey = tavilyApiKey != null ? tavilyApiKey.trim() : "";
    this.maxResults = Math.max(1, Math.min(maxResults, DEFAULT_MAX_RESULTS));
    this.maxContextChars = Math.max(380, Math.min(maxContextChars, DEFAULT_MAX_CONTEXT_CHARS));
    this.timeoutMs = Math.max(500, Math.min(timeoutMs, DEFAULT_REQUEST_TIMEOUT_MS));
    this.objectMapper = objectMapper;
  }

  public boolean isEnabled() {
    return enabled;
  }

  public boolean isTavilyConfigured() {
    return !tavilyApiKey.isBlank();
  }

  public int getMaxResults() {
    return maxResults;
  }

  public int getMaxContextChars() {
    return maxContextChars;
  }

  public int getTimeoutMs() {
    return timeoutMs;
  }

  public String getActiveProvider() {
    if (!enabled) {
      return "disabled";
    }
    if ("duckduckgo".equals(configuredProvider)) {
      return "duckduckgo";
    }
    if ("tavily".equals(configuredProvider)) {
      return isTavilyConfigured() ? "tavily" : "duckduckgo";
    }
    return isTavilyConfigured() ? "tavily" : "duckduckgo";
  }

  public WebSearchStatus getStatus() {
    return new WebSearchStatus(enabled, getActiveProvider(), isTavilyConfigured());
  }

  /**
   * Thực thi tìm kiếm với bộ nhớ đệm RAM (TTL 15 phút, tối đa 100 mục)
   * và trần cứng CompletableFuture.orTimeout(3000ms) không bao giờ treo luồng
   * chat.
   */
  public WebSearchOutcome search(String rawQuery) {
    if (!enabled) {
      return WebSearchOutcome.disabled();
    }

    String query = normalizeSearchQuery(rawQuery);
    if (query.isBlank()) {
      return WebSearchOutcome.skipped();
    }

    String cacheKey = query.toLowerCase(Locale.ROOT);
    long now = currentTimeMillis();
    CacheEntry cached = cache.get(cacheKey);
    if (cached != null) {
      if (!cached.isExpired(now, CACHE_TTL_MS)) {
        WebSearchOutcome hit = cached.outcome();
        return new WebSearchOutcome(hit.results(), hit.status(), hit.providerUsed(), hit.note());
      }
      cache.remove(cacheKey, cached);
    }

    String activeProvider = getActiveProvider();
    CompletableFuture<ProviderSearchResult> taskFuture = CompletableFuture.supplyAsync(
        () -> executeProviderSearchUnchecked(query, activeProvider),
        SEARCH_EXECUTOR);

    try {
      ProviderSearchResult resolved = taskFuture
          .orTimeout(HARD_SEARCH_TIMEOUT_MS, TimeUnit.MILLISECONDS)
          .join();

      WebSearchOutcome outcome = WebSearchOutcome.ok(resolved.results(), resolved.providerUsed());
      putCache(cacheKey, outcome, now);
      return outcome;
    } catch (CompletionException ce) {
      taskFuture.cancel(true);
      Throwable cause = ce.getCause() != null ? ce.getCause() : ce;
      if (cause instanceof TimeoutException) {
        log.warn("Tìm kiếm web vượt trần {}ms (provider={}), hủy và fallback ngay.",
            HARD_SEARCH_TIMEOUT_MS, activeProvider);
      } else {
        log.warn("Tìm kiếm web thất bại (provider={}): {}", activeProvider, cause.getMessage());
      }
      return WebSearchOutcome.fallback(activeProvider, FALLBACK_NOTE_VI);
    } catch (Exception e) {
      taskFuture.cancel(true);
      log.warn("Tìm kiếm web thất bại (provider={}): {}", activeProvider, e.getMessage());
      return WebSearchOutcome.fallback(activeProvider, FALLBACK_NOTE_VI);
    }
  }

  private ProviderSearchResult executeProviderSearchUnchecked(String query, String activeProvider) {
    try {
      if ("tavily".equals(activeProvider)) {
        try {
          return new ProviderSearchResult(searchWithTavily(query), "tavily");
        } catch (Exception tavilyEx) {
          if ("auto".equals(configuredProvider)) {
            log.warn("Tavily thất bại ({}), chuyển sang DuckDuckGo/Wikipedia.", tavilyEx.getMessage());
            return searchWithDuckDuckGoOrWiki(query);
          }
          throw tavilyEx;
        }
      }
      return searchWithDuckDuckGoOrWiki(query);
    } catch (InterruptedException ie) {
      Thread.currentThread().interrupt();
      throw new CompletionException(ie);
    } catch (Exception ex) {
      throw new CompletionException(ex);
    }
  }

  public String buildPromptContextBlock(List<WebSearchResult> results, LocalDate today) {
    return buildPromptContextBlock(results, today, this.maxContextChars);
  }

  public String buildPromptContextBlock(List<WebSearchResult> results, LocalDate today, int maxChars) {
    if (results == null || results.isEmpty()) {
      return "";
    }

    int effectiveMaxChars = Math.max(380, Math.min(maxChars, DEFAULT_MAX_CONTEXT_CHARS));
    LocalDate date = today != null ? today : LocalDate.now();
    String header = "Dữ liệu tìm kiếm web mới nhất (ngày hiện tại: " + date + "):\n";
    String footer = "Quy tắc: Tổng hợp chính xác bằng ngôn ngữ đang chọn trong 2–4 câu ngắn gọn. "
        + "TUYỆT ĐỐI KHÔNG chèn đường link URL thô (http/https) hay cú pháp Markdown để TTS đọc mượt. "
        + "Nếu thiếu dữ liệu, hãy nói thẳng chưa tìm thấy thông tin chính xác.";

    int availableForItems = effectiveMaxChars - header.length() - footer.length();
    if (availableForItems <= 40) {
      return "";
    }

    int count = Math.min(results.size(), maxResults);
    StringBuilder itemsBuilder = new StringBuilder();
    int remainingBudget = availableForItems;

    for (int i = 0; i < count; i++) {
      WebSearchResult r = results.get(i);
      if (r == null) {
        continue;
      }
      int remainingItems = count - i;
      int slotBudget = Math.max(40, remainingBudget / remainingItems);

      String prefix = "- [" + (i + 1) + "] ";
      String title = cleanTitle(r.title());
      String snippet = cleanSnippet(r.snippet(), MAX_SNIPPET_CHARS);
      if (title.isBlank() && snippet.isBlank()) {
        continue;
      }

      String rawLine = title.isBlank()
          ? prefix + snippet
          : (snippet.isBlank() ? prefix + title : prefix + title + ": " + snippet);

      int lineLimit = Math.min(slotBudget, remainingBudget) - 1; // chừa 1 ký tự '\n'
      if (lineLimit <= prefix.length() + 8) {
        break;
      }

      String fittedLine = truncateClean(rawLine, lineLimit) + "\n";
      if (itemsBuilder.length() + fittedLine.length() > availableForItems) {
        break;
      }
      itemsBuilder.append(fittedLine);
      remainingBudget = availableForItems - itemsBuilder.length();
    }

    if (itemsBuilder.isEmpty()) {
      return "";
    }

    String block = header + itemsBuilder + footer;
    if (block.length() > effectiveMaxChars) {
      return block.substring(0, effectiveMaxChars);
    }
    return block;
  }

  public static String normalizeSearchQuery(String rawQuery) {
    if (rawQuery == null) {
      return "";
    }
    String cleaned = rawQuery
        .replaceAll("[\\r\\n\\t]+", " ")
        .replaceAll("\\s+", " ")
        .trim();
    if (cleaned.length() <= MAX_QUERY_CHARS) {
      return cleaned;
    }
    return truncateWordBoundary(cleaned, MAX_QUERY_CHARS);
  }

  public static String decodeDuckDuckGoUrl(String rawHref) {
    if (rawHref == null || rawHref.isBlank()) {
      return null;
    }
    String href = rawHref.trim();

    int uddgIdx = href.indexOf("uddg=");
    if (uddgIdx >= 0) {
      String rest = href.substring(uddgIdx + 5);
      int ampIdx = rest.indexOf('&');
      String encoded = ampIdx >= 0 ? rest.substring(0, ampIdx) : rest;
      try {
        href = URLDecoder.decode(encoded, StandardCharsets.UTF_8).trim();
      } catch (IllegalArgumentException e) {
        return null;
      }
    } else if (href.startsWith("//")) {
      href = "https:" + href;
    }

    String lower = href.toLowerCase(Locale.ROOT);
    if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
      return null;
    }
    if (lower.contains("duckduckgo.com/y.js") || lower.contains("duckduckgo.com/l/")) {
      return null;
    }
    return href;
  }

  public static String cleanSnippet(String rawSnippet, int maxChars) {
    if (rawSnippet == null || rawSnippet.isBlank()) {
      return "";
    }
    String text = Jsoup.parse(rawSnippet).text()
        .replaceAll("[\\r\\n\\t]+", " ")
        .replaceAll("\\s+", " ")
        .trim();
    int limit = Math.max(40, Math.min(maxChars, MAX_SNIPPET_CHARS));
    return truncateClean(text, limit);
  }

  public static String cleanTitle(String rawTitle) {
    if (rawTitle == null || rawTitle.isBlank()) {
      return "";
    }
    String text = Jsoup.parse(rawTitle).text()
        .replaceAll("[\\r\\n\\t]+", " ")
        .replaceAll("\\s+", " ")
        .trim();
    return truncateClean(text, MAX_TITLE_CHARS);
  }

  /**
   * Parse kết quả từ cả DuckDuckGo HTML (.result / a.result__a /
   * .result__snippet)
   * và DuckDuckGo Lite (a.result-link / td.result-snippet), không bao giờ truy
   * cập trang đích.
   */
  public static List<WebSearchResult> parseDuckDuckGoHtml(String html, int maxResults) {
    if (html == null || html.isBlank()) {
      return List.of();
    }
    int limit = Math.max(1, Math.min(maxResults, DEFAULT_MAX_RESULTS));
    Document doc = Jsoup.parse(html);

    List<WebSearchResult> parsed = new ArrayList<>(limit);
    Set<String> seenUrls = new LinkedHashSet<>();

    // 1. Cấu trúc DuckDuckGo HTML (.result)
    Elements resultBlocks = doc.select(".result");
    for (Element block : resultBlocks) {
      if (block.hasClass("result--ad") || block.hasClass("result--more")) {
        continue;
      }
      Element link = block.selectFirst("a.result__a");
      if (link == null) {
        continue;
      }

      String url = decodeDuckDuckGoUrl(link.attr("href"));
      if (url == null || !seenUrls.add(url)) {
        continue;
      }

      String title = cleanTitle(link.text());
      Element snippetEl = block.selectFirst(".result__snippet");
      String snippet = snippetEl != null ? cleanSnippet(snippetEl.html(), MAX_SNIPPET_CHARS) : "";

      if (title.isBlank() && snippet.isBlank()) {
        continue;
      }

      parsed.add(new WebSearchResult(title, url, snippet));
      if (parsed.size() >= limit) {
        return parsed;
      }
    }

    if (!parsed.isEmpty()) {
      return parsed;
    }

    // 2. Cấu trúc DuckDuckGo Lite (a.result-link + td.result-snippet)
    Elements liteLinks = doc.select("a.result-link");
    Elements liteSnippets = doc.select("td.result-snippet");
    for (int i = 0; i < liteLinks.size() && parsed.size() < limit; i++) {
      Element link = liteLinks.get(i);
      String url = decodeDuckDuckGoUrl(link.attr("href"));
      if (url == null || !seenUrls.add(url)) {
        continue;
      }
      String title = cleanTitle(link.text());
      String snippet = i < liteSnippets.size()
          ? cleanSnippet(liteSnippets.get(i).html(), MAX_SNIPPET_CHARS)
          : "";
      if (title.isBlank() && snippet.isBlank()) {
        continue;
      }
      parsed.add(new WebSearchResult(title, url, snippet));
    }

    return parsed;
  }

  protected List<WebSearchResult> searchWithTavily(String query) throws IOException, InterruptedException {
    String responseBody = fetchTavilyJson(query);
    JsonNode root = objectMapper.readTree(responseBody);
    JsonNode resultsNode = root.path("results");
    if (!resultsNode.isArray()) {
      return List.of();
    }

    List<WebSearchResult> parsed = new ArrayList<>(maxResults);
    Set<String> seenUrls = new LinkedHashSet<>();

    for (JsonNode item : resultsNode) {
      String url = decodeDuckDuckGoUrl(item.path("url").asText(""));
      if (url == null || !seenUrls.add(url)) {
        continue;
      }
      String title = cleanTitle(item.path("title").asText(""));
      String snippet = cleanSnippet(item.path("content").asText(""), MAX_SNIPPET_CHARS);
      if (title.isBlank() && snippet.isBlank()) {
        continue;
      }
      parsed.add(new WebSearchResult(title, url, snippet));
      if (parsed.size() >= maxResults) {
        break;
      }
    }

    return parsed;
  }

  private ProviderSearchResult searchWithDuckDuckGoOrWiki(String query) throws IOException, InterruptedException {
    try {
      String html = fetchDuckDuckGoHtml(query);
      List<WebSearchResult> results = parseDuckDuckGoHtml(html, maxResults);
      return new ProviderSearchResult(results, "duckduckgo");
    } catch (RateLimitException rateLimitEx) {
      log.warn("DuckDuckGo bị giới hạn/chậm ({}), chuyển nhánh dự phòng nhanh Wikipedia Search API.",
          rateLimitEx.getMessage());
      List<WebSearchResult> wikiResults = searchWithWikipedia(query);
      if (!wikiResults.isEmpty()) {
        return new ProviderSearchResult(wikiResults, "wikipedia");
      }
      throw rateLimitEx;
    }
  }

  /**
   * Nhánh dự phòng siêu nhanh Wikipedia Search API (timeout 1.5s, gọi song song
   * EN/VI khi cần).
   */
  protected List<WebSearchResult> searchWithWikipedia(String query) throws IOException, InterruptedException {
    List<WebSearchResult> combined = new ArrayList<>(maxResults);
    Set<String> seenUrls = new LinkedHashSet<>();
    boolean hasVietnamese = containsVietnameseDiacritics(query);

    if (hasVietnamese) {
      String internationalTerms = extractInternationalKeywords(query);
      if (!internationalTerms.isBlank()) {
        CompletableFuture<List<WebSearchResult>> enFuture = CompletableFuture.supplyAsync(() -> {
          try {
            return parseWikipediaJson("en", fetchWikipediaSearchJson("en", internationalTerms), 2);
          } catch (Exception e) {
            return List.<WebSearchResult>of();
          }
        }, SEARCH_EXECUTOR).orTimeout(WIKIPEDIA_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .exceptionally(ex -> List.<WebSearchResult>of());

        CompletableFuture<List<WebSearchResult>> viFuture = CompletableFuture.supplyAsync(() -> {
          try {
            return parseWikipediaJson("vi", fetchWikipediaSearchJson("vi", query), maxResults);
          } catch (Exception e) {
            return List.<WebSearchResult>of();
          }
        }, SEARCH_EXECUTOR).orTimeout(WIKIPEDIA_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .exceptionally(ex -> List.<WebSearchResult>of());

        CompletableFuture.allOf(enFuture, viFuture).join();

        List<WebSearchResult> enHits = enFuture.join();
        addUniqueResults(combined, seenUrls, enHits);

        if (combined.size() < maxResults) {
          List<WebSearchResult> viHits = viFuture.join();
          if (!combined.isEmpty()) {
            List<String> keyTokens = List.of(internationalTerms.toLowerCase(Locale.ROOT).split("\\s+")).stream()
                .filter(t -> !t.equals("version") && t.length() >= 2)
                .toList();
            viHits = viHits.stream()
                .filter(r -> keyTokens.stream()
                    .anyMatch(k -> (r.title() + " " + r.snippet()).toLowerCase(Locale.ROOT).contains(k)))
                .toList();
          }
          addUniqueResults(combined, seenUrls, viHits);
        }
      } else {
        addUniqueResults(combined, seenUrls,
            parseWikipediaJson("vi", fetchWikipediaSearchJson("vi", query), maxResults));
      }
    } else {
      addUniqueResults(combined, seenUrls, parseWikipediaJson("en", fetchWikipediaSearchJson("en", query), maxResults));
    }

    return combined;
  }

  protected String fetchWikipediaSearchJson(String lang, String query) throws IOException, InterruptedException {
    String encoded = URLEncoder.encode(query, StandardCharsets.UTF_8);
    String url = String.format(Locale.ROOT, WIKIPEDIA_API_TEMPLATE, lang, encoded, maxResults);
    HttpRequest request = HttpRequest.newBuilder()
        .uri(URI.create(url))
        .timeout(Duration.ofMillis(Math.min(timeoutMs, WIKIPEDIA_TIMEOUT_MS)))
        .header("User-Agent", WIKIPEDIA_USER_AGENT)
        .header("Accept", "application/json")
        .GET()
        .build();

    HttpResponse<String> response = SHARED_HTTP_CLIENT.send(request,
        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    if (response.statusCode() != 200) {
      throw new IOException("Wikipedia API HTTP " + response.statusCode());
    }
    return response.body();
  }

  private List<WebSearchResult> parseWikipediaJson(String lang, String jsonBody, int limit) throws IOException {
    if (jsonBody == null || jsonBody.isBlank()) {
      return List.of();
    }
    JsonNode items = objectMapper.readTree(jsonBody).path("query").path("search");
    if (!items.isArray()) {
      return List.of();
    }
    List<WebSearchResult> out = new ArrayList<>(limit);
    for (JsonNode item : items) {
      String title = cleanTitle(item.path("title").asText(""));
      String snippet = cleanSnippet(item.path("snippet").asText(""), MAX_SNIPPET_CHARS);
      if (title.isBlank() || snippet.isBlank()) {
        continue;
      }
      String slug = URLEncoder.encode(title.replace(' ', '_'), StandardCharsets.UTF_8).replace("%2F", "/");
      String url = "https://" + lang + ".wikipedia.org/wiki/" + slug;
      out.add(new WebSearchResult(title, url, snippet));
      if (out.size() >= limit) {
        break;
      }
    }
    return out;
  }

  private void addUniqueResults(List<WebSearchResult> target, Set<String> seenUrls, List<WebSearchResult> incoming) {
    for (WebSearchResult r : incoming) {
      if (target.size() >= maxResults) {
        break;
      }
      if (r != null && r.url() != null && seenUrls.add(r.url())) {
        target.add(r);
      }
    }
  }

  private static boolean containsVietnameseDiacritics(String text) {
    if (text == null) {
      return false;
    }
    for (int i = 0; i < text.length(); i++) {
      char c = text.charAt(i);
      if (c > 127 && Character.isLetter(c)) {
        return true;
      }
    }
    return false;
  }

  private static String extractInternationalKeywords(String query) {
    if (query == null || query.isBlank()) {
      return "";
    }
    Set<String> commonAsciiViWords = Set.of(
        "la", "gi", "va", "hay", "cho", "toi", "ban", "cua", "trong", "nay", "nao", "co", "khong", "ve", "tu", "den");
    String[] tokens = query.replaceAll("[^\\p{L}\\p{N}.+#\\- ]+", " ").trim().split("\\s+");
    List<String> kept = new ArrayList<>();
    for (String tok : tokens) {
      if (tok.isBlank() || containsVietnameseDiacritics(tok)) {
        continue;
      }
      String lower = tok.toLowerCase(Locale.ROOT);
      if (commonAsciiViWords.contains(lower)) {
        continue;
      }
      boolean looksTechnicalOrProper = tok.matches(".*[A-Z0-9+#.\\-].*") || tok.length() >= 4;
      if (looksTechnicalOrProper) {
        kept.add(tok);
      }
    }
    if (kept.isEmpty()) {
      return "";
    }
    String lowerQ = query.toLowerCase(Locale.ROOT);
    if ((lowerQ.contains("phiên bản") || lowerQ.contains("mới nhất"))
        && kept.stream().noneMatch(t -> t.equalsIgnoreCase("version"))) {
      kept.add("version");
    }
    return String.join(" ", kept);
  }

  protected String fetchTavilyJson(String query) throws IOException, InterruptedException {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("api_key", tavilyApiKey);
    body.put("query", query);
    body.put("search_depth", "basic");
    body.put("max_results", maxResults);
    body.put("include_answer", false);
    body.put("include_raw_content", false);

    String jsonBody = objectMapper.writeValueAsString(body);
    HttpRequest request = HttpRequest.newBuilder()
        .uri(URI.create(TAVILY_ENDPOINT))
        .timeout(Duration.ofMillis(timeoutMs))
        .header("Content-Type", "application/json")
        .header("Authorization", "Bearer " + tavilyApiKey)
        .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
        .build();

    HttpResponse<String> response = SHARED_HTTP_CLIENT.send(request,
        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    if (response.statusCode() != 200) {
      throw new IOException("Tavily HTTP " + response.statusCode());
    }
    return response.body();
  }

  protected String fetchDuckDuckGoHtml(String query) throws IOException, InterruptedException {
    String encoded = URLEncoder.encode(query, StandardCharsets.UTF_8);
    HttpRequest request = HttpRequest.newBuilder()
        .uri(URI.create(DUCKDUCKGO_LITE_BASE + encoded))
        .timeout(Duration.ofMillis(timeoutMs))
        .header("User-Agent", BROWSER_USER_AGENT)
        .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8")
        .header("Accept-Language", "vi-VN,vi;q=0.9,en-US;q=0.8")
        .GET()
        .build();

    HttpResponse<String> response = SHARED_HTTP_CLIENT.send(request,
        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    int code = response.statusCode();
    if (code == 202 || code == 403 || code == 429 || (code >= 300 && code < 400)) {
      throw new RateLimitException("DuckDuckGo HTTP " + code);
    }
    if (code != 200) {
      throw new IOException("DuckDuckGo HTTP " + code);
    }
    String html = response.body();
    if (html == null || html.isBlank()) {
      throw new IOException("DuckDuckGo trả về trang rỗng");
    }
    if (html.contains("anomaly-modal") || html.contains("Unfortunately, bots use DuckDuckGo")) {
      throw new RateLimitException("DuckDuckGo giới hạn truy cập (rate-limit)");
    }
    return html;
  }

  protected long currentTimeMillis() {
    return System.currentTimeMillis();
  }

  int getCacheSize() {
    return cache.size();
  }

  private void putCache(String key, WebSearchOutcome outcome, long nowMs) {
    cache.entrySet().removeIf(e -> e.getValue().isExpired(nowMs, CACHE_TTL_MS));
    if (cache.size() >= CACHE_MAX_ENTRIES && !cache.containsKey(key)) {
      cache.entrySet().stream()
          .min(Comparator.comparingLong(e -> e.getValue().cachedAtMs()))
          .map(Map.Entry::getKey)
          .ifPresent(cache::remove);
    }
    cache.put(key, new CacheEntry(outcome, nowMs));
  }

  private static String truncateClean(String text, int maxChars) {
    if (text == null) {
      return "";
    }
    if (text.length() <= maxChars) {
      return text;
    }
    if (maxChars <= 3) {
      return text.substring(0, Math.max(0, maxChars));
    }
    int cutLimit = maxChars - 3;
    String slice = truncateWordBoundary(text, cutLimit);
    return slice + "...";
  }

  private static String truncateWordBoundary(String text, int maxChars) {
    if (text.length() <= maxChars) {
      return text;
    }
    int lastSpace = text.lastIndexOf(' ', maxChars);
    if (lastSpace > maxChars / 2) {
      return text.substring(0, lastSpace).trim();
    }
    return text.substring(0, maxChars).trim();
  }
}
