package vn.websiteRobot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

import vn.websiteRobot.Domain.DTO.WebSearchResult;
import vn.websiteRobot.Service.WebSearchService;
import vn.websiteRobot.Service.WebSearchService.WebSearchOutcome;
import vn.websiteRobot.Service.WebSearchService.WebSearchStatus;

class WebSearchServiceTest {

  private final ObjectMapper objectMapper = new ObjectMapper();

  @Test
  void decodesDuckDuckGoRedirectUrlsAndRejectsUnsafeSchemes() {
    String wrapped = "//duckduckgo.com/l/?uddg=https%3A%2F%2Fwww.oracle.com%2Fjava%2Ftechnologies%2Fdownloads%2F&rut=abc123";
    assertEquals("https://www.oracle.com/java/technologies/downloads/", WebSearchService.decodeDuckDuckGoUrl(wrapped));

    String relativeWrapped = "/l/?kh=-1&uddg=https%3A%2F%2Fopenjdk.org%2Fprojects%2Fjdk%2F25%2F";
    assertEquals("https://openjdk.org/projects/jdk/25/", WebSearchService.decodeDuckDuckGoUrl(relativeWrapped));

    assertEquals("https://example.org/docs", WebSearchService.decodeDuckDuckGoUrl("//example.org/docs"));
    assertEquals("http://example.org/page", WebSearchService.decodeDuckDuckGoUrl("http://example.org/page"));
    assertNull(WebSearchService.decodeDuckDuckGoUrl("javascript:alert(1)"));
    assertNull(WebSearchService.decodeDuckDuckGoUrl(""));
  }

  @Test
  void parsesDuckDuckGoHtmlStripsTagsTruncatesSnippetsAndCapsAtThreeResults() {
    String veryLongSnippet = "<b>Java 25 LTS</b> là phiên bản hỗ trợ dài hạn mới nhất của nền tảng Java SE. "
        + "Phiên bản này mang đến nhiều cải tiến về <i>Virtual Threads</i>, hiệu năng GC, bảo mật và cú pháp hiện đại "
        + "cho lập trình viên backend doanh nghiệp trên toàn cầu. Nội dung bổ sung rất dài để kiểm tra cơ chế cắt gọn "
        + "snippet tự động không vượt quá giới hạn 260 đến 280 ký tự và không giữ lại thẻ HTML thô.";

    String html = """
        <html><body>
          <div class="results">
            <div class="result result--ad">
              <a class="result__a" href="https://ads.example.com">Quảng cáo cần bỏ qua</a>
              <div class="result__snippet">Nội dung quảng cáo</div>
            </div>
            <div class="result">
              <a class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fopenjdk.org%2Fprojects%2Fjdk%2F25%2F&amp;rut=1">OpenJDK 25 LTS &amp; Release Notes</a>
              <a class="result__snippet">{{SNIPPET}}</a>
            </div>
            <div class="result">
              <a class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fopenjdk.org%2Fprojects%2Fjdk%2F25%2F&amp;rut=dup">Duplicate URL phải bị lọc</a>
              <div class="result__snippet">Trùng link</div>
            </div>
            <div class="result">
              <a class="result__a" href="https://www.oracle.com/java/technologies/java-se-support-roadmap.html">Oracle Java SE Support Roadmap</a>
              <div class="result__snippet">Lộ trình hỗ trợ <strong>LTS</strong> của Oracle cho Java 17, Java 21 và Java 25.</div>
            </div>
            <div class="result">
              <a class="result__a" href="https://dev.java/learn/">Dev.java Learn Java</a>
              <div class="result__snippet">Tài liệu học Java hiện đại từ đội ngũ Java Platform.</div>
            </div>
            <div class="result">
              <a class="result__a" href="https://fourth.example.com">Kết quả thứ 4 phải bị cắt</a>
              <div class="result__snippet">Không được vượt quá 3 kết quả.</div>
            </div>
          </div>
        </body></html>
        """.replace("{{SNIPPET}}", veryLongSnippet);

    List<WebSearchResult> results = WebSearchService.parseDuckDuckGoHtml(html, 5);
    assertEquals(3, results.size(), "Phải khóa tối đa 3 kết quả cho qwen3:1.7b");
    assertEquals("https://openjdk.org/projects/jdk/25/", results.get(0).url());
    assertEquals("OpenJDK 25 LTS & Release Notes", results.get(0).title());
    assertFalse(results.get(0).snippet().contains("<b>"), "Snippet phải bỏ sạch thẻ HTML");
    assertFalse(results.get(0).snippet().contains("<i>"));
    assertTrue(results.get(0).snippet().length() <= 200,
        "Mỗi snippet phải <= 200 ký tự, thực tế: " + results.get(0).snippet().length());
    assertEquals("https://www.oracle.com/java/technologies/java-se-support-roadmap.html", results.get(1).url());
    assertEquals("https://dev.java/learn/", results.get(2).url());
  }

