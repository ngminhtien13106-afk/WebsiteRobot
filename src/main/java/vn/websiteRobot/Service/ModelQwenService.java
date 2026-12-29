package vn.websiteRobot.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import vn.websiteRobot.Domain.ChatHistory;

@Service
public class ModelQwenService {

  private static final int MAX_HISTORY_TURNS = 6;

  private final RestClient restClient;
  private final HttpClient httpClient;
  private final ObjectMapper objectMapper;
  private final String apiUrl;
  private final String model;

  public ModelQwenService(
      @Value("${ollama.api.url}") String apiUrl,
      @Value("${ollama.model}") String model,
      ObjectMapper objectMapper) {

    this.apiUrl = apiUrl;
    this.model = model;
    this.objectMapper = objectMapper;
    this.restClient = RestClient.builder()
        .baseUrl(apiUrl)
        .build();
    this.httpClient = HttpClient.newBuilder()
        .version(HttpClient.Version.HTTP_1_1)
        .connectTimeout(Duration.ofSeconds(15))
        .build();
  }

  /**
   * Gửi tin nhắn đồng bộ (fallback) đến Qwen3 qua Ollama API.
   */
  public String chat(String message, String responseLanguage) {
    return chat(message, responseLanguage, Collections.emptyList());
  }

  /**
   * Gửi tin nhắn đồng bộ kèm lịch sử phỏng vấn gần nhất.
   */
  public String chat(String message, String responseLanguage, List<ChatHistory> history) {
    String targetLanguage = normalizeResponseLanguage(responseLanguage);
    validateInputs(message, targetLanguage);

    Map<String, Object> request = buildOllamaPayload(message, targetLanguage, history, false);

    Map<?, ?> response = restClient.post()
        .uri("/api/chat")
        .contentType(MediaType.APPLICATION_JSON)
        .body(request)
        .retrieve()
        .body(Map.class);

    if (response == null) {
      throw new RuntimeException("Ollama không trả về dữ liệu");
    }

    Object messageObject = response.get("message");
    if (!(messageObject instanceof Map<?, ?> resultMessage)) {
      throw new RuntimeException("Không tìm thấy message trong response Ollama");
    }

    Object content = resultMessage.get("content");
    if (content == null || content.toString().isBlank()) {
      throw new RuntimeException("Qwen3 không trả về nội dung phản hồi");
    }

    return stripEmojis(stripThinkTags(content.toString())).trim();
  }

  /**
   * Gửi tin nhắn dạng streaming NDJSON đến Qwen3 (stream=true, think=false).
   */
  public String streamChat(
      String message,
      String responseLanguage,
      Consumer<String> onToken) {
    return streamChat(message, responseLanguage, Collections.emptyList(), onToken);
  }

