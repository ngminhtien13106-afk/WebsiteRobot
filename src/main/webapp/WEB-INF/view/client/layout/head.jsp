<%@page contentType="text/html" pageEncoding="UTF-8" %>
  <%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
    <%@taglib uri="http://www.springframework.org/tags/form" prefix="form" %>
      <%@ taglib uri="http://java.sun.com/jsp/jstl/fmt" prefix="fmt" %>
        <!-- 1. THANH ĐIỀU HƯỚNG TỐI GIẢN (CHUYỂN GIỮA CÁC CHỨC NĂNG TRÊN 1 MÀN HÌNH) -->
        <header class="lp-header">
          <div class="lp-container">
            <nav class="lp-nav" aria-label="Điều hướng chính">
              <button type="button" class="lp-brand" data-switch-panel="home">
                <span class="lp-brand-mark" aria-hidden="true">
                  <svg width="16" height="16" viewBox="0 0 16 16" fill="none">
                    <rect x="2" y="5" width="2" height="6" rx="1" fill="currentColor" />
                    <rect x="7" y="2.5" width="2" height="11" rx="1" fill="currentColor" />
                    <rect x="12" y="4.5" width="2" height="7" rx="1" fill="currentColor" />
                  </svg>
                </span>
                <span>LingoPrep</span>
              </button>

              <ul class="lp-nav-links" id="lpNavMenu">
                <li>
                  <a href="/" class="lp-nav-item ">
                    Trang chủ
                  </a>
                </li>
                <li>
                  <a href="/chat" class="lp-nav-item">
                    Phòng luyện nhanh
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