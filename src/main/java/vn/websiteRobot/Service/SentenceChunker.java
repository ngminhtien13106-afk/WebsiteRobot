package vn.websiteRobot.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tách dòng token streaming thành từng câu hoàn chỉnh để đẩy sớm sang TTS
 * nhằm giảm độ trễ phát âm thanh đầu tiên (TTFA).
 */
public class SentenceChunker {

  private static final int SOFT_MAX_CHARS = 180;

  private static final Set<String> ABBREVIATIONS = Set.of(
      "mr.", "mrs.", "ms.", "dr.", "prof.", "sr.", "jr.",
      "etc.", "e.g.", "i.e.", "vs.", "inc.", "ltd.", "co.", "st.");

  private static final Pattern NUMBERED_PREFIX = Pattern.compile("^\\s*\\d+\\.$");

  private final StringBuilder buffer = new StringBuilder();

  public List<String> append(String token) {
    List<String> ready = new ArrayList<>();
    if (token == null || token.isEmpty()) {
      return ready;
    }

    buffer.append(token);
    extractReadySentences(ready);
    return ready;
  }

  public List<String> flush() {
    List<String> ready = new ArrayList<>();
    String remaining = buffer.toString().trim();
    buffer.setLength(0);
    if (!remaining.isEmpty()) {
      ready.add(remaining);
    }
    return ready;
  }

  private void extractReadySentences(List<String> out) {
    while (true) {
      int splitIdx = findSplitIndex(buffer);
      if (splitIdx < 0) {
        break;
      }
      String sentence = buffer.substring(0, splitIdx).trim();
      buffer.delete(0, splitIdx);
      trimLeadingWhitespace(buffer);
      if (!sentence.isEmpty()) {
        out.add(sentence);
      }
    }
  }

  private int findSplitIndex(CharSequence seq) {
    int len = seq.length();
    for (int i = 0; i < len; i++) {
      char c = seq.charAt(i);

      // 1. Xuống dòng -> tách ngay nếu phía trước đã có nội dung
      if (c == '\n') {
        if (hasContent(seq, 0, i)) {
          return i + 1;
        }
        continue;
      }

      // 2. Dấu kết câu CJK (Nhật / Trung) không cần khoảng trắng theo sau
      if (c == '。' || c == '！' || c == '？') {
        return i + 1;
      }

      // 3. Dấu kết câu Latin / Tiếng Việt / Tiếng Hàn: . ! ?
      if (c == '.' || c == '!' || c == '?') {
        // Nếu là dấu cuối cùng hiện có trong buffer, đợi token kế tiếp để chắc chắn
        // không phải số thập phân (3.14) hoặc dấu ba chấm (...)
        if (i + 1 >= len) {
          return -1;
        }

        char next = seq.charAt(i + 1);
        if (next == '.' || next == '!' || next == '?') {
          continue;
        }

        // Cho phép dấu đóng ngoặc/nháy ngay sau dấu kết câu
        int endPos = i + 1;
        while (endPos < len && isClosingQuoteOrBracket(seq.charAt(endPos))) {
          endPos++;
        }
        if (endPos >= len) {
          return -1;
        }

        char after = seq.charAt(endPos);
        if (!Character.isWhitespace(after)) {
          continue;
        }

        if (c == '.' && isNonSentencePeriod(seq, i)) {
          continue;
        }

        return endPos;
      }
    }

    // 4. Câu quá dài không có dấu chấm -> tách mềm ở dấu phẩy / chấm phẩy / khoảng trắng
    if (len >= SOFT_MAX_CHARS) {
      for (int i = Math.min(len - 1, SOFT_MAX_CHARS); i >= 60; i--) {
        char c = seq.charAt(i);
        if (c == ',' || c == ';' || c == ':' || c == '、' || c == '，') {
          return i + 1;
        }
      }
      for (int i = Math.min(len - 1, SOFT_MAX_CHARS); i >= 80; i--) {
        if (Character.isWhitespace(seq.charAt(i))) {
          return i + 1;
        }
      }
    }

    return -1;
  }

  private boolean isNonSentencePeriod(CharSequence seq, int dotIdx) {
    // Số thập phân: 3.14
    if (dotIdx > 0 && dotIdx + 1 < seq.length()
        && Character.isDigit(seq.charAt(dotIdx - 1))
        && Character.isDigit(seq.charAt(dotIdx + 1))) {
      return true;
    }

    // Đánh số đầu dòng: "1. " hoặc "2. "
    String prefix = seq.subSequence(0, dotIdx + 1).toString();
    Matcher m = NUMBERED_PREFIX.matcher(prefix);
    if (m.matches()) {
      return true;
    }

    // Chữ viết tắt phổ biến: Mr., Dr., e.g., ...
    int start = dotIdx;
    while (start > 0 && !Character.isWhitespace(seq.charAt(start - 1))) {
      start--;
    }
    String word = seq.subSequence(start, dotIdx + 1).toString().toLowerCase();
    if (ABBREVIATIONS.contains(word)) {
      return true;
    }

    // Chữ cái in hoa đơn viết tắt tên riêng: "A. "
    if (word.length() == 2 && Character.isUpperCase(seq.charAt(start))) {
      return true;
    }

    return false;
  }

  private boolean isClosingQuoteOrBracket(char c) {
    return c == '"' || c == '\'' || c == ')' || c == ']' || c == '}' || c == '”' || c == '’';
  }

  private boolean hasContent(CharSequence seq, int start, int end) {
    for (int i = start; i < end; i++) {
      if (!Character.isWhitespace(seq.charAt(i))) {
        return true;
      }
    }
    return false;
  }

  private void trimLeadingWhitespace(StringBuilder sb) {
    int i = 0;
    while (i < sb.length() && Character.isWhitespace(sb.charAt(i))) {
      i++;
    }
    if (i > 0) {
      sb.delete(0, i);
    }
  }
}
