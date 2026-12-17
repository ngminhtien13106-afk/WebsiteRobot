package vn.websiteRobot.Domain.DTO;
// Trong Java, record giúp tạo các lớp chứa dữ liệu ngắn gọn.

// Nếu viết bằng class thông thường, bạn thường phải khai báo:
// - Constructor.
// - Getter.
// - Các phương thức hỗ trợ khác.
// Còn với record, Java tự sinh những thành phần cần thiết.
public record ChatHistoryResponse(
        String question,
        String answer) {
}
