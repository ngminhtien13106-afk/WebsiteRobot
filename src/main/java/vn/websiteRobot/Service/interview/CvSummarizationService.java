package vn.websiteRobot.Service.interview;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.fasterxml.jackson.databind.JsonNode;

import vn.websiteRobot.Domain.DTO.interview.CvDtos.CvProjectDto;
import vn.websiteRobot.Domain.DTO.interview.CvDtos.CvSummaryResponse;
import vn.websiteRobot.Service.rag.RagService;

/**
 * Tiền xử lý văn bản CV/JD và rút trích cấu trúc 5-7 ý chính, kỹ năng cốt lõi,
 * cùng 1-3 dự án tiêu biểu bằng Ollama qwen3:1.7b (có cơ chế fallback nội bộ).
 */
@Service
public class CvSummarizationService {

  private static final int MAX_CONTEXT_CHARS = 3600;
  private static final int MIN_BULLETS = 5;
  private static final int MAX_BULLETS = 7;
  private static final int MAX_SKILLS = 8;
  private static final int MAX_PROJECTS = 3;

  private static final List<String> PRIORITY_SECTION_KEYWORDS = List.of(
      "kỹ năng", "ky nang", "skills", "technical", "công nghệ", "cong nghe", "tech stack",
      "kinh nghiệm", "kinh nghiem", "experience", "work history", "làm việc",
      "dự án", "du an", "projects", "project", "portfolio", "sản phẩm", "thành tích", "achievements");

  private static final List<String> LOW_PRIORITY_SECTION_KEYWORDS = List.of(
      "sở thích", "so thich", "hobbies", "interests", "người tham chiếu", "references",
      "thông tin cá nhân", "personal info", "mục tiêu nghề nghiệp");

  private static final List<String> KNOWN_SKILLS = List.of(
      "Java", "Spring Boot", "Spring MVC", "Spring Security", "Hibernate", "JPA",
      "JavaScript", "TypeScript", "React", "Next.js", "Vue", "Angular", "Node.js", "Express",
      "Python", "FastAPI", "Django", "Flask", "C#", ".NET", "ASP.NET", "Go", "PHP", "Laravel",
      "MySQL", "PostgreSQL", "MongoDB", "Redis", "SQL Server", "Oracle", "Elasticsearch",
      "Docker", "Kubernetes", "AWS", "GCP", "Azure", "Linux", "CI/CD", "Git", "Kafka", "RabbitMQ",
      "REST API", "GraphQL", "WebSocket", "Microservices", "HTML/CSS", "Tailwind CSS", "Bootstrap",
      "Flutter", "React Native", "Android", "Swift", "Kotlin", "TensorFlow", "PyTorch", "Ollama",
      "SEO", "Google Ads", "Facebook Ads", "Content Marketing", "CRM", "Excel", "Power BI", "SQL",
      "Figma", "Jira", "Scrum", "Selenium", "JUnit", "Postman");

  private static final Pattern PROJECT_HEADER_PATTERN = Pattern.compile(
      "(?i)^(?:dự án|du an|project|hệ thống|he thong|ứng dụng|ung dung|website|web app|app|platform)\\s*[:\\-–]?\\s*(.+)$");

  private final CvDocumentTextExtractor documentExtractor;
  private final OllamaInterviewClient ollamaClient;
  private final DocumentSummaryExtractor plainTextExtractor;
  private final RagService ragService;

  public CvSummarizationService(
      CvDocumentTextExtractor documentExtractor,
      OllamaInterviewClient ollamaClient,
      DocumentSummaryExtractor plainTextExtractor,
      RagService ragService) {
    this.documentExtractor = documentExtractor;
    this.ollamaClient = ollamaClient;
    this.plainTextExtractor = plainTextExtractor;
    this.ragService = ragService;
  }

  public CvSummaryResponse extractAndSummarize(MultipartFile file) {
    return extractAndSummarize(file, null, null);
  }

