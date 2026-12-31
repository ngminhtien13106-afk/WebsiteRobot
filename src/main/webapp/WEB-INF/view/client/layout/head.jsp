<%@page contentType="text/html" pageEncoding="UTF-8" %>
  <%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
    <%@taglib uri="http://www.springframework.org/tags/form" prefix="form" %>
      <%@ taglib uri="http://java.sun.com/jsp/jstl/fmt" prefix="fmt" %>
        <!-- 1. THANH ĐIỀU HƯỚNG TỐI GIẢN (CHUYỂN GIỮA CÁC CHỨC NĂNG TRÊN 1 MÀN HÌNH) -->
        <header class="lp-header">
          <div class="lp-container">
            <nav class="lp-nav" aria-label="Điều hướng chính">
              <a href="/" class="lp-brand">
                <span class="lp-brand-mark" aria-hidden="true">
                  <svg width="16" height="16" viewBox="0 0 16 16" fill="none">
                    <rect x="2" y="5" width="2" height="6" rx="1" fill="currentColor" />
                    <rect x="7" y="2.5" width="2" height="11" rx="1" fill="currentColor" />
                    <rect x="12" y="4.5" width="2" height="7" rx="1" fill="currentColor" />
                  </svg>
                </span>
                <span>LingoPrep</span>
              </a>

              <ul class="lp-nav-links" id="lpNavMenu">
                <li>
                  <a href="/" class="lp-nav-item ">
                    Trang chủ
                  </a>
                </li>
                <li>
                  <a href="/chat" class="lp-nav-item">
                    Phòng trò chuyện
                  </a>
                </li>
                <li>
                  <a href="/interview" class="lp-nav-item">
                    Phòng phỏng vấn
                  </a>
                </li>
                <li>
                  <a href="/page/conversation" class="lp-nav-item">
                    Lịch sử
                  </a>
                </li>
              </ul>

              <div class="lp-nav-actions">
                <button type="button" class="lp-theme-toggle" id="lpThemeToggle" data-lp-theme-toggle
                  aria-label="Chuyển sang nền tối" title="Chuyển sang nền tối" aria-pressed="false">
                  <svg class="lp-theme-icon lp-theme-icon--moon" width="18" height="18" viewBox="0 0 24 24"
                    fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round"
                    stroke-linejoin="round" aria-hidden="true">
                    <path d="M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z" />
                  </svg>
                  <svg class="lp-theme-icon lp-theme-icon--sun" width="18" height="18" viewBox="0 0 24 24"
                    fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round"
                    stroke-linejoin="round" aria-hidden="true">
                    <circle cx="12" cy="12" r="4" />
                    <path d="M12 2v2M12 20v2M4.93 4.93l1.41 1.41M17.66 17.66l1.41 1.41M2 12h2M20 12h2M6.34 17.66l-1.41 1.41M19.07 4.93l-1.41 1.41" />
                  </svg>
                </button>
                <a href="/interview" class="lp-btn-primary lp-btn-nav">
                  Bắt đầu luyện thử
                </a>
                <button type="button" class="lp-nav-toggle" id="lpNavToggle" aria-expanded="false"
                  aria-controls="lpNavMenu" aria-label="Mở menu điều hướng">
                  <i class="bi bi-list"></i>
                </button>
              </div>

            </nav>
          </div>
        </header>