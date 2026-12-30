package vn.websiteRobot.Service.interview;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import vn.websiteRobot.Domain.DTO.interview.InterviewDtos.SpeechMetricsDto;

/**
 * Phân tích bản gỡ băng: số từ, tốc độ nói (WPM), cảnh báo vượt 2 phút 30 giây,
 * đếm từ đệm lặp lại theo 4 ngôn ngữ và đánh giá sơ bộ văn phong đặc thù.
 */
@Component
public class SpeechMetricsAnalyzer {

  public static final int OVERTIME_THRESHOLD_SECONDS = 150; // 2 phút 30 giây

  private static final List<String> VI_FILLERS = List.of(
      "kiểu như", "thì là", "nói chung là", "cái kiểu", "thật ra thì",
      "ừm", "ờm", "à", "ờ");

  private static final List<String> EN_FILLERS = List.of(
      "you know", "kind of", "sort of", "i mean",
      "actually", "basically", "literally", "like", "um", "uh", "erm");

  private static final List<String> JA_FILLERS = List.of(
      "えーと", "えっと", "あのー", "あの", "そのー", "まあ", "なんか");

  private static final List<String> KO_FILLERS = List.of(
      "그러니까", "약간", "뭔가", "음", "어", "그");

  private static final List<String> EN_ACTION_VERBS = List.of(
      "built", "led", "designed", "implemented", "reduced", "improved",
      "resolved", "delivered", "created", "managed", "analyzed", "automated",
      "optimized", "coordinated", "launched", "fixed");

  private static final List<String> JA_KEIGO_MARKERS = List.of(
      "です", "ます", "ました", "いたします", "おります", "ございます", "いただき");

  private static final List<String> KO_POLITE_MARKERS = List.of(
      "습니다", "입니다", "했습니다", "하겠습니다", "드립니다", "요");

  public SpeechMetricsDto analyze(String transcript, int durationSeconds, String language) {
    String safeText = transcript == null ? "" : transcript.trim();
    int safeDuration = Math.max(1, durationSeconds);

    int wordCount = countWords(safeText, language);
    int wpm = (int) Math.round((wordCount * 60.0) / safeDuration);
    boolean overTime = durationSeconds > OVERTIME_THRESHOLD_SECONDS;

    Map<String, Integer> fillerCounts = detectFillers(safeText, language);
    int totalFillers = fillerCounts.values().stream().mapToInt(Integer::intValue).sum();

    String styleNote = evaluateLanguageStyle(safeText, language, wpm, totalFillers);

    return new SpeechMetricsDto(
        wordCount,
        durationSeconds,
        wpm,
        overTime,
        totalFillers,
        fillerCounts,
        styleNote);
  }

  public int countWords(String text, String language) {
    if (text == null || text.isBlank()) {
      return 0;
    }
    if ("ja-JP".equals(language)) {
      String compact = text.replaceAll("[\\s、。！？,.!?「」『』()（）]+", "");
      // Tiếng Nhật trung bình ~2.3 ký tự tương đương 1 từ nói để ước lượng WPM dễ hiểu
      return Math.max(1, (int) Math.round(compact.length() / 2.3));
    }
    String[] tokens = text.trim().split("\\s+");
    return tokens.length;
  }

  public Map<String, Integer> detectFillers(String text, String language) {
    Map<String, Integer> counts = new LinkedHashMap<>();
    if (text == null || text.isBlank()) {
      return counts;
    }

    String workingText = text.toLowerCase(Locale.ROOT);
    boolean cjkNoSpaces = "ja-JP".equals(language);
    List<String> fillers = switch (language == null ? "vi-VN" : language) {
      case "en-US" -> EN_FILLERS;
      case "ja-JP" -> JA_FILLERS;
      case "ko-KR" -> KO_FILLERS;
      default -> VI_FILLERS;
    };

    // Duyệt từ cụm dài đến ngắn và xóa vùng đã khớp để tránh đếm trùng (vd: "あの" trong "あのー")
    List<String> sortedFillers = fillers.stream()
        .sorted((a, b) -> Integer.compare(b.length(), a.length()))
        .toList();

    for (String filler : sortedFillers) {
      Pattern pattern = buildPhrasePattern(filler, cjkNoSpaces);
      Matcher m = pattern.matcher(workingText);
      StringBuilder masked = new StringBuilder();
      int hit = 0;
      while (m.find()) {
        hit++;
        m.appendReplacement(masked, " ");
      }
      if (hit > 0) {
        m.appendTail(masked);
        workingText = masked.toString();
        counts.put(filler, hit);
      }
    }
    return counts;
  }

  private Pattern buildPhrasePattern(String phrase, boolean cjkNoSpaces) {
    if (cjkNoSpaces) {
      return Pattern.compile(Pattern.quote(phrase));
    }
    return Pattern.compile(
        "(?<![\\p{L}\\p{N}])" + Pattern.quote(phrase) + "(?![\\p{L}\\p{N}])",
        Pattern.UNICODE_CHARACTER_CLASS);
  }

  private int countMarkerOccurrences(String text, List<String> markers, boolean wordBoundary) {
    int total = 0;
    for (String marker : markers) {
      Pattern p = buildPhrasePattern(marker, !wordBoundary);
      Matcher m = p.matcher(text);
      while (m.find()) {
        total++;
      }
    }
    return total;
  }

  public String evaluateLanguageStyle(String text, String language, int wpm, int totalFillers) {
    if (text == null || text.isBlank()) {
      return "Chưa đủ dữ liệu bản gỡ băng để đánh giá văn phong.";
    }

    String lower = text.toLowerCase(Locale.ROOT);

    return switch (language == null ? "vi-VN" : language) {
      case "ja-JP" -> {
        int keigoHits = countMarkerOccurrences(text, JA_KEIGO_MARKERS, false);
        if (keigoHits >= 2) {
          yield "Tiếng Nhật dùng thể lịch sự (です・ます / kính ngữ cơ bản) khá ổn định.";
        }
        yield "Tiếng Nhật cần tăng mức lịch sự (dùng đều です・ます và kính ngữ như いたしました / おります).";
      }
      case "en-US" -> {
        int verbHits = countMarkerOccurrences(lower, EN_ACTION_VERBS, true);
        if (verbHits >= 2) {
          yield "Tiếng Anh có sử dụng động từ hành động trực diện (action verbs), mạch trình bày rõ.";
        }
        yield "Tiếng Anh nên thay cụm chung chung bằng động từ hành động mạnh (built, resolved, reduced, led...).";
      }
      case "ko-KR" -> {
        int politeHits = countMarkerOccurrences(text, KO_POLITE_MARKERS, false);
        if (politeHits >= 2) {
          yield "Tiếng Hàn duy trì tốt đuôi câu trang trọng (합니다체 / 존댓말) phù hợp phỏng vấn.";
        }
        yield "Tiếng Hàn nên dùng thống nhất đuôi câu lịch sự trang trọng (-습니다 / -입니다) khi trả lời phỏng vấn.";
      }
      default -> {
        if (totalFillers >= 3) {
          yield "Tiếng Việt còn lặp từ đệm (" + totalFillers + " lần); nên ngắt nghỉ 1 giây thay vì đệm từ.";
        }
        if (wpm > 175) {
          yield "Tốc độ nói hơi nhanh (" + wpm + " WPM), nên chậm lại ở phần nêu số liệu kết quả.";
        }
        yield "Văn phong tiếng Việt tự nhiên, dễ theo dõi; cần nhấn mạnh rõ vai trò cá nhân và số liệu.";
      }
    };
  }
}
