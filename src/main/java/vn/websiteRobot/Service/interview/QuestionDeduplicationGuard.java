package vn.websiteRobot.Service.interview;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

/**
 * Lưới an toàn chống lặp câu hỏi phía Java:
 * - Tính độ tương đồng Jaccard trên tập từ (unigram) và cặp từ liên tiếp (bigram) tiếng Việt-Anh sau khi bỏ stopwords.
 * - Kiểm tra trùng 6 từ mở đầu với câu gần nhất.
 * - Kiểm tra ứng viên gửi lại gần y hệt câu trả lời cũ (> 80%).
 */
@Component
public class QuestionDeduplicationGuard {

  public static final double DUPLICATE_SIMILARITY_THRESHOLD = 0.55;
  public static final double CANDIDATE_REPEAT_THRESHOLD = 0.80;
  public static final int OPENING_PREFIX_WORDS = 6;

  private static final Pattern WORD_PATTERN = Pattern.compile("[\\p{L}\\p{N}]+");

  private static final Set<String> STOP_WORDS = Set.of(
      // Vietnamese (normalized ASCII without accents)
      "la", "va", "cua", "cac", "cho", "voi", "trong", "duoc", "mot", "nhung", "nay", "khi",
      "co", "khong", "toi", "ban", "em", "anh", "chi", "da", "dang", "se", "ve", "hay", "hoac",
      "tu", "theo", "nhu", "rat", "nen", "thi", "ma", "cung", "de", "nao", "sao", "gi", "ra",
      "nhe", "vay", "cam", "on", "them", "do", "day", "chia",
      // English (also covers normalized Vietnamese "the")
      "the", "and", "for", "with", "that", "this", "from", "have", "your", "you", "are", "was",
      "were", "about", "what", "how", "did", "can", "could", "would", "into", "our", "they",
      "please", "thank", "thanks", "tell", "more", "some", "also", "very", "just", "there");

  public record DuplicateCheckResult(
      boolean duplicate,
      double maxSimilarity,
      boolean sameOpeningPrefix,
      String matchedQuestion) {
  }

  /**
   * Kiểm tra câu robot mới sinh có bị lặp với bất kỳ câu nào trong askedQuestions hay không:
   * - Độ tương đồng >= 0.55 với bất kỳ câu nào đã hỏi, HOẶC
   * - Trùng 6 từ đầu tiên với câu robot hỏi gần nhất.
   */
  public DuplicateCheckResult checkRobotQuestion(String candidateQuestion, List<String> askedQuestions) {
    if (candidateQuestion == null || candidateQuestion.isBlank()
        || askedQuestions == null || askedQuestions.isEmpty()) {
      return new DuplicateCheckResult(false, 0.0, false, null);
    }

    double maxSim = 0.0;
    String mostSimilar = null;
    boolean sameOpening = false;
    String openingMatch = null;
    String candidateClause = extractQuestionClause(candidateQuestion);

    for (String asked : askedQuestions) {
      if (asked == null || asked.isBlank()) {
        continue;
      }
      double sim = computeQuestionSimilarity(candidateQuestion, asked);
      if (sim > maxSim) {
        maxSim = sim;
        mostSimilar = asked;
      }

      if (!sameOpening && (hasSameOpeningPrefix(candidateQuestion, asked, OPENING_PREFIX_WORDS)
          || hasSameOpeningPrefix(candidateClause, extractQuestionClause(asked), OPENING_PREFIX_WORDS))) {
        sameOpening = true;
        openingMatch = asked;
      }
    }

    boolean isDup = maxSim >= DUPLICATE_SIMILARITY_THRESHOLD || sameOpening;
    return new DuplicateCheckResult(isDup, round4(maxSim), sameOpening, sameOpening ? openingMatch : mostSimilar);
  }

