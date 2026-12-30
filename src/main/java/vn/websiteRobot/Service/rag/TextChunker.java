package vn.websiteRobot.Service.rag;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

/**
 * Cắt văn bản tri thức & CV/JD thành các đoạn 300-450 ký tự, gối đầu (overlap) 60 ký tự,
 * ưu tiên cắt tại ranh giới đoạn/câu/khoảng trắng để không đứt giữa từ.
 */
@Component
public class TextChunker {

  public static final int DEFAULT_MIN_CHARS = 300;
  public static final int DEFAULT_MAX_CHARS = 450;
  public static final int DEFAULT_OVERLAP_CHARS = 60;

  private static final Pattern SENTENCE_SPLIT = Pattern.compile("(?<=[.!?。！？])\\s+|\\n+");

  public record ChunkPiece(String title, String content) {
  }

  public List<ChunkPiece> chunkMarkdown(String markdown, String defaultTitle) {
    return chunkMarkdown(markdown, defaultTitle, DEFAULT_MIN_CHARS, DEFAULT_MAX_CHARS, DEFAULT_OVERLAP_CHARS);
  }

  public List<ChunkPiece> chunkMarkdown(
      String markdown,
      String defaultTitle,
      int minChars,
      int maxChars,
      int overlapChars) {

    List<ChunkPiece> out = new ArrayList<>();
    if (markdown == null || markdown.isBlank()) {
      return out;
    }

    String normalized = markdown.replace("\r\n", "\n").replace('\r', '\n').trim();
    String[] lines = normalized.split("\n");

    String currentTitle = (defaultTitle == null || defaultTitle.isBlank()) ? "Tài liệu" : defaultTitle.trim();
    StringBuilder sectionBody = new StringBuilder();

    for (String rawLine : lines) {
      String trimmed = rawLine.trim();
      if (trimmed.startsWith("# ")) {
        if (sectionBody.length() > 0) {
          addChunksForSection(out, currentTitle, sectionBody.toString(), minChars, maxChars, overlapChars);
          sectionBody.setLength(0);
        }
        String h1 = trimmed.substring(2).trim();
        if (!h1.isEmpty()) {
          currentTitle = h1;
        }
        continue;
      }
      if (trimmed.startsWith("## ") || trimmed.startsWith("### ")) {
        if (sectionBody.length() > 0) {
          addChunksForSection(out, currentTitle, sectionBody.toString(), minChars, maxChars, overlapChars);
          sectionBody.setLength(0);
        }
        String heading = trimmed.replaceFirst("^#{2,3}\\s+", "").trim();
        if (!heading.isEmpty()) {
          currentTitle = heading;
        }
        continue;
      }

      if (!trimmed.isEmpty()) {
        if (sectionBody.length() > 0) {
          sectionBody.append('\n');
        }
        sectionBody.append(trimmed);
      }
    }

    if (sectionBody.length() > 0) {
      addChunksForSection(out, currentTitle, sectionBody.toString(), minChars, maxChars, overlapChars);
    }

    return out;
  }

  public List<ChunkPiece> chunkPlainText(String text, String title) {
    return chunkPlainText(text, title, DEFAULT_MIN_CHARS, DEFAULT_MAX_CHARS, DEFAULT_OVERLAP_CHARS);
  }

  public List<ChunkPiece> chunkPlainText(
      String text,
      String title,
      int minChars,
      int maxChars,
      int overlapChars) {
    List<ChunkPiece> out = new ArrayList<>();
    if (text == null || text.isBlank()) {
      return out;
    }
    String safeTitle = (title == null || title.isBlank()) ? "CV/JD" : title.trim();
    addChunksForSection(out, safeTitle, text.replace("\r\n", "\n").replace('\r', '\n'), minChars, maxChars, overlapChars);
    return out;
  }

