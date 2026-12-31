<%@page contentType="text/html" pageEncoding="UTF-8" %>
  <%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
    <%@taglib uri="http://www.springframework.org/tags/form" prefix="form" %>
      <%@ taglib uri="http://java.sun.com/jsp/jstl/fmt" prefix="fmt" %>
        <div class="ros-home-grid">
          <!-- KHU VỰC TRUNG TÂM / TRÁI (~58%): MÀN HÌNH KHUÔN MẶT ROBOT STANDBY -->
          <section class="ros-standby-stage" aria-label="Màn hình chờ tương tác Robot">
            <div class="ros-visor-bezel ros-standby-visor-wrap">
              <div id="rosStandbyVisor" class="ros-visor-screen" data-state="ready" role="button" tabindex="0"
                aria-label="Chạm vào màn hình robot để đổi lời chào">
                <svg class="ros-visor-svg" viewBox="0 0 320 154" fill="none" xmlns="http://www.w3.org/2000/svg">
                  <path d="M18 10 H302" stroke="#FFFFFF" stroke-opacity="0.06" stroke-width="1" stroke-linecap="round" />
                  <path d="M16 24 V16 H24 M296 16 H304 V24 M16 130 V138 H24 M296 138 H304 V130"
                    stroke="#94A3B8" stroke-opacity="0.24" stroke-width="1.25" stroke-linecap="round" stroke-linejoin="round" />

                  <g class="ros-eyes-group">
                    <g class="ros-eye-wrap">
                      <rect class="ros-eye-capsule" x="86" y="36" width="40" height="48" rx="17" />
                      <circle class="ros-eye-glint" cx="100" cy="49" r="3.8" />
                      <path class="ros-eye-happy" d="M86 66 C94 43, 118 43, 126 66" stroke-width="9" stroke-linecap="round" />
                    </g>
                    <g class="ros-eye-wrap">
                      <rect class="ros-eye-capsule" x="194" y="36" width="40" height="48" rx="17" />
                      <circle class="ros-eye-glint" cx="208" cy="49" r="3.8" />
                      <path class="ros-eye-happy" d="M194 66 C202 43, 226 43, 234 66" stroke-width="9" stroke-linecap="round" />
                    </g>
                  </g>

                  <line class="ros-mouth-idle" x1="132" y1="114" x2="188" y2="114" stroke-width="2.6" stroke-linecap="round" />
                </svg>
              </div>
            </div>

            <p id="rosStandbyGreeting" class="ros-standby-greeting" aria-live="polite">
              Chào bạn. Chọn Phỏng vấn để luyện 4 câu theo khung STAR hoặc Trò chuyện nhanh để hỏi đáp ngay.
            </p>

            <div class="ros-standby-meta">
              <span><i class="bi bi-mic" aria-hidden="true"></i> Nhận diện giọng nói trực tiếp</span>
              <span><i class="bi bi-volume-up" aria-hidden="true"></i> Tự đọc phản hồi theo từng câu</span>
            </div>
          </section>

          <!-- KHU VỰC PHẢI (~42%): Ô CHẠM KHỞI ĐỘNG NHANH (QUICK ACTION TILES) -->
          <section class="ros-home-tiles" aria-label="Chức năng khởi động nhanh">
            <a href="/interview" class="ros-tile-primary">
              <div class="ros-tile-top">
                <span class="ros-tile-icon" aria-hidden="true">
                  <i class="bi bi-mic-fill"></i>
                </span>
                <i class="bi bi-arrow-right ros-tile-arrow" aria-hidden="true"></i>
              </div>
              <div>
                <h1 class="ros-tile-title">Bắt đầu Phỏng vấn</h1>
                <p class="ros-tile-desc">4 câu hỏi khung, hỏi xoáy theo CV/RAG và chấm điểm STAR.</p>
              </div>
            </a>

            <a href="/chat" class="ros-tile-secondary">
              <div class="ros-tile-top">
                <span class="ros-tile-icon" aria-hidden="true">
                  <i class="bi bi-chat-dots-fill"></i>
                </span>
                <i class="bi bi-arrow-right ros-tile-arrow" aria-hidden="true"></i>
              </div>
              <div>
                <h2 class="ros-tile-title">Trò chuyện nhanh AI</h2>
                <p class="ros-tile-desc">Hỏi đáp 4 ngôn ngữ kết hợp tìm kiếm web và kho tri thức.</p>
              </div>
            </a>

            <div class="ros-home-subrow">
              <a href="/history" class="ros-tile-compact">
                <div class="ros-tile-compact-head">
                  <span>Xem Lịch sử</span>
                  <i class="bi bi-clock-history" aria-hidden="true"></i>
                </div>
                <span class="ros-tile-compact-sub">Phiên luyện tập đã lưu &amp; điểm STAR</span>
              </a>

              <div class="ros-tile-compact" aria-label="4 ngôn ngữ hỗ trợ">
                <div class="ros-tile-compact-head">
                  <span>4 ngôn ngữ</span>
                  <i class="bi bi-translate" aria-hidden="true"></i>
                </div>
                <div class="ros-lang-pills ros-mono">
                  <span class="ros-lang-pill">VI</span>
                  <span class="ros-lang-pill">EN</span>
                  <span class="ros-lang-pill">JA</span>
                  <span class="ros-lang-pill">KO</span>
                </div>
              </div>
            </div>
          </section>
        </div>
