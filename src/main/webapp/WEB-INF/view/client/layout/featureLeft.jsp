<%@page contentType="text/html" pageEncoding="UTF-8" %>
  <%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
    <%@taglib uri="http://www.springframework.org/tags/form" prefix="form" %>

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

            <div class="rm-sidebar-section navbarCollapse">

              <span class="rm-sidebar-heading">
                ĐIỀU HƯỚNG
              </span>

              <a href="/" style="text-decoration: none;" class="rm-sidebar-item">
                <i class="bi bi-chat-left-text"></i>
                <span>Cuộc trò chuyện</span>
              </a>

              <a href="/page/conversation" style="text-decoration: none;" class="rm-sidebar-item">
                <i class="bi bi-clock-history"></i>
                <span>Lịch sử trò chuyện</span>
              </a>

            </div>

            <div class="rm-sidebar-section">

              <span class="rm-sidebar-heading">
                Ngôn ngữ trả lời
              </span>

              <button type="button" class="rm-sidebar-item" data-feature="language">

                <i class="bi bi-translate"></i>
                <span>Tiếng việt</span>
              </button>

              <button type="button" class="rm-sidebar-item" data-feature="voice">

                <i class="bi bi-translate"></i>
                <span>한국인</span>
              </button>

              <button type="button" class="rm-sidebar-item" data-feature="settings">

                <i class="bi bi-translate"></i>
                <span>English</span>
              </button>

              <button type="button" class="rm-sidebar-item" data-feature="settings">

                <i class="bi bi-translate"></i>
                <span>中国人</span>
              </button>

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