  public CvSummaryResponse extractAndSummarize(MultipartFile file, String sessionId, String industry) {
    String rawText = documentExtractor.extractText(file);
    String sourceName = file.getOriginalFilename() != null ? file.getOriginalFilename().trim() : "cv-upload";
    return summarizeRawText(rawText, sourceName, sessionId, industry);
  }

  public CvSummaryResponse summarizeRawText(String rawText, String sourceName) {
    return summarizeRawText(rawText, sourceName, null, null);
  }

  public CvSummaryResponse summarizeRawText(String rawText, String sourceName, String sessionId, String industry) {
    if (rawText == null || rawText.isBlank()) {
      throw new IllegalArgumentException("Nội dung CV/JD không được để trống.");
    }

    String safeSource = (sourceName == null || sourceName.isBlank()) ? "CV văn bản" : sourceName.trim();
    int indexedChunks = 0;
    if (sessionId != null && !sessionId.isBlank()) {
      indexedChunks = ragService.indexCvForSession(sessionId, rawText, safeSource, industry);
    }

    String preparedText = preprocessForSmallModel(rawText);

    CvSummaryResponse result;
    try {
      result = summarizeWithOllama(preparedText, safeSource, indexedChunks);
    } catch (Exception ignored) {
      result = buildFallbackSummary(preparedText, safeSource, indexedChunks);
    }
    return result;
  }

  /**
   * Dọn ký tự thừa và ưu tiên các mục Kỹ năng / Kinh nghiệm / Dự án trong giới hạn ~3.600 ký tự
   * để không tràn ngữ cảnh qwen3:1.7b.
   */
  public String preprocessForSmallModel(String rawText) {
    String normalized = rawText
        .replace("\u0000", " ")
        .replace("\r\n", "\n")
        .replace('\r', '\n')
        .replaceAll("[\\t\\x0B\\f]+", " ");

    String[] lines = normalized.split("\n");
    List<String> priorityLines = new ArrayList<>();
    List<String> regularLines = new ArrayList<>();

    boolean inPrioritySection = false;
    boolean inLowPrioritySection = false;

    for (String rawLine : lines) {
      String line = rawLine.replaceAll("\\s+", " ").trim();
      if (line.length() < 2) {
        continue;
      }

      String lower = line.toLowerCase(Locale.ROOT);
      if (line.length() <= 60 && containsAny(lower, PRIORITY_SECTION_KEYWORDS)) {
        inPrioritySection = true;
        inLowPrioritySection = false;
      } else if (line.length() <= 60 && containsAny(lower, LOW_PRIORITY_SECTION_KEYWORDS)) {
        inPrioritySection = false;
        inLowPrioritySection = true;
      }

      if (inPrioritySection) {
        priorityLines.add(line);
      } else if (!inLowPrioritySection) {
        regularLines.add(line);
      }
    }

    StringBuilder sb = new StringBuilder();
    appendWithinLimit(sb, priorityLines, MAX_CONTEXT_CHARS);
    if (sb.length() < MAX_CONTEXT_CHARS - 200) {
      appendWithinLimit(sb, regularLines, MAX_CONTEXT_CHARS);
    }

    String result = sb.toString().trim();
    if (result.isEmpty()) {
      String compact = normalized.replaceAll("\\s+", " ").trim();
      return compact.length() > MAX_CONTEXT_CHARS ? compact.substring(0, MAX_CONTEXT_CHARS) : compact;
    }
    return result;
  }