  /**
   * Kiểm tra ứng viên có gửi lại gần y hệt câu trả lời trước đó không (trùng > 80%).
   */
  public boolean isRepeatedCandidateAnswer(String newAnswer, List<String> previousAnswers) {
    if (newAnswer == null || newAnswer.isBlank() || previousAnswers == null || previousAnswers.isEmpty()) {
      return false;
    }
    for (String prev : previousAnswers) {
      if (prev == null || prev.isBlank()) {
        continue;
      }
      if (computeCandidateAnswerSimilarity(newAnswer, prev) > CANDIDATE_REPEAT_THRESHOLD) {
        return true;
      }
    }
    return false;
  }

  public double computeCandidateAnswerSimilarity(String answerA, String answerB) {
    List<String> wordsA = extractRawNormalizedWords(answerA);
    List<String> wordsB = extractRawNormalizedWords(answerB);
    if (wordsA.isEmpty() || wordsB.isEmpty()) {
      return 0.0;
    }
    if (wordsA.equals(wordsB)) {
      return 1.0;
    }

    double uni = jaccard(new HashSet<>(wordsA), new HashSet<>(wordsB));
    Set<String> biA = buildBigrams(wordsA);
    Set<String> biB = buildBigrams(wordsB);
    if (biA.isEmpty() || biB.isEmpty()) {
      return round4(uni);
    }
    double bi = jaccard(biA, biB);
    return round4(0.65 * uni + 0.35 * bi);
  }

  /**
   * Tính độ tương đồng giữa 2 câu hỏi bằng Jaccard trên unigram + bigram sau khi bỏ stopwords.
   * So sánh cả toàn câu lẫn mệnh đề câu hỏi chính (tránh phần mở đầu xã giao làm loãng điểm).
   */
  public double computeQuestionSimilarity(String textA, String textB) {
    double fullSim = computeUnigramBigramJaccard(textA, textB);
    String clauseA = extractQuestionClause(textA);
    String clauseB = extractQuestionClause(textB);
    double clauseSim = computeUnigramBigramJaccard(clauseA, clauseB);
    return round4(Math.max(fullSim, clauseSim));
  }

  public boolean hasSameOpeningPrefix(String textA, String textB, int wordCount) {
    if (wordCount <= 0) {
      return false;
    }
    List<String> wordsA = extractRawNormalizedWords(textA);
    List<String> wordsB = extractRawNormalizedWords(textB);
    if (wordsA.size() < wordCount || wordsB.size() < wordCount) {
      return false;
    }
    for (int i = 0; i < wordCount; i++) {
      if (!wordsA.get(i).equals(wordsB.get(i))) {
        return false;
      }
    }
    return true;
  }