  @Test
  void parsesDuckDuckGoLiteMarkupCleanly() {
    String liteHtml = """
        <html><body><table>
          <tr><td><a class="result-link" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fspring.io%2Fprojects%2Fspring-boot">Spring Boot Official</a></td></tr>
          <tr><td class="result-snippet">Spring Boot giúp tạo ứng dụng Java <b>nhanh gọn</b> sẵn sàng production.</td></tr>
          <tr><td><a class="result-link" href="https://openjdk.org/">OpenJDK</a></td></tr>
          <tr><td class="result-snippet">Nền tảng mã nguồn mở cho Java SE.</td></tr>
        </table></body></html>
        """;
    List<WebSearchResult> results = WebSearchService.parseDuckDuckGoHtml(liteHtml, 3);
    assertEquals(2, results.size());
    assertEquals("https://spring.io/projects/spring-boot", results.get(0).url());
    assertEquals("Spring Boot Official", results.get(0).title());
    assertFalse(results.get(0).snippet().contains("<b>"));
    assertTrue(results.get(0).snippet().length() <= 200);
  }

  @Test
  void promptContextBlockAlwaysRespectsMax650CharsAndIncludesDateAndRules() {
    WebSearchService service = new WebSearchService(true, "auto", "", 3, 650, 2500, objectMapper);
    String longText = "A".repeat(200);
    List<WebSearchResult> results = List.of(
        new WebSearchResult("Tiêu đề kết quả một khá dài về Java LTS", "https://a.example.com", longText),
        new WebSearchResult("Tiêu đề kết quả hai khá dài về Spring Boot", "https://b.example.com", longText),
        new WebSearchResult("Tiêu đề kết quả ba khá dài về tuyển dụng IT", "https://c.example.com", longText));

    String block = service.buildPromptContextBlock(results, LocalDate.of(2026, 12, 31));
    assertFalse(block.isBlank());
    assertTrue(block.length() <= 650, "Tổng ngữ cảnh web phải <= 650 ký tự, thực tế: " + block.length());
    assertTrue(block.contains("2026-12-31"), "Phải chứa ngày hiện tại LocalDate");
    assertTrue(block.contains("[1]"));
    assertTrue(block.contains("[2]"));
    assertTrue(block.contains("[3]"));
    assertTrue(block.contains("TUYỆT ĐỐI KHÔNG chèn đường link URL thô"));
  }