  private CvSummaryResponse summarizeWithOllama(String preparedText, String sourceName, int indexedChunks) {
    String systemPrompt = """
        /no_think
        You are an expert technical recruiter extracting concise, factual interview notes from a candidate CV or JD.
        Output ONLY valid JSON with this exact schema:
        {
          "summary_bullets": ["5 to 7 concise bullets in Vietnamese covering core skills, experience, and notable projects"],
          "core_skills": ["up to 8 main skills or technologies explicitly found in the text"],
          "projects": [
            {
              "name": "exact project name from text",
              "role": "candidate role or responsibility",
              "tech_stack": "technologies used in this project",
              "highlight": "1 short concrete fact or metric from the project",
              "probe_angle": "1 concrete deep-dive angle (architecture trade-off, toughest bug, personal contribution, or measurable impact)"
            }
          ]
        }
        Strict rules:
        - Keep facts strictly grounded in the provided CV/JD. Never invent project names, companies, or metrics.
        - Write summary_bullets and probe_angle in clear, concise Vietnamese. Keep exact tech/project names intact.
        - summary_bullets must contain 5 to 7 short items (each under 120 characters).
        - core_skills must contain at most 8 items.
        - projects must contain 1 to 3 notable projects if any project/work item exists in the text.
        """;

    JsonNode json = ollamaClient.generateCvSummaryJson(List.of(
        Map.of("role", "system", "content", systemPrompt),
        Map.of("role", "user", "content", "CV/JD content:\n" + preparedText)));

    List<String> bullets = readCleanStringList(json.path("summary_bullets"), MAX_BULLETS, 140);
    List<String> skills = readCleanStringList(json.path("core_skills"), MAX_SKILLS, 45);
    List<CvProjectDto> projects = readProjects(json.path("projects"));

    // Bổ sung fallback từng phần nếu model nhỏ trả thiếu trường
    CvSummaryResponse fallback = buildFallbackSummary(preparedText, sourceName, indexedChunks);

    if (skills.isEmpty()) {
      skills = fallback.coreSkills();
    }
    if (projects.isEmpty()) {
      projects = fallback.projects();
    }
    if (bullets.size() < MIN_BULLETS) {
      Set<String> merged = new LinkedHashSet<>(bullets);
      for (String fb : fallback.summaryBullets()) {
        if (merged.size() >= MIN_BULLETS) {
          break;
        }
        merged.add(fb);
      }
      bullets = new ArrayList<>(merged);
    }
    if (bullets.size() > MAX_BULLETS) {
      bullets = new ArrayList<>(bullets.subList(0, MAX_BULLETS));
    }

    return new CvSummaryResponse(bullets, skills, projects, true, sourceName, indexedChunks);
  }

  public CvSummaryResponse buildFallbackSummary(String preparedText, String sourceName) {
    return buildFallbackSummary(preparedText, sourceName, 0);
  }

  public CvSummaryResponse buildFallbackSummary(String preparedText, String sourceName, int indexedChunks) {
    List<String> skills = extractSkillsFallback(preparedText);
    List<CvProjectDto> projects = extractProjectsFallback(preparedText, skills);
    List<String> bullets = buildFallbackBullets(preparedText, skills, projects);
    return new CvSummaryResponse(bullets, skills, projects, false, sourceName, indexedChunks);
  }

