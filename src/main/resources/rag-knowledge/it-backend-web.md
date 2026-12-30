# Kiến thức phỏng vấn IT Backend & Web

## Java & Spring Boot (IoC, Bean Lifecycle, Exception Handling)
Spring Boot quản lý bean qua IoC Container với scope mặc định là singleton, vì vậy Service/Controller không nên giữ trạng thái mutable theo từng request để tránh race condition. Ứng viên nên biết Constructor Injection giúp dễ viết unit test và bất biến hơn Field Injection. Xử lý lỗi API chuẩn cần dùng @RestControllerAdvice để trả mã HTTP đúng nghĩa (400 cho dữ liệu sai, 404 khi không tìm thấy, 409 khi xung đột dữ liệu) thay vì trả 500 kèm stack trace.

## SQL, Index, Query Optimization & N+1 Problem
Chỉ mục (B-Tree Index) giúp tăng tốc SELECT/WHERE/JOIN/ORDER BY nhưng làm chậm INSERT/UPDATE do phải cập nhật cây index; composite index tuân theo quy tắc leftmost prefix. Khi dùng JPA/Hibernate, lỗi phổ biến nhất là N+1 query khi tải danh sách cha rồi duyệt quan hệ lazy ở từng phần tử; cách xử lý chuẩn là JOIN FETCH, @EntityGraph hoặc tách query phân trang rõ ràng. Kiểm tra hiệu năng truy vấn phải dùng EXPLAIN để xem type, key, rows và tránh full table scan.

## Database Transaction, Isolation & Concurrency
@Transactional trong Spring hoạt động qua proxy AOP nên tự gọi nội bộ trong cùng class sẽ không kích hoạt transaction; mặc định rollback với RuntimeException/Error chứ không rollback checked exception nếu không khai báo rollbackFor. Khi xử lý đặt lịch, trừ tồn kho hoặc thanh toán đồng thời, ứng viên cần hiểu cơ chế tránh double-booking: pessimistic lock (SELECT FOR UPDATE), optimistic lock (@Version), unique constraint ở tầng DB hoặc distributed lock với Redis (có TTL).

## REST API Design, Idempotency & Caching
REST API tốt cần đặt tên resource dạng danh từ số nhiều, dùng đúng HTTP method (GET đọc, POST tạo mới, PUT/PATCH cập nhật, DELETE xóa) và đảm bảo tính idempotent cho GET/PUT/DELETE. Với dữ liệu đọc nhiều ít đổi, cache bằng Redis hoặc Caffeine giúp giảm tải DB nhưng phải nói rõ chiến lược hết hạn (TTL) và làm mới cache (cache invalidation) khi dữ liệu gốc thay đổi. Các cuộc gọi HTTP ra dịch vụ ngoài bắt buộc phải đặt connect/read timeout và xử lý lỗi biên.

## Authentication, JWT & Web Security
Phân biệt rõ Authentication (xác thực danh tính) và Authorization (phân quyền truy cập tài nguyên). Khi dùng JWT cần nắm cơ chế chữ ký (HMAC/RSA), thời gian sống ngắn cho access token, refresh token rotation, và rủi ro lưu token ở localStorage (dễ bị XSS) so với HttpOnly Secure Cookie (cần chống CSRF). Luôn dùng PreparedStatement/JPA parameter binding chống SQL Injection, escape dữ liệu đầu ra chống XSS và băm mật khẩu bằng BCrypt/Argon2.

## Debugging, Logging & Performance Tuning
Quy trình xử lý lỗi sản xuất chuẩn gồm: tái hiện lỗi ổn định, đọc stack trace và log có correlation/request ID, khoanh vùng nguyên nhân gốc (DB chậm, memory leak, thread block, timeout), kiểm chứng bằng benchmark hoặc load test trước và sau khi sửa, và bổ sung regression test để lỗi không tái diễn. Số liệu đo lường thuyết phục thường là p95 latency, throughput (RPS), tỷ lệ lỗi hoặc mức giảm bộ nhớ.
