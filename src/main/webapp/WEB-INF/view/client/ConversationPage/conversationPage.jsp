<%@page contentType="text/html" pageEncoding="UTF-8" %>
  <%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
    <%@taglib uri="http://www.springframework.org/tags/form" prefix="form" %>
      <%@ taglib uri="http://java.sun.com/jsp/jstl/fmt" prefix="fmt" %>
        <!DOCTYPE html>
        <html lang="vi">

        <head>
          <meta charset="UTF-8">
          <meta name="viewport" content="width=device-width, initial-scale=1.0">
          <title>Điều khiển Robot &amp; Trò chuyện — RoboMate-01</title>

          <!-- Bootstrap 5.3 CSS (Bắt buộc theo yêu cầu chỉ sử dụng Bootstrap) -->
          <link href="https://cdn.jsdelivr.net/npm/bootstrap@5.3.3/dist/css/bootstrap.min.css" rel="stylesheet">
          <!-- Bootstrap Icons để hiển thị biểu tượng điều hướng, robot và trò chuyện -->
          <link href="https://cdn.jsdelivr.net/npm/bootstrap-icons@1.11.3/font/bootstrap-icons.min.css"
            rel="stylesheet">
          <!-- Google Fonts theo Design System RoboMate-01 -->
          <link
            href="https://fonts.googleapis.com/css2?family=Hanken+Grotesk:wght@400;500;600;700&amp;family=Outfit:wght@500;600;700&amp;family=Reddit+Mono:wght@400;500&amp;display=swap"
            rel="stylesheet">

          <link rel="stylesheet" href="https://cdnjs.cloudflare.com/ajax/libs/font-awesome/6.5.2/css/all.min.css">

          <!-- CSS tùy chỉnh RoboMate-01 -->
          <link rel="stylesheet" href="/css/robot-control.css">
          <link rel="stylesheet" href="/css/microphone.css">
          <meta name="_csrf" content="${_csrf.token}" />
          <meta name="_csrf_header" content="${_csrf.headerName}" />

        </head>

        <body>




          <main class="container-xl  ">


            <div class="row g-4 align-items-stretch">
              <jsp:include page="../layout/featureLeft.jsp" />
              <div class="col-12 col-lg-9 m-0">
                <section class="rm-card overflow-hidden">
                  <div class="d-flex justify-content-between align-items-center px-4 py-3 border-bottom bg-white">
                    <h2 class="h6 fw-semibold mb-0">Lịch sử cuộc trò chuyện</h2>
                    <span class="font-mono-tabular small text-secondary">Hiển thị 6 / 48 bản ghi</span>
                  </div>

                  <div class="table-responsive">
                    <table id="tblHistoryLogs" class="table table-hover align-middle mb-0">
                      <thead>
                        <tr>
                          <th scope="col" class="ps-4">Mã log</th>
                          <th scope="col">Thời gian</th>
                          <th scope="col">Loại</th>
                          <th scope="col">Chủ thể</th>
                          <th scope="col">Nội dung trò chuyện / Lệnh điều khiển</th>
                          <th scope="col" class="pe-4 text-end">Trạng thái</th>
                        </tr>
                      </thead>
                      <tbody>
                        <!-- Dòng dữ liệu mẫu 1: Hội thoại người dùng -->
                        <tr>
                          <td class="ps-4 font-mono-tabular small text-secondary">#LOG-1048</td>
                          <td class="font-mono-tabular small">04/12/2026 14:20:02</td>
                          <td><span class="badge badge-log-chat">Trò chuyện</span></td>
                          <td class="fw-medium">Người điều khiển</td>
                          <td>Rõ, giữ tốc độ trung bình và báo lại khi đến nơi.</td>
                          <td class="pe-4 text-end"><span class="badge badge-status-done">Đã gửi</span></td>
                        </tr>

                        <!-- Dòng dữ liệu mẫu 2: Lệnh di chuyển -->
                        <tr>
                          <td class="ps-4 font-mono-tabular small text-secondary">#LOG-1047</td>
                          <td class="font-mono-tabular small">04/12/2026 14:19:45</td>
                          <td><span class="badge badge-log-move">Di chuyển</span></td>
                          <td class="fw-medium">Bảng điều khiển</td>
                          <td>Lệnh <code class="font-mono-tabular">FORWARD</code> — Tiến lên (Tốc độ: MEDIUM - 0.8 m/s)
                          </td>
                          <td class="pe-4 text-end"><span class="badge badge-status-done">Hoàn tất</span></td>
                        </tr>

                        <!-- Dòng dữ liệu mẫu 3: Phản hồi Robot -->
                        <tr>
                          <td class="ps-4 font-mono-tabular small text-secondary">#LOG-1046</td>
                          <td class="font-mono-tabular small">04/12/2026 14:19:16</td>
                          <td><span class="badge badge-log-chat">Trò chuyện</span></td>
                          <td class="fw-medium">RoboMate-01</td>
                          <td>Nhiệt độ kho B1 hiện tại là 22.4°C (mức ổn định). Tôi đang chờ xác nhận hướng di chuyển.
                          </td>
                          <td class="pe-4 text-end"><span class="badge badge-status-done">Đã nhận</span></td>
                        </tr>

                        <!-- Dòng dữ liệu mẫu 4: Hội thoại người dùng -->
                        <tr>
                          <td class="ps-4 font-mono-tabular small text-secondary">#LOG-1045</td>
                          <td class="font-mono-tabular small">04/12/2026 14:19:12</td>
                          <td><span class="badge badge-log-chat">Trò chuyện</span></td>
                          <td class="fw-medium">Người điều khiển</td>
                          <td>Kiểm tra giúp tôi nhiệt độ kho B1 và di chuyển tới cửa số 3.</td>
                          <td class="pe-4 text-end"><span class="badge badge-status-done">Đã gửi</span></td>
                        </tr>

                        <!-- Dòng dữ liệu mẫu 5: Lệnh di chuyển -->
                        <tr>
                          <td class="ps-4 font-mono-tabular small text-secondary">#LOG-1044</td>
                          <td class="font-mono-tabular small">04/12/2026 14:18:30</td>
                          <td><span class="badge badge-log-move">Di chuyển</span></td>
                          <td class="fw-medium">Bảng điều khiển</td>
                          <td>Lệnh <code class="font-mono-tabular">LEFT</code> — Rẽ trái 90 độ tại Hành lang 2</td>
                          <td class="pe-4 text-end"><span class="badge badge-status-done">Hoàn tất</span></td>
                        </tr>

                        <!-- Dòng dữ liệu mẫu 6: Lệnh dừng -->
                        <tr>
                          <td class="ps-4 font-mono-tabular small text-secondary">#LOG-1043</td>
                          <td class="font-mono-tabular small">04/12/2026 14:15:10</td>
                          <td><span class="badge badge-log-move">Di chuyển</span></td>
                          <td class="fw-medium">Bảng điều khiển</td>
                          <td>Lệnh <code class="font-mono-tabular">STOP</code> — Dừng tại vị trí trạm sạc A</td>
                          <td class="pe-4 text-end"><span class="badge badge-status-stopped">Đã dừng</span></td>
                        </tr>
                      </tbody>
                    </table>
                  </div>

                  <!-- Phân trang Bootstrap (Trong Spring dùng tham số ?page=1) -->
                  <div
                    class="d-flex flex-wrap justify-content-between align-items-center px-4 py-3 border-top bg-white gap-2">
                    <span class="small text-secondary">Trang 1 / 8</span>
                    <nav aria-label="Phân trang lịch sử">
                      <ul class="pagination pagination-sm mb-0">
                        <li class="page-item disabled"><a class="page-link" href="#">Trước</a></li>
                        <li class="page-item active"><a class="page-link" href="/robot/history?page=1">1</a></li>
                        <li class="page-item"><a class="page-link" href="/robot/history?page=2">2</a></li>
                        <li class="page-item"><a class="page-link" href="/robot/history?page=3">3</a></li>
                        <li class="page-item"><a class="page-link" href="/robot/history?page=2">Sau</a></li>
                      </ul>
                    </nav>
                  </div>
                </section>


              </div>
            </div>
          </main>


          <script src="/js/voice.js"></script>
          <script src="/js/chatRobot-control.js"></script>
        </body>

        </html>