  private List<String> extractSkillsFallback(String text) {
    Set<String> found = new LinkedHashSet<>();
    String lower = text.toLowerCase(Locale.ROOT);
    for (String skill : KNOWN_SKILLS) {
      String token = skill.toLowerCase(Locale.ROOT);
      Pattern p = Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(token) + "(?![\\p{L}\\p{N}])");
      if (p.matcher(lower).find()) {
        found.add(skill);
        if (found.size() >= MAX_SKILLS) {
          break;
        }
      }
    }
    return new ArrayList<>(found);
  }

  private List<CvProjectDto> extractProjectsFallback(String text, List<String> globalSkills) {
    List<CvProjectDto> projects = new ArrayList<>();
    String[] lines = text.split("\n");
    Set<String> seenNames = new LinkedHashSet<>();

    for (int i = 0; i < lines.length && projects.size() < MAX_PROJECTS; i++) {
      String line = lines[i].replaceAll("^\\s*[-*•\\d.)]+\\s*", "").trim();
      if (line.length() < 6 || line.length() > 140) {
        continue;
      }

      Matcher m = PROJECT_HEADER_PATTERN.matcher(line);
      if (!m.matches()) {
        continue;
      }

      String rawTitle = m.group(1).trim();
      if (rawTitle.isBlank() || rawTitle.length() < 3) {
        continue;
      }

      // Cắt phần tên dự án gọn nếu dòng kèm dấu ngoặc hoặc dấu gạch ngang
      String name = rawTitle;
      String inlineDetail = "";
      int sepIdx = findTitleSeparator(rawTitle);
      if (sepIdx > 3) {
        name = rawTitle.substring(0, sepIdx).trim();
        inlineDetail = rawTitle.substring(sepIdx + 1).trim();
      }
      if (name.length() > 70) {
        name = name.substring(0, 70).trim();
      }
      String normKey = name.toLowerCase(Locale.ROOT);
      if (!seenNames.add(normKey)) {
        continue;
      }

      // Gom thêm 1-2 dòng mô tả liền kề dưới tên dự án
      StringBuilder contextBlock = new StringBuilder(rawTitle);
      for (int j = i + 1; j < Math.min(lines.length, i + 4); j++) {
        String nextLine = lines[j].trim();
        if (nextLine.isEmpty() || PROJECT_HEADER_PATTERN.matcher(nextLine.replaceAll("^\\s*[-*•\\d.)]+\\s*", "")).matches()) {
          break;
        }
        if (nextLine.length() <= 40 && containsAny(nextLine.toLowerCase(Locale.ROOT), PRIORITY_SECTION_KEYWORDS)) {
          break;
        }
        contextBlock.append(" ").append(nextLine);
      }

      String blockStr = contextBlock.toString();
      List<String> projectSkills = extractSkillsFallback(blockStr);
      String techStack = !projectSkills.isEmpty()
          ? String.join(", ", projectSkills.subList(0, Math.min(4, projectSkills.size())))
          : (!globalSkills.isEmpty()
              ? String.join(", ", globalSkills.subList(0, Math.min(3, globalSkills.size())))
              : "Công nghệ trong CV");

      String role = detectRoleFromBlock(blockStr);
      String highlight = !inlineDetail.isBlank()
          ? trimText(inlineDetail, 120)
          : trimText(blockStr.replace(name, "").replaceAll("^\\s*[:\\-–|]+\\s*", "").trim(), 120);
      if (highlight.isBlank()) {
        highlight = "Dự án thực tế nổi bật được ứng viên liệt kê trong CV.";
      }

      String probeAngle = "Hỏi rõ phần bạn trực tiếp triển khai, lỗi khó nhất gặp phải và kết quả đo được trong dự án " + name + ".";
      projects.add(new CvProjectDto(name, role, techStack, highlight, probeAngle));
    }

    return projects;
  }

  private List<String> buildFallbackBullets(String text, List<String> skills, List<CvProjectDto> projects) {
    Set<String> bullets = new LinkedHashSet<>();

    if (!skills.isEmpty()) {
      bullets.add("Kỹ năng chính: " + String.join(", ", skills));
    }

    for (CvProjectDto p : projects) {
      StringBuilder line = new StringBuilder("Dự án ").append(p.name());
      if (p.techStack() != null && !p.techStack().isBlank()) {
        line.append(" (").append(p.techStack()).append(")");
      }
      if (p.highlight() != null && !p.highlight().isBlank()) {
        line.append(": ").append(trimText(p.highlight(), 75));
      }
      bullets.add(trimText(line.toString(), 130));
    }

    for (String extra : plainTextExtractor.extractKeyBullets(text, MAX_BULLETS)) {
      if (bullets.size() >= MAX_BULLETS) {
        break;
      }
      if (extra.length() >= 8) {
        bullets.add(trimText(extra, 130));
      }
    }

    // Đảm bảo tối thiểu 5 ý nếu văn bản có đủ câu dài
    if (bullets.size() < MIN_BULLETS) {
      for (String sentence : text.split("[.!?\\n]+")) {
        String s = sentence.replaceAll("\\s+", " ").trim();
        if (s.length() >= 15) {
          bullets.add(trimText(s, 130));
        }
        if (bullets.size() >= MIN_BULLETS) {
          break;
        }
      }
    }

    List<String> out = new ArrayList<>(bullets);
    return out.size() > MAX_BULLETS ? out.subList(0, MAX_BULLETS) : out;
  }

  private List<String> readCleanStringList(JsonNode arrayNode, int limit, int maxChars) {
    Set<String> out = new LinkedHashSet<>();
    if (arrayNode != null && arrayNode.isArray()) {
      for (JsonNode item : arrayNode) {
        String val = OllamaInterviewClient.cleanSpokenReply(item.asText(""));
        if (!val.isBlank()) {
          out.add(trimText(val, maxChars));
          if (out.size() >= limit) {
            break;
          }
        }
      }
    }
    return new ArrayList<>(out);
  }

  private List<CvProjectDto> readProjects(JsonNode projectsNode) {
    List<CvProjectDto> list = new ArrayList<>();
    if (projectsNode == null || !projectsNode.isArray()) {
      return list;
    }

    for (JsonNode node : projectsNode) {
      String name = OllamaInterviewClient.cleanSpokenReply(node.path("name").asText(""));
      if (name.isBlank()) {
        continue;
      }
      String role = OllamaInterviewClient.cleanSpokenReply(node.path("role").asText(""));
      String techStack = OllamaInterviewClient.cleanSpokenReply(
          node.has("tech_stack") ? node.path("tech_stack").asText("") : node.path("techStack").asText(""));
      String highlight = OllamaInterviewClient.cleanSpokenReply(node.path("highlight").asText(""));
      String probeAngle = OllamaInterviewClient.cleanSpokenReply(
          node.has("probe_angle") ? node.path("probe_angle").asText("") : node.path("probeAngle").asText(""));

      if (role.isBlank()) {
        role = "Thành viên phát triển chính";
      }
      if (probeAngle.isBlank()) {
        probeAngle = "Làm rõ phần đóng góp cá nhân, bài toán kỹ thuật khó nhất và kết quả đo được.";
      }

      list.add(new CvProjectDto(
          trimText(name, 80),
          trimText(role, 80),
          trimText(techStack, 100),
          trimText(highlight, 140),
          trimText(probeAngle, 150)));

      if (list.size() >= MAX_PROJECTS) {
        break;
      }
    }
    return list;
  }

  private String detectRoleFromBlock(String block) {
    String lower = block.toLowerCase(Locale.ROOT);
    if (lower.contains("backend") || lower.contains("api")) return "Backend Developer";
    if (lower.contains("frontend") || lower.contains("ui")) return "Frontend Developer";
    if (lower.contains("fullstack") || lower.contains("full-stack")) return "Fullstack Developer";
    if (lower.contains("leader") || lower.contains("trưởng nhóm") || lower.contains("lead")) return "Team Lead";
    if (lower.contains("tester") || lower.contains("qa")) return "QA / Tester";
    if (lower.contains("marketing") || lower.contains("content")) return "Marketing";
    return "Thành viên triển khai";
  }

  private int findTitleSeparator(String text) {
    int dash = text.indexOf(" - ");
    int enDash = text.indexOf(" – ");
    int pipe = text.indexOf(" | ");
    int colon = text.indexOf(": ");
    int best = -1;
    for (int idx : new int[] { dash, enDash, pipe, colon }) {
      if (idx > 3 && (best < 0 || idx < best)) {
        best = idx;
      }
    }
    return best;
  }

  private void appendWithinLimit(StringBuilder sb, List<String> lines, int maxChars) {
    for (String line : lines) {
      if (sb.length() + line.length() + 1 > maxChars) {
        break;
      }
      if (sb.length() > 0) {
        sb.append('\n');
      }
      sb.append(line);
    }
  }

  private boolean containsAny(String lower, List<String> keywords) {
    for (String kw : keywords) {
      if (lower.contains(kw)) {
        return true;
      }
    }
    return false;
  }

  private String trimText(String text, int maxChars) {
    if (text == null) return "";
    String clean = text.replaceAll("\\s+", " ").trim();
    if (clean.length() <= maxChars) return clean;
    int cut = clean.lastIndexOf(' ', maxChars);
    return (cut > maxChars / 2 ? clean.substring(0, cut) : clean.substring(0, maxChars)).trim();
  }
}