  private void addChunksForSection(
      List<ChunkPiece> out,
      String title,
      String rawBody,
      int minChars,
      int maxChars,
      int overlapChars) {

    String body = rawBody.replaceAll("[ \\t]+", " ").replaceAll("\\n{3,}", "\n\n").trim();
    if (body.isEmpty()) {
      return;
    }

    if (body.length() <= maxChars) {
      out.add(new ChunkPiece(title, body));
      return;
    }

    List<String> sentences = splitIntoSentences(body, maxChars);
    StringBuilder current = new StringBuilder();

    for (String sentence : sentences) {
      if (sentence.isEmpty()) {
        continue;
      }

      if (current.length() == 0) {
        current.append(sentence);
        continue;
      }

      if (current.length() + 1 + sentence.length() <= maxChars) {
        current.append(' ').append(sentence);
        continue;
      }

      // Đẩy chunk hiện tại ra và giữ lại phần overlap ~60 ký tự ở ranh giới từ
      String finalized = current.toString().trim();
      out.add(new ChunkPiece(title, finalized));

      String overlapTail = extractWordSafeTail(finalized, overlapChars);
      current.setLength(0);
      if (!overlapTail.isEmpty() && overlapTail.length() + 1 + sentence.length() <= maxChars) {
        current.append(overlapTail).append(' ').append(sentence);
      } else {
        current.append(sentence);
      }
    }

    String remaining = current.toString().trim();
    if (!remaining.isEmpty()) {
      // Nếu mảnh cuối quá ngắn (< 120 ký tự) và có thể gộp an toàn với chunk trước mà <= maxChars + 40
      if (remaining.length() < 120 && !out.isEmpty()) {
        ChunkPiece prev = out.get(out.size() - 1);
        if (prev.title().equals(title) && prev.content().length() + 1 + remaining.length() <= maxChars) {
          out.set(out.size() - 1, new ChunkPiece(title, prev.content() + " " + remaining));
          return;
        }
      }
      out.add(new ChunkPiece(title, remaining));
    }
  }

  private List<String> splitIntoSentences(String text, int maxChars) {
    List<String> pieces = new ArrayList<>();
    Matcher matcher = SENTENCE_SPLIT.matcher(text);
    int lastEnd = 0;
    while (matcher.find()) {
      String part = text.substring(lastEnd, matcher.start()).trim();
      if (!part.isEmpty()) {
        appendWordSafePieces(pieces, part, maxChars);
      }
      lastEnd = matcher.end();
    }
    if (lastEnd < text.length()) {
      String tail = text.substring(lastEnd).trim();
      if (!tail.isEmpty()) {
        appendWordSafePieces(pieces, tail, maxChars);
      }
    }
    return pieces;
  }

  private void appendWordSafePieces(List<String> out, String part, int maxChars) {
    if (part.length() <= maxChars) {
      out.add(part);
      return;
    }

    int start = 0;
    while (start < part.length()) {
      int end = Math.min(part.length(), start + maxChars);
      if (end < part.length()) {
        int spaceCut = part.lastIndexOf(' ', end);
        if (spaceCut > start + maxChars / 2) {
          end = spaceCut;
        }
      }
      String slice = part.substring(start, end).trim();
      if (!slice.isEmpty()) {
        out.add(slice);
      }
      start = end;
      while (start < part.length() && Character.isWhitespace(part.charAt(start))) {
        start++;
      }
    }
  }

  private String extractWordSafeTail(String text, int overlapChars) {
    if (text == null || text.isEmpty() || overlapChars <= 0) {
      return "";
    }
    if (text.length() <= overlapChars) {
      return text;
    }
    int cut = text.length() - overlapChars;
    // Tiến tới đầu từ tiếp theo để không cắt đứt giữa từ
    while (cut < text.length() && !Character.isWhitespace(text.charAt(cut - 1))) {
      cut++;
    }
    if (cut >= text.length()) {
      // Nếu từ cuối quá dài, lùi về khoảng trắng gần nhất phía trước
      int prevSpace = text.lastIndexOf(' ', text.length() - overlapChars);
      cut = prevSpace >= 0 ? prevSpace + 1 : text.length() - overlapChars;
    }
    return text.substring(cut).trim();
  }
}