  @Test
  void cachesRepeatedQueriesRespects15MinTtlAndFallsBackSafelyOnNetworkFailure() {
    AtomicInteger fetchCount = new AtomicInteger(0);
    AtomicLong clock = new AtomicLong(1_000_000L);

    WebSearchService cachedService = new WebSearchService(true, "auto", "", 3, 650, 2500, objectMapper) {
      @Override
      protected String fetchDuckDuckGoHtml(String query) {
        fetchCount.incrementAndGet();
        return """
            <div class="result">
              <a class="result__a" href="https://openjdk.org/projects/jdk/25/">Java 25 LTS</a>
              <div class="result__snippet">Java 25 là bản LTS phát hành năm 2025.</div>
            </div>
            """;
      }

      @Override
      protected long currentTimeMillis() {
        return clock.get();
      }
    };

    WebSearchOutcome first = cachedService.search("Java LTS mới nhất");
    WebSearchOutcome second = cachedService.search("  java lts mới nhất  ");

    assertEquals(WebSearchService.STATUS_OK, first.status());
    assertEquals(1, first.results().size());
    assertEquals(1, second.results().size());
    assertEquals(1, fetchCount.get(), "Cùng 1 từ khóa trong TTL 15 phút phải dùng cache, không gọi lặp");

    // Sau 14 phút -> vẫn trong TTL 15 phút, dùng cache
    clock.addAndGet(14 * 60 * 1000L);
    cachedService.search("Java LTS mới nhất");
    assertEquals(1, fetchCount.get(), "Sau 14 phút vẫn phải giữ cache (TTL 15 phút)");

    // Thêm 2 phút (tổng 16 phút) -> hết hạn TTL, gọi lại
    clock.addAndGet(2 * 60 * 1000L);
    cachedService.search("Java LTS mới nhất");
    assertEquals(2, fetchCount.get(), "Sau 15 phút TTL phải gọi tìm kiếm mới");

    // Kiểm tra fallback an toàn khi mất mạng / timeout
    WebSearchService offlineService = new WebSearchService(true, "auto", "", 3, 650, 2500, objectMapper) {
      @Override
      protected String fetchDuckDuckGoHtml(String query) throws IOException {
        throw new IOException("Connection timed out");
      }
    };

    WebSearchOutcome fallback = offlineService.search("Tin công nghệ hôm nay");
    assertEquals(WebSearchService.STATUS_FALLBACK, fallback.status());
    assertFalse(fallback.hasResults());
    assertNotNull(fallback.note());
    assertFalse(fallback.note().isBlank());
  }

  @Test
  void hardFutureTimeoutCutsHangingProviderWithin3500MsWithoutThrowing() {
    WebSearchService hangingService = new WebSearchService(true, "auto", "", 3, 650, 2500, objectMapper) {
      @Override
      protected String fetchDuckDuckGoHtml(String query) throws InterruptedException {
        Thread.sleep(10_000L);
        return "<html></html>";
      }
    };

    long startNs = System.nanoTime();
    WebSearchOutcome outcome = hangingService.search("Truy vấn giả lập nguồn web bị treo 10 giây");
    long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;

    assertEquals(WebSearchService.STATUS_FALLBACK, outcome.status(), "Khi bị treo phải cắt và fallback an toàn");
    assertFalse(outcome.hasResults());
    assertNotNull(outcome.note());
    assertTrue(elapsedMs <= 3500L,
        "Trần cứng orTimeout(3000ms) phải cắt trong <= 3500ms ngay cả khi nguồn treo 10s, thực tế: " + elapsedMs + "ms");
  }

  @Test
  void resolvesProviderStatusCorrectly() {
    WebSearchService autoNoKey = new WebSearchService(true, "auto", "", 3, 900, 5000, objectMapper);
    WebSearchStatus s1 = autoNoKey.getStatus();
    assertTrue(s1.enabled());
    assertEquals("duckduckgo", s1.activeProvider());
    assertFalse(s1.tavilyConfigured());

    WebSearchService autoWithKey = new WebSearchService(true, "auto", "tvly-secret-key", 3, 900, 5000, objectMapper);
    WebSearchStatus s2 = autoWithKey.getStatus();
    assertTrue(s2.enabled());
    assertEquals("tavily", s2.activeProvider());
    assertTrue(s2.tavilyConfigured());

    WebSearchService disabled = new WebSearchService(false, "auto", "", 3, 900, 5000, objectMapper);
    WebSearchStatus s3 = disabled.getStatus();
    assertFalse(s3.enabled());
    assertEquals("disabled", s3.activeProvider());
  }
}
