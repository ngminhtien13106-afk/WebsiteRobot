package vn.websiteRobot.Service.interview;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Component;

@Component
public class PlainTextJdExtractor implements DocumentSummaryExtractor {

  private static final int MAX_BULLET_CHARS = 110;

  @Override
  public List<String> extractKeyBullets(String rawText, int maxBullets) {
    if (rawText == null || rawText.isBlank()) {
      return List.of();
    }

    int limit = Math.max(1, Math.min(maxBullets, 7));
    String normalized = rawText.replace("\r\n", "\n").replace("\r", "\n");
    String[] rawLines = normalized.split("[\n;]+");

    Set<String> deduped = new LinkedHashSet<>();
    for (String rawLine : rawLines) {
      String cleaned = rawLine
          .replaceAll("^\\s*[-*•\\d.)]+\\s*", "")
          .replaceAll("\\s+", " ")
          .trim();

      if (cleaned.length() < 4) {
        continue;
      }

      if (cleaned.length() > MAX_BULLET_CHARS) {
        int cut = cleaned.lastIndexOf(' ', MAX_BULLET_CHARS);
        cleaned = (cut > 40 ? cleaned.substring(0, cut) : cleaned.substring(0, MAX_BULLET_CHARS)).trim();
      }

      deduped.add(cleaned);
      if (deduped.size() >= limit) {
        break;
      }
    }

    return new ArrayList<>(deduped);
  }
}
