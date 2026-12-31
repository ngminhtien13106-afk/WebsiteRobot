<%@page contentType="text/html" pageEncoding="UTF-8" %>
  <%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
    <%@taglib uri="http://www.springframework.org/tags/form" prefix="form" %>

      <div class="ros-chat-sidebar-col">
        <aside class="rm-sidebar" aria-label="Bảng điều khiển ngôn ngữ và giọng nói">

          <!-- Mini OLED Robot Face Visor -->
          <div class="ros-chat-visor-panel">
            <div class="ros-visor-bezel" aria-hidden="true">
              <div id="chatRobotVisor" class="ros-visor-screen" data-state="ready">
                <svg class="ros-visor-svg" viewBox="0 0 220 92" fill="none" xmlns="http://www.w3.org/2000/svg">
                  <g class="ros-eyes-group">
                    <g class="ros-eye-wrap">
                      <rect class="ros-eye-capsule" x="58" y="18" width="26" height="32" rx="11" />
                      <circle class="ros-eye-glint" cx="67" cy="27" r="2.5" />
                      <path class="ros-eye-happy" d="M58 40 C63 23, 79 23, 84 40" stroke-width="6" stroke-linecap="round" />
                      <rect class="ros-eye-focus" x="56" y="29" width="30" height="12" rx="6" />
                    </g>
                    <g class="ros-eye-wrap">
                      <rect class="ros-eye-capsule" x="136" y="18" width="26" height="32" rx="11" />
                      <circle class="ros-eye-glint" cx="145" cy="27" r="2.5" />
                      <path class="ros-eye-happy" d="M136 40 C141 23, 157 23, 162 40" stroke-width="6" stroke-linecap="round" />
                      <rect class="ros-eye-focus" x="134" y="29" width="30" height="12" rx="6" />
                    </g>
                  </g>

                  <!-- Ready -->
                  <line class="ros-mouth-idle" x1="88" y1="71" x2="132" y2="71" stroke-width="2.4" stroke-linecap="round" />

                  <!-- Speaking -->
                  <g class="ros-eq-group">
                    <rect class="ros-eq-bar" x="80" y="66" width="4" height="10" rx="2" />
                    <rect class="ros-eq-bar" x="92" y="63" width="4" height="16" rx="2" />
                    <rect class="ros-eq-bar" x="108" y="60" width="4" height="22" rx="2" />
                    <rect class="ros-eq-bar" x="124" y="63" width="4" height="16" rx="2" />
                    <rect class="ros-eq-bar" x="136" y="66" width="4" height="10" rx="2" />
                  </g>

                  <!-- Listening -->
                  <g class="ros-listen-group">
                    <rect class="ros-listen-bar" x="88" y="66" width="4" height="10" rx="2" />
                    <rect class="ros-listen-bar" x="108" y="61" width="4" height="20" rx="2" />
                    <rect class="ros-listen-bar" x="128" y="66" width="4" height="10" rx="2" />
                  </g>

                  <!-- Analyzing -->
                  <g class="ros-think-group">
                    <circle class="ros-think-dot" cx="94" cy="71" r="3.2" />
                    <circle class="ros-think-dot" cx="110" cy="71" r="3.2" />
                    <circle class="ros-think-dot" cx="126" cy="71" r="3.2" />
                  </g>
                </svg>
              </div>
            </div>
            <div class="ros-chat-visor-status">
              <span class="online-dot"></span>
              <span id="chatVisorStatusText">Sẵn sàng hội thoại</span>
            </div>
          </div>

          <!-- Touch Controls -->
          <div class="rm-sidebar-body">
            <div class="rm-sidebar-section">
              <span class="rm-sidebar-heading">Ngôn ngữ robot trả lời</span>
              <div class="ros-lang-touch-grid">
                <div class="language-option rm-sidebar-item" data-language="Vietnamese">
                  <i class="bi bi-translate"></i>
                  <span>Tiếng Việt</span>
                </div>
                <div class="language-option rm-sidebar-item" data-language="English">
                  <i class="bi bi-translate"></i>
                  <span>English</span>
                </div>
                <div class="language-option rm-sidebar-item" data-language="Japanese">
                  <i class="bi bi-translate"></i>
                  <span>日本語</span>
                </div>
                <div class="language-option rm-sidebar-item" data-language="Korean">
                  <i class="bi bi-translate"></i>
                  <span>한국어</span>
                </div>
              </div>
            </div>

            <div class="rm-sidebar-section">
              <span class="rm-sidebar-heading">Ngôn ngữ bạn nói (Micro)</span>
              <div class="ros-speak-touch-grid">
                <div class="language-option-speak rm-sidebar-item active" data-language="auto">
                  <i class="bi bi-mic"></i>
                  <span>Tự nhận diện</span>
                </div>
                <div class="language-option-speak rm-sidebar-item" data-language="vi">
                  <span>VI</span>
                </div>
                <div class="language-option-speak rm-sidebar-item" data-language="en">
                  <span>EN</span>
                </div>
                <div class="language-option-speak rm-sidebar-item" data-language="ja">
                  <span>JA</span>
                </div>
                <div class="language-option-speak rm-sidebar-item" data-language="ko">
                  <span>KO</span>
                </div>
              </div>
            </div>

            <div class="rm-sidebar-section">
              <span class="rm-sidebar-heading">Nguồn giọng nói &amp; nhận diện</span>
              <div class="iv-choice-row iv-choice-row--stack" role="radiogroup"
                aria-label="Nguồn giọng nói và nhận diện">
                <button type="button" class="iv-choice-btn is-selected" data-voice-engine="webspeech"
                  aria-pressed="true">
                  <span>Web Speech API</span>
                </button>
                <button type="button" class="iv-choice-btn" data-voice-engine="gateway" aria-pressed="false">
                  <span>FastAPI AI Gateway</span>
                </button>
              </div>
            </div>
          </div>

        </aside>
      </div>
