package vn.websiteRobot.Service.interview;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

/**
 * Trích xuất văn bản thuần từ tệp CV/JD định dạng PDF, DOCX, TXT, MD.
 */
@Component
public class CvDocumentTextExtractor {

  public static final long MAX_FILE_SIZE_BYTES = 10L * 1024 * 1024; // 10 MB

  private static final Set<String> SUPPORTED_EXTENSIONS = Set.of("pdf", "docx", "txt", "md");

  public String extractText(MultipartFile file) {
    if (file == null || file.isEmpty()) {
      throw new IllegalArgumentException("Vui lòng chọn tệp CV hoặc JD để tải lên.");
    }

    if (file.getSize() > MAX_FILE_SIZE_BYTES) {
      throw new IllegalArgumentException("Tệp vượt quá giới hạn 10 MB. Vui lòng chọn tệp nhẹ hơn.");
    }

    String filename = file.getOriginalFilename();
    String ext = resolveExtension(filename);
    if (!SUPPORTED_EXTENSIONS.contains(ext)) {
      throw new IllegalArgumentException(
          "Định dạng tệp chưa được hỗ trợ ở máy chủ. Hãy tải tệp PDF, DOCX, TXT, MD hoặc chọn ảnh JPG/PNG.");
    }

    try {
      String extracted = switch (ext) {
        case "pdf" -> extractPdf(file.getBytes());
        case "docx" -> extractDocx(file.getInputStream());
        default -> new String(file.getBytes(), StandardCharsets.UTF_8);
      };

      String cleaned = extracted == null ? "" : extracted.trim();
      if (cleaned.isEmpty()) {
        if ("pdf".equals(ext)) {
          throw new IllegalArgumentException(
              "Không đọc được chữ từ tệp PDF này (có thể là PDF dạng ảnh scan). Hãy chụp hoặc tải ảnh trang CV để đọc OCR.");
        }
        throw new IllegalArgumentException("Tệp không có nội dung văn bản để phân tích.");
      }
      return cleaned;
    } catch (IllegalArgumentException e) {
      throw e;
    } catch (IOException e) {
      throw new IllegalArgumentException("Không thể đọc tệp đã tải lên. Hãy kiểm tra tệp có bị hỏng hoặc đặt mật khẩu không.");
    }
  }

  private String extractPdf(byte[] bytes) throws IOException {
    try (PDDocument document = Loader.loadPDF(bytes)) {
      if (document.isEncrypted()) {
        throw new IllegalArgumentException("Tệp PDF đang được đặt mật khẩu bảo vệ. Vui lòng mở khóa trước khi tải lên.");
      }
      PDFTextStripper stripper = new PDFTextStripper();
      stripper.setSortByPosition(true);
      return stripper.getText(document);
    }
  }

  private String extractDocx(InputStream inputStream) throws IOException {
    StringBuilder sb = new StringBuilder();
    try (XWPFDocument doc = new XWPFDocument(inputStream)) {
      for (XWPFParagraph paragraph : doc.getParagraphs()) {
        String text = paragraph.getText();
        if (text != null && !text.isBlank()) {
          sb.append(text.trim()).append('\n');
        }
      }
      for (XWPFTable table : doc.getTables()) {
        for (XWPFTableRow row : table.getRows()) {
          StringBuilder rowText = new StringBuilder();
          for (XWPFTableCell cell : row.getTableCells()) {
            String cellText = cell.getText();
            if (cellText != null && !cellText.isBlank()) {
              if (rowText.length() > 0) {
                rowText.append(" | ");
              }
              rowText.append(cellText.trim().replaceAll("\\s+", " "));
            }
          }
          if (rowText.length() > 0) {
            sb.append(rowText).append('\n');
          }
        }
      }
    }
    return sb.toString();
  }

  private String resolveExtension(String filename) {
    if (filename == null || filename.isBlank()) {
      return "";
    }
    int dotIdx = filename.lastIndexOf('.');
    if (dotIdx < 0 || dotIdx == filename.length() - 1) {
      return "";
    }
    return filename.substring(dotIdx + 1).trim().toLowerCase(Locale.ROOT);
  }
}
