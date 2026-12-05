<%@page contentType="text/html" pageEncoding="UTF-8" %>
  <%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
    <%@taglib uri="http://www.springframework.org/tags/form" prefix="form" %>
      <%@ taglib uri="http://java.sun.com/jsp/jstl/fmt" prefix="fmt" %>
        <div class="col-lg-7 d-flex">
          <section class="rm-card p-4 w-100 d-flex flex-column">
            <!-- Tiêu đề khung trò chuyện -->
            <div class="d-flex flex-wrap justify-content-between align-items-center mb-3 pb-2 border-bottom gap-2">
              <div>
                <h2 class="h5 fw-semibold mb-0">Màn hình nội dung trò chuyện</h2>
                <span class="text-secondary small">Phiên làm việc: <span
                    class="font-mono-tabular">#RM-2026-0412</span></span>
              </div>
              <a href="../history/History.html" class="btn btn-sm btn-outline-secondary">
                <i class="bi bi-journal-text me-1"></i>Xem lại lịch sử
              </a>
            </div>


            <div id="chatDisplayBox" class="chat-display-area d-flex flex-column gap-3 mb-3">
              <!-- Tin nhắn mẫu 1: Từ Robot -->
              <div class="d-flex flex-column align-items-start">
                <span class="small text-secondary mb-1 font-mono-tabular">RoboMate-01 • 14:18:05</span>
                <div class="chat-bubble chat-bubble-robot">
                  Xin chào! RoboMate-01 đã sẵn sàng tại Khu A - Hành lang 2. Mức pin hiện tại đạt 86% và cảm biến
                  phía trước thông thoáng.
                </div>
              </div>

              <!-- Tin nhắn mẫu 2: Từ Người điều khiển -->
              <div class="d-flex flex-column align-items-end">
                <span class="small text-secondary mb-1 font-mono-tabular">Người điều khiển • 14:19:12</span>
                <div class="chat-bubble chat-bubble-user">
                  Kiểm tra giúp tôi nhiệt độ kho B1 và di chuyển tới cửa số 3.
                </div>
              </div>

              <!-- Tin nhắn mẫu 3: Từ Robot -->
              <div class="d-flex flex-column align-items-start">
                <span class="small text-secondary mb-1 font-mono-tabular">RoboMate-01 • 14:19:16</span>
                <div class="chat-bubble chat-bubble-robot">
                  Nhiệt độ kho B1 hiện tại là 22.4°C (mức ổn định). Tôi đang chờ xác nhận hướng di chuyển từ bảng
                  điều khiển bên trái để tiến tới cửa số 3.
                </div>
              </div>

              <!-- Tin nhắn mẫu 4: Từ Người điều khiển -->
              <div class="d-flex flex-column align-items-end">
                <span class="small text-secondary mb-1 font-mono-tabular">Người điều khiển • 14:20:02</span>
                <div class="chat-bubble chat-bubble-user">
                  Rõ, giữ tốc độ trung bình và báo lại khi đến nơi.
                </div>
              </div>
            </div>


            <form id="chatInputForm" action="/robot/chat/send" method="post" class="mt-auto">
              <label for="txtChatMessage" class="form-label fw-semibold small mb-1">
                Nhập nội dung trò chuyện với Robot
              </label>
              <div class="input-group">

                <input type="text" id="txtChatMessage" name="messageContent" class="form-control py-2"
                  placeholder="Nhập câu hỏi hoặc lời nhắn cho RoboMate-01..." maxlength="500" required>

                <button type="submit" id="btnSendChat" name="action" value="SEND_MESSAGE"
                  class="btn btn-rm-primary px-4 d-inline-flex align-items-center gap-2">
                  <i class="bi bi-send-fill"></i>
                  <span>Gửi tin nhắn</span>
                </button>
              </div>
              <div class="form-text small">
                Thuộc tính form: <code>action=&#34;/robot/chat/send&#34;</code> • Textbox:
                <code>name=&#34;messageContent&#34;</code> • Button: <code>id=&#34;btnSendChat&#34;</code>
              </div>
            </form>
          </section>
        </div>