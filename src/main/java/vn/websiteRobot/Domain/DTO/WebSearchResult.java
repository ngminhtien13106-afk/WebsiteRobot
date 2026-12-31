package vn.websiteRobot.Domain.DTO;

/**
 * Kết quả tìm kiếm web gọn nhẹ cho luồng /chat.
 */
public record WebSearchResult(
    String title,
    String url,
    String snippet) {
}
