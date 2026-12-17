<%@page contentType="text/html" pageEncoding="UTF-8" %>
  <%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>

    <div class="col-12 col-lg-3 m-0">

      <aside class="rm-sidebar">

        <!-- Sidebar Header -->
        <div class="rm-sidebar-header">
          <div class="rm-sidebar-brand">
            <div class="rm-sidebar-logo">
              <i class="bi bi-robot"></i>
            </div>

            <div>
              <h5>RoboMate</h5>
              <span>Robot Assistant</span>
            </div>
          </div>
        </div>

        <!-- Main Navigation -->
        <div class="rm-sidebar-body">

          <div class="rm-sidebar-section">

            <span class="rm-sidebar-heading">
              ĐIỀU HƯỚNG
            </span>

            <button type="button" class="rm-sidebar-item active" data-feature="history">

              <i class="bi bi-clock-history"></i>
              <span>Lịch sử trò chuyện</span>
            </button>

            <button type="button" class="rm-sidebar-item" data-feature="new-chat">

              <i class="bi bi-plus-circle"></i>
              <span>Cuộc trò chuyện mới</span>
            </button>

          </div>

          <div class="rm-sidebar-section">

            <span class="rm-sidebar-heading">
              CÔNG CỤ
            </span>

            <button type="button" class="rm-sidebar-item" data-feature="language">

              <i class="bi bi-translate"></i>
              <span>Luyện tập ngoại ngữ</span>
            </button>

            <button type="button" class="rm-sidebar-item" data-feature="voice">

              <i class="bi bi-mic"></i>
              <span>Cài đặt giọng nói</span>
            </button>

            <button type="button" class="rm-sidebar-item" data-feature="settings">

              <i class="bi bi-gear"></i>
              <span>Cài đặt</span>
            </button>

          </div>

          <!-- Conversation History -->
          <div class="rm-sidebar-section rm-history-section">

            <div class="rm-sidebar-heading-row">
              <span class="rm-sidebar-heading">
                GẦN ĐÂY
              </span>

              <i class="bi bi-three-dots"></i>
            </div>

            <div id="sidebarConversationList">

              <!--
                    Danh sách cuộc trò chuyện sẽ được
                    tải từ dữ liệu Conversation trong database.
                    -->

              <div class="rm-history-empty">
                Chưa có cuộc trò chuyện
              </div>

            </div>

          </div>

        </div>

        <!-- Sidebar Footer -->
        <div class="rm-sidebar-footer">

          <div class="rm-sidebar-user">
            <div class="rm-sidebar-user-avatar">
              <i class="bi bi-person-fill"></i>
            </div>

            <div>
              <strong>Người dùng</strong>
              <span>RoboMate Account</span>
            </div>
          </div>

        </div>

      </aside>

    </div>