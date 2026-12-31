<%@page contentType="text/html" pageEncoding="UTF-8" %>
  <%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
    <%@taglib uri="http://www.springframework.org/tags/form" prefix="form" %>
      <%@ taglib uri="http://java.sun.com/jsp/jstl/fmt" prefix="fmt" %>
        <!-- ROBOT OS TOP STATUS BAR (44px FIXED) -->
        <header class="ros-statusbar lp-header">
          <div class="ros-status-left">
            <a href="/" class="ros-brand">
              <span class="ros-brand-mark" aria-hidden="true">
                <svg width="14" height="14" viewBox="0 0 16 16" fill="none">
                  <rect x="2" y="5" width="2" height="6" rx="1" fill="currentColor" />
                  <rect x="7" y="2.5" width="2" height="11" rx="1" fill="currentColor" />
                  <rect x="12" y="4.5" width="2" height="7" rx="1" fill="currentColor" />
                </svg>
              </span>
              <span>LingoPrep OS</span>
            </a>
            <span class="ros-sys-dot" aria-hidden="true"></span>
            <span class="ros-sys-label">Hệ thống sẵn sàng</span>
          </div>

          <div class="ros-status-center">
            <span class="ros-mode-pill" id="rosModeTitle">Màn hình chờ</span>
          </div>

          <div class="ros-status-right">
            <span id="rosClock" class="ros-clock ros-mono" aria-label="Đồng hồ hệ thống">--:--</span>
            <button type="button" id="rosFullscreenBtn" class="ros-status-btn" aria-pressed="false"
              title="Toàn màn hình" aria-label="Toàn màn hình">
              <i class="bi bi-fullscreen" aria-hidden="true"></i>
            </button>
            <button type="button" class="ros-status-btn lp-theme-toggle" id="lpThemeToggle" data-lp-theme-toggle
              aria-label="Chuyển sang nền tối" title="Chuyển sang nền tối" aria-pressed="false">
              <svg class="lp-theme-icon lp-theme-icon--moon" width="16" height="16" viewBox="0 0 24 24"
                fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round"
                stroke-linejoin="round" aria-hidden="true">
                <path d="M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z" />
              </svg>
              <svg class="lp-theme-icon lp-theme-icon--sun" width="16" height="16" viewBox="0 0 24 24"
                fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round"
                stroke-linejoin="round" aria-hidden="true">
                <circle cx="12" cy="12" r="4" />
                <path d="M12 2v2M12 20v2M4.93 4.93l1.41 1.41M17.66 17.66l1.41 1.41M2 12h2M20 12h2M6.34 17.66l-1.41 1.41M19.07 4.93l-1.41 1.41" />
              </svg>
            </button>
          </div>
        </header>

        <!-- ROBOT OS NAVIGATION DOCK (LEFT VERTICAL >= 900px / BOTTOM BAR < 900px) -->
        <nav class="ros-dock" aria-label="Điều hướng Robot OS">
          <ul class="ros-dock-list" id="lpNavMenu">
            <li>
              <a href="/" class="ros-dock-item lp-nav-item">
                <i class="bi bi-house-door" aria-hidden="true"></i>
                <span>Trang chủ</span>
              </a>
            </li>
            <li>
              <a href="/chat" class="ros-dock-item lp-nav-item">
                <i class="bi bi-chat-dots" aria-hidden="true"></i>
                <span>Trò chuyện</span>
              </a>
            </li>
            <li>
              <a href="/interview" class="ros-dock-item lp-nav-item">
                <i class="bi bi-mic" aria-hidden="true"></i>
                <span>Phỏng vấn</span>
              </a>
            </li>
            <li>
              <a href="/page/conversation" class="ros-dock-item lp-nav-item">
                <i class="bi bi-clock-history" aria-hidden="true"></i>
                <span>Lịch sử</span>
              </a>
            </li>
          </ul>
        </nav>
