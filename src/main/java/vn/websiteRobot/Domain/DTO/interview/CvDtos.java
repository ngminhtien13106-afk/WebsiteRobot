package vn.websiteRobot.Domain.DTO.interview;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;

public final class CvDtos {

  private CvDtos() {
  }

  public record CvProjectDto(
      @JsonProperty("name") String name,
      @JsonProperty("role") String role,
      @JsonProperty("tech_stack") @JsonAlias("techStack") String techStack,
      @JsonProperty("highlight") String highlight,
      @JsonProperty("probe_angle") @JsonAlias("probeAngle") String probeAngle) {
  }

  public record CvSummaryResponse(
      @JsonProperty("summary_bullets") @JsonAlias("summaryBullets") List<String> summaryBullets,
      @JsonProperty("core_skills") @JsonAlias("coreSkills") List<String> coreSkills,
      @JsonProperty("projects") List<CvProjectDto> projects,
      @JsonProperty("summarized_by_ai") @JsonAlias("summarizedByAi") boolean summarizedByAi,
      @JsonProperty("source_name") @JsonAlias("sourceName") String sourceName,
      @JsonProperty("rag_chunk_count") @JsonAlias("ragChunkCount") int ragChunkCount) {
  }

  public record CvProfileDto(
      @JsonProperty("summary_bullets") @JsonAlias("summaryBullets") List<String> summaryBullets,
      @JsonProperty("core_skills") @JsonAlias("coreSkills") List<String> coreSkills,
      @JsonProperty("projects") List<CvProjectDto> projects) {
  }

  public record SummarizeTextRequest(
      String rawText,
      String sourceName,
      String sessionId,
      String industry) {
  }
}
