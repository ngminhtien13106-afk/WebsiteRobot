package vn.websiteRobot;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import vn.websiteRobot.Service.SentenceChunker;

class SentenceChunkerTest {

  private List<String> feedTokens(String... tokens) {
    SentenceChunker chunker = new SentenceChunker();
    List<String> result = new ArrayList<>();
    for (String token : tokens) {
      result.addAll(chunker.append(token));
    }
    result.addAll(chunker.flush());
    return result;
  }

  @Test
  void splitsEnglishAndVietnameseSentencesWithAbbreviationsAndDecimals() {
    List<String> sentences = feedTokens(
        "Dr. Minh ", "said ", "the score is 3.14. ",
        "Tuyệt vời! ", "Bạn thử nói lại nhé?");

    assertEquals(
        List.of(
            "Dr. Minh said the score is 3.14.",
            "Tuyệt vời!",
            "Bạn thử nói lại nhé?"),
        sentences);
  }

  @Test
  void splitsJapaneseAndLineBreaks() {
    List<String> sentences = feedTokens(
        "こんにちは。", "元気ですか？\n", "1. Hãy nói chậm lại.");

    assertEquals(
        List.of(
            "こんにちは。",
            "元気ですか？",
            "1. Hãy nói chậm lại."),
        sentences);
  }
}