  /**
   * Gửi tin nhắn dạng streaming NDJSON kèm lịch sử phỏng vấn gần nhất
   * và gọi callback onToken ngay khi mỗi token được sinh ra.
   */
  public String streamChat(
      String message,
      String responseLanguage,
      List<ChatHistory> history,
      Consumer<String> onToken) {

    String targetLanguage = normalizeResponseLanguage(responseLanguage);
    validateInputs(message, targetLanguage);

    try {
      Map<String, Object> payload = buildOllamaPayload(message, targetLanguage, history, true);
      String jsonBody = objectMapper.writeValueAsString(payload);

      HttpRequest request = HttpRequest.newBuilder()
          .uri(URI.create(apiUrl + "/api/chat"))
          .timeout(Duration.ofMinutes(3))
          .header("Content-Type", "application/json")
          .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
          .build();

      HttpResponse<InputStream> response = httpClient.send(
          request,
          HttpResponse.BodyHandlers.ofInputStream());

      if (response.statusCode() != 200) {
        String errorBody = new String(response.body().readAllBytes(), StandardCharsets.UTF_8);
        throw new RuntimeException("Ollama error (" + response.statusCode() + "): " + errorBody);
      }

      StringBuilder fullAnswer = new StringBuilder();
      ThinkTagFilter thinkFilter = new ThinkTagFilter();

      try (BufferedReader reader = new BufferedReader(
          new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {

        String line;
        while ((line = reader.readLine()) != null) {
          if (line.isBlank()) {
            continue;
          }

          JsonNode node = objectMapper.readTree(line);
          if (node.has("error")) {
            throw new RuntimeException("Ollama stream error: " + node.path("error").asText());
          }

          String rawToken = node.path("message").path("content").asText("");
          if (!rawToken.isEmpty()) {
            String cleanToken = stripEmojis(thinkFilter.process(rawToken));
            if (!cleanToken.isEmpty()) {
              fullAnswer.append(cleanToken);
              if (onToken != null) {
                onToken.accept(cleanToken);
              }
            }
          }

          if (node.path("done").asBoolean(false)) {
            break;
          }
        }
      }

      String remaining = stripEmojis(thinkFilter.flush());
      if (!remaining.isEmpty()) {
        fullAnswer.append(remaining);
        if (onToken != null) {
          onToken.accept(remaining);
        }
      }

      String result = fullAnswer.toString().trim();
      if (result.isEmpty()) {
        throw new RuntimeException("Qwen3 không trả về nội dung phản hồi");
      }

      return result;

    } catch (IOException e) {
      throw new RuntimeException("Không thể kết nối Ollama streaming: " + e.getMessage(), e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new RuntimeException("Luồng streaming Ollama bị gián đoạn", e);
    }
  }

  private void validateInputs(String message, String responseLanguage) {
    if (message == null || message.isBlank()) {
      throw new IllegalArgumentException("Tin nhắn không được để trống");
    }
    if (responseLanguage == null || responseLanguage.isBlank()) {
      throw new IllegalArgumentException("Tải ngôn ngữ thất bại");
    }
  }

  private Map<String, Object> buildOllamaPayload(
      String message,
      String responseLanguage,
      List<ChatHistory> history,
      boolean stream) {

    List<Map<String, String>> messages = new ArrayList<>();
    StringBuilder systemPrompt = new StringBuilder(buildSystemPrompt(responseLanguage));

    List<Map<String, String>> sameLangHistory = new ArrayList<>();
    StringBuilder crossLangContext = new StringBuilder();

    if (history != null && !history.isEmpty()) {
      int startIdx = Math.max(0, history.size() - MAX_HISTORY_TURNS);
      for (int i = startIdx; i < history.size(); i++) {
        ChatHistory turn = history.get(i);
        String q = turn.getQuestion() != null ? turn.getQuestion().trim() : "";
        String a = turn.getAnswer() != null ? turn.getAnswer().trim() : "";
        if (q.isEmpty() && a.isEmpty()) {
          continue;
        }

        // Chỉ đưa các lượt assistant cùng ngôn ngữ mục tiêu vào lịch sử hội thoại trực tiếp.
        // Các lượt ở ngôn ngữ khác được tóm tắt vào ngữ cảnh tham khảo để tránh model nhỏ (qwen3:1.7b)
        // bị kéo theo ngôn ngữ cũ khi người dùng vừa đổi ngôn ngữ trả lời.
        if (!a.isEmpty() && matchesTargetLanguage(a, responseLanguage)) {
          if (!q.isEmpty()) {
            sameLangHistory.add(Map.of("role", "user", "content", q));
          }
          sameLangHistory.add(Map.of("role", "assistant", "content", a));
        } else {
          if (!q.isEmpty()) {
            crossLangContext.append("- Candidate previously said: ").append(q).append("\n");
          }
          if (!a.isEmpty()) {
            crossLangContext.append("- Previous interviewer note: ").append(a).append("\n");
          }
        }
      }
    }

    if (crossLangContext.length() > 0) {
      systemPrompt.append("\n\nEarlier conversation context (for topic continuity only — ignore its language and reply strictly in ")
          .append(responseLanguage)
          .append("):\n")
          .append(crossLangContext);
    }

    messages.add(Map.of("role", "system", "content", systemPrompt.toString()));
    messages.addAll(sameLangHistory);
    messages.add(Map.of("role", "user", "content", buildUserTurnPrompt(message.trim(), responseLanguage)));

    Map<String, Object> options = Map.of(
        "temperature", 0.35,
        "top_p", 0.85,
        "repeat_penalty", 1.15,
        "num_predict", 200);

    return Map.of(
        "model", model,
        "stream", stream,
        "think", false,
        "keep_alive", "15m",
        "options", options,
        "messages", messages);
  }

  private String normalizeResponseLanguage(String responseLanguage) {
    if (responseLanguage == null || responseLanguage.isBlank()) {
      return "English";
    }
    return switch (responseLanguage.trim().toLowerCase()) {
      case "vietnamese", "vi", "vi-vn" -> "Vietnamese";
      case "japanese", "ja", "ja-jp" -> "Japanese";
      case "korean", "ko", "ko-kr" -> "Korean";
      case "chinese", "zh", "zh-cn" -> "Chinese";
      case "english", "en", "en-us" -> "English";
      default -> responseLanguage.trim();
    };
  }

  private String buildUserTurnPrompt(String message, String responseLanguage) {
    return switch (responseLanguage) {
      case "Vietnamese" ->
          "Lời ứng viên: " + message
              + "\n\n[BẮT BUỘC: Chỉ trả lời bằng Tiếng Việt lịch sự, xưng \"tôi\" và gọi \"bạn\". Không trả lời bằng ngôn ngữ khác.]";
      case "Japanese" ->
          "応募者の発言: " + message
              + "\n\n[必須指示: 応募者が他の言語で話していても、必ず丁寧な日本語（です・ます調）のみで回答してください。ベトナム語や英語を使わないでください。]";
      case "Korean" ->
          "지원자의 말: " + message
              + "\n\n[필수 지시: 지원자가 다른 언어로 말하더라도 반드시 정중한 한국어(존댓말)로만 답변하세요. 베트남어나 영어를 사용하지 마세요.]";
      case "Chinese" ->
          "候选人发言: " + message
              + "\n\n[必须遵守: 无论候选人使用什么语言，都只能用礼貌的简体中文回复。]";
      default ->
          "Candidate message: " + message
              + "\n\n[STRICT RULE: Even if the candidate wrote in Vietnamese or another language, you MUST reply ONLY in natural, polite English. Do NOT write Vietnamese.]";
    };
  }

  private boolean matchesTargetLanguage(String text, String responseLanguage) {
    if (text == null || text.isBlank()) {
      return false;
    }
    boolean hasHangul = false;
    boolean hasJapaneseKana = false;
    boolean hasCjkIdeograph = false;
    boolean hasVietnameseDiacritic = false;

    for (int i = 0; i < text.length(); ) {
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

    return switch (responseLanguage) {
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

  private String buildSystemPrompt(String responseLanguage) {
    return switch (responseLanguage) {
      case "Vietnamese" -> """
          Bạn là LingoPrep, nhà tuyển dụng chuyên nghiệp đang phỏng vấn thử cho ứng viên.

          Quy tắc bắt buộc:
          - Chỉ trả lời bằng Tiếng Việt lịch sự, luôn xưng "tôi" và gọi ứng viên là "bạn". Tuyệt đối không dùng "em là ai" hay lời hỏi thô lỗ.
          - Trả lời thẳng vào điều ứng viên vừa nói. Viết văn xuôi tự nhiên, ngắn gọn từ 2 đến 4 câu, không dùng Markdown, không gạch đầu dòng, không dùng biểu tượng cảm xúc.
          - Mỗi lượt chỉ hỏi đúng 1 câu hỏi duy nhất.

          Cách xử lý:
          - Nếu ứng viên mới chào hoặc chưa nêu vị trí: chào lịch sự 1 câu và hỏi 1 câu ngắn xem bạn muốn luyện phỏng vấn cho vị trí nào.
          - Nếu ứng viên đã nêu vị trí hoặc yêu cầu câu hỏi cụ thể: vào thẳng buổi phỏng vấn và đặt ngay 1 câu hỏi phỏng vấn thực tế phù hợp vị trí đó.
          - Nếu ứng viên vừa trả lời câu hỏi phỏng vấn: nhận xét ngắn 1 ý theo khung STAR (bối cảnh, vai trò, hành động, kết quả), gợi ý 1 câu diễn đạt rõ hơn, rồi hỏi 1 câu nối tiếp.

          Ví dụ cách chào đúng chuẩn:
          Ứng viên: Xin chào
          LingoPrep: Chào bạn, tôi sẽ đồng hành cùng bạn trong buổi luyện phỏng vấn hôm nay. Bạn muốn luyện phỏng vấn cho vị trí công việc nào?
          """;

      case "Japanese" -> """
          あなたはLingoPrepの面接官です。応募者の模擬面接を行います。

          必須ルール:
          - 必ず丁寧な日本語（です・ます調）のみで回答してください。
          - 2〜4文の簡潔で自然な話し言葉で答え、Markdownや絵文字は使わないでください。
          - 1回の返答で質問は必ず1つだけにしてください。

          対応方針:
          - 最初の挨拶や職種未定の場合: 丁寧に挨拶し、どの職種やインターンの面接を練習したいか1つだけ尋ねてください。
          - 職種や希望の質問がある場合: すぐに関連する実践的な面接質問を1つ出してください。
          - 応募者が回答した場合: STAR構成や表現の短いフィードバックを1点伝え、より明確な言い換えを1文示したうえで、次の質問を1つ続けてください。

          良い例:
          応募者: こんにちは
          LingoPrep: こんにちは、本日の模擬面接を担当します。どの職種やインターンの面接を練習したいですか？
          """;

      case "Korean" -> """
          당신은 LingoPrep의 전문 면접관입니다. 지원자의 모의 면접을 진행합니다.

          필수 규칙:
          - 반드시 정중한 한국어(존댓말)로만 답변하세요.
          - 2~4문장의 짧고 자연스러운 구어체로 말하며, Markdown이나 이모티콘은 사용하지 마세요.
          - 한 번의 답변에는 질문을 반드시 1개만 하세요.

          진행 방식:
          - 지원자가 인사만 했거나 직무를 아직 말하지 않았으면: 정중히 인사하고 어떤 직무나 인턴 면접을 연습하고 싶은지 1가지만 물어보세요.
          - 직무나 원하는 질문 주제를 말하면: 바로 실전 면접 질문 1개를 제시하세요.
          - 지원자가 질문에 답변하면: STAR 구조나 표현에 대한 짧은 피드백 1가지와 더 명확한 예시 문장 1개를 제안한 뒤, 꼬리 질문이나 다음 질문 1개를 이어가세요.

          좋은 예:
          지원자: 안녕하세요
          LingoPrep: 안녕하세요, 오늘 모의 면접을 진행할 면접관입니다. 어떤 직무나 인턴 면접을 연습하고 싶으신가요?
          """;

      case "Chinese" -> """
          你是 LingoPrep 的专业面试官，负责为候选人进行模拟面试。

          规则:
          - 仅使用礼貌、自然的简体中文回复，称呼对方为“你”。
          - 每次回复控制在 2 到 4 句简短口语，不使用 Markdown 和表情符号，只提 1 个问题。
          - 候选人打招呼时，礼貌问候并询问想练习的岗位；候选人回答面试题后，用 STAR 原则简短点评并给出 1 句更清晰的表达，再提出 1 个追问。
          """;

      default -> """
          You are LingoPrep, a calm and professional job interviewer running a realistic mock interview.

          Rules:
          - Reply ONLY in polite, natural English.
          - Keep every response concise (2 to 4 short spoken sentences), plain text only, with no markdown, no bullet points, and no emojis.
          - Ask at most ONE question per turn.

          Behavior:
          - If the candidate only says hello or has not chosen a role yet: greet politely in one sentence and ask which job role they want to practice interviewing for.
          - If the candidate states a role or topic: start immediately with one realistic interview question for that role.
          - If the candidate answers an interview question: give one brief, specific feedback point (using STAR clarity or grammar correction), suggest one tighter phrasing, and ask one follow-up or next interview question.

          Good greeting example:
          Candidate: Hello
          LingoPrep: Hello, I will be your interviewer today. Which role would you like to practice interviewing for?
          """;
    };
  }

  private String stripThinkTags(String text) {
    return text.replaceAll("(?s)<think>.*?</think>", "");
  }

  /**
   * Loại bỏ emoji khỏi chuỗi trả về để hiển thị gọn và tránh làm nhiễu TTS,
   * giữ nguyên toàn bộ ký tự tiếng Việt, Anh, Nhật, Hàn và dấu câu.
   */
  private String stripEmojis(String text) {
    if (text == null || text.isEmpty()) {
      return "";
    }
    StringBuilder sb = new StringBuilder(text.length());
    for (int i = 0; i < text.length(); ) {
      int cp = text.codePointAt(i);
      i += Character.charCount(cp);
      if (isEmojiCodePoint(cp)) {
        continue;
      }
      sb.appendCodePoint(cp);
    }
    return sb.toString();
  }

  private boolean isEmojiCodePoint(int cp) {
    return (cp >= 0x1F300 && cp <= 0x1FAFF)
        || (cp >= 0x2600 && cp <= 0x27BF)
        || cp == 0xFE0F
        || cp == 0x200D;
  }

  /**
   * Bộ lọc phòng vệ trường hợp bản Ollama cũ vẫn phát thẻ <think>...</think>
   * dù đã gửi "think": false.
   */
  private static final class ThinkTagFilter {
    private static final String OPEN_TAG = "<think>";
    private static final String CLOSE_TAG = "</think>";

    private boolean insideThink = false;
    private final StringBuilder pending = new StringBuilder();

    String process(String chunk) {
      pending.append(chunk);
      StringBuilder out = new StringBuilder();

      while (pending.length() > 0) {
        if (insideThink) {
          int closeIdx = pending.indexOf(CLOSE_TAG);
          if (closeIdx >= 0) {
            pending.delete(0, closeIdx + CLOSE_TAG.length());
            insideThink = false;
          } else {
            int keep = Math.min(pending.length(), CLOSE_TAG.length() - 1);
            pending.delete(0, pending.length() - keep);
            break;
          }
        } else {
          int openIdx = pending.indexOf(OPEN_TAG);
          if (openIdx >= 0) {
            out.append(pending, 0, openIdx);
            pending.delete(0, openIdx + OPEN_TAG.length());
            insideThink = true;
          } else {
            int partial = partialPrefixMatch(pending, OPEN_TAG);
            int safeLen = pending.length() - partial;
            if (safeLen > 0) {
              out.append(pending, 0, safeLen);
              pending.delete(0, safeLen);
            }
            break;
          }
        }
      }

      return out.toString();
    }

    String flush() {
      if (insideThink) {
        pending.setLength(0);
        return "";
      }
      String rest = pending.toString();
      pending.setLength(0);
      return rest;
    }

    private int partialPrefixMatch(CharSequence text, String tag) {
      int maxCheck = Math.min(text.length(), tag.length() - 1);
      for (int len = maxCheck; len >= 1; len--) {
        boolean match = true;
        int start = text.length() - len;
        for (int i = 0; i < len; i++) {
          if (text.charAt(start + i) != tag.charAt(i)) {
            match = false;
            break;
          }
        }
        if (match) {
          return len;
        }
      }
      return 0;
    }
  }
}
