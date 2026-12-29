<%@page contentType="text/html" pageEncoding="UTF-8" %>
  <%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
    <%@taglib uri="http://www.springframework.org/tags/form" prefix="form" %>

      <div class="col-12 col-lg-3 m-0">

        <aside class="rm-sidebar">

          <!-- Sidebar Header -->
          <div class="rm-sidebar-header">
            <div class="rm-sidebar-brand">
              <div class="rm-sidebar-logo">
                <i class="bi bi-soundwave"></i>
              </div>

              <div>
                <h5>LingoPrep</h5>
                <span>Phòng luyện phỏng vấn</span>
              </div>
            </div>
          </div>

          <!-- Main Navigation -->
          <div class="rm-sidebar-body">



            <div class="rm-sidebar-section">

              <span class="rm-sidebar-heading">
                Ngôn ngữ robot trả lời
              </span>

              <div class="rm-language-scroll">

                <div class="language-option rm-sidebar-item" data-language="Vietnamese">
                  <i class="bi bi-translate"></i>
                  <span>Tiếng Việt</span>
                </div>

                <div class="language-option rm-sidebar-item" data-language="Korean">
                  <i class="bi bi-translate"></i>
                  <span>한국어</span>
                </div>

                <div class="language-option rm-sidebar-item" data-language="English">
                  <i class="bi bi-translate"></i>
                  <span>English</span>
                </div>

                <div class="language-option rm-sidebar-item" data-language="Japanese">
                  <i class="bi bi-translate"></i>
                  <span>日本語</span>
                </div>

              </div>
            </div>

            <div class="rm-sidebar-section">

              <span class="rm-sidebar-heading">
                Ngôn ngữ bạn nói (Micro)
              </span>

              <div class="rm-language-scroll">

                <div class="language-option-speak rm-sidebar-item active" data-language="auto">
                  <i class="bi bi-mic"></i>
                  <span>Tự nhận diện</span>
                </div>

                <div class="language-option-speak rm-sidebar-item" data-language="vi">
                  <i class="bi bi-mic"></i>
                  <span>Tiếng Việt</span>
                </div>

                <div class="language-option-speak rm-sidebar-item" data-language="ko">
                  <i class="bi bi-mic"></i>
                  <span>한국어</span>
                </div>

                <div class="language-option-speak rm-sidebar-item" data-language="en">
                  <i class="bi bi-mic"></i>
                  <span>English</span>
                </div>

                <div class="language-option-speak rm-sidebar-item" data-language="ja">
                  <i class="bi bi-mic"></i>
                  <span>日本語</span>
                </div>

              </div>
            </div>

            <div class="rm-sidebar-section">

              <span class="rm-sidebar-heading">
                Nguồn giọng nói &amp; nhận diện
              </span>

              <div class="iv-choice-row iv-choice-row--stack" role="radiogroup"
                aria-label="Nguồn giọng nói và nhận diện">
                <button type="button" class="iv-choice-btn is-selected" data-voice-engine="webspeech"
                  aria-pressed="true">
                  <span>Web Speech API</span>
                  <small>Chạy ngay trên trình duyệt</small>
                </button>
                <button type="button" class="iv-choice-btn" data-voice-engine="gateway"
                  aria-pressed="false">
                  <span>FastAPI AI Gateway</span>
                  <small>Whisper + Supertonic cục bộ</small>
                </button>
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
                <strong>Ứng viên</strong>
                <span>Phiên luyện tập cá nhân</span>
              </div>
            </div>
          </div>

        </aside>

      </div>