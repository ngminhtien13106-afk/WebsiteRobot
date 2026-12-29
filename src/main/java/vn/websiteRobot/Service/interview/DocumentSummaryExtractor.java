package vn.websiteRobot.Service.interview;

import java.util.List;

/**
 * Interface trích xuất & rút gọn JD/CV thành 5-7 ý ngắn
 * để không tràn ngữ cảnh model cục bộ qwen3:1.7b (chuẩn bị sẵn cho PDF ở Giai đoạn 2).
 */
public interface DocumentSummaryExtractor {

  List<String> extractKeyBullets(String rawText, int maxBullets);
}