  public String extractOpeningPhrase(String text, int maxWords) {
    if (text == null || text.isBlank() || maxWords <= 0) {
      return "";
    }
    String[] parts = text.trim().split("\\s+");
    int count = Math.min(maxWords, parts.length);
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < count; i++) {
      if (i > 0) sb.append(' ');
      sb.append(parts[i]);
    }
    return sb.toString();
  }

  private double computeUnigramBigramJaccard(String textA, String textB) {
    List<String> tokensA = extractContentTokens(textA);
    List<String> tokensB = extractContentTokens(textB);
    if (tokensA.isEmpty() || tokensB.isEmpty()) {
      return 0.0;
    }

    Set<String> setA = new HashSet<>(tokensA);
    Set<String> setB = new HashSet<>(tokensB);
    double uniJaccard = jaccard(setA, setB);

    Set<String> bigramsA = buildBigrams(tokensA);
    Set<String> bigramsB = buildBigrams(tokensB);
    if (bigramsA.isEmpty() || bigramsB.isEmpty()) {
      return uniJaccard;
    }

    double biJaccard = jaccard(bigramsA, bigramsB);
    // Trọng số 0.70 unigram + 0.30 bigram, lấy max với 0.85 * uniJaccard để vẫn bắt được câu đảo trật tự từ
    return Math.max(0.70 * uniJaccard + 0.30 * biJaccard, 0.85 * uniJaccard);
  }

  private String extractQuestionClause(String text) {
    if (text == null || text.isBlank()) {
      return "";
    }
    String trimmed = text.trim();
    // Tách theo dấu kết thúc câu, ưu tiên câu có dấu ? (hoặc câu cuối cùng)
    String[] sentences = trimmed.split("(?<=[.!?。！？])\\s+");
    for (int i = sentences.length - 1; i >= 0; i--) {
      String s = sentences[i].trim();
      if (s.contains("?") || s.contains("？")) {
        return s;
      }
    }
    return sentences.length > 0 ? sentences[sentences.length - 1].trim() : trimmed;
  }

  private List<String> extractContentTokens(String text) {
    List<String> raw = extractRawNormalizedWords(text);
    List<String> filtered = new ArrayList<>(raw.size());
    for (String word : raw) {
      if (STOP_WORDS.contains(word)) {
        continue;
      }
      if (word.length() < 2 && !isCjkOrHangul(word.charAt(0))) {
        continue;
      }
      filtered.add(word);
    }
    // Nếu lọc stopwords xong rỗng (câu quá ngắn), giữ lại raw để không mất tín hiệu
    return filtered.isEmpty() ? raw : filtered;
  }

  private List<String> extractRawNormalizedWords(String text) {
    List<String> words = new ArrayList<>();
    if (text == null || text.isBlank()) {
      return words;
    }
    String normalized = normalizeText(text);
    Matcher m = WORD_PATTERN.matcher(normalized);
    while (m.find()) {
      String token = m.group();
      if (!token.isEmpty()) {
        // Với tiếng Nhật (không có khoảng trắng), tách thêm theo ký tự CJK 2-gram ở bước bigram bằng cách giữ ký tự
        if (containsCjk(token) && token.length() > 2) {
          for (int i = 0; i < token.length(); i++) {
            words.add(String.valueOf(token.charAt(i)));
          }
        } else {
          words.add(token);
        }
      }
    }
    return words;
  }

  private Set<String> buildBigrams(List<String> tokens) {
    Set<String> bigrams = new HashSet<>();
    for (int i = 0; i < tokens.size() - 1; i++) {
      bigrams.add(tokens.get(i) + "_" + tokens.get(i + 1));
    }
    return bigrams;
  }

  private double jaccard(Set<String> a, Set<String> b) {
    if (a.isEmpty() && b.isEmpty()) {
      return 0.0;
    }
    int intersection = 0;
    for (String item : a) {
      if (b.contains(item)) {
        intersection++;
      }
    }
    int union = a.size() + b.size() - intersection;
    return union == 0 ? 0.0 : (double) intersection / union;
  }

  private String normalizeText(String input) {
    String lower = input.toLowerCase(Locale.ROOT)
        .replace('đ', 'd')
        .replace('Đ', 'd');
    String nfd = Normalizer.normalize(lower, Normalizer.Form.NFD);
    return nfd.replaceAll("\\p{InCombiningDiacriticalMarks}+", "");
  }

  private boolean containsCjk(String token) {
    for (int i = 0; i < token.length(); i++) {
      Character.UnicodeBlock block = Character.UnicodeBlock.of(token.charAt(i));
      if (block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS
          || block == Character.UnicodeBlock.HIRAGANA
          || block == Character.UnicodeBlock.KATAKANA) {
        return true;
      }
    }
    return false;
  }

  private boolean isCjkOrHangul(char c) {
    Character.UnicodeBlock block = Character.UnicodeBlock.of(c);
    return block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS
        || block == Character.UnicodeBlock.HIRAGANA
        || block == Character.UnicodeBlock.KATAKANA
        || block == Character.UnicodeBlock.HANGUL_SYLLABLES;
  }

  private double round4(double val) {
    return Math.round(val * 10000.0) / 10000.0;
  }
}
