<%@page contentType="text/html" pageEncoding="UTF-8" %>
  <%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
    <!DOCTYPE html>
    <html lang="vi">

    <head>
      <meta charset="UTF-8">
      <meta name="viewport" content="width=device-width, initial-scale=1.0">
      <script src="/js/theme-init.js"></script>
      <title>LingoPrep — Luyện phỏng vấn đa ngôn ngữ bằng giọng nói</title>

      <link href="https://cdn.jsdelivr.net/npm/bootstrap-icons@1.11.3/font/bootstrap-icons.min.css" rel="stylesheet">
      <link rel="preconnect" href="https://fonts.googleapis.com">
      <link rel="preconnect" href="https://fonts.gstatic.com" crossorigin>
      <link
        href="https://fonts.googleapis.com/css2?family=Be+Vietnam+Pro:wght@400;500;600;700&amp;family=JetBrains+Mono:wght@400;500&amp;family=Noto+Sans+JP:wght@400;500;700&amp;family=Noto+Sans+KR:wght@400;500;700&amp;display=swap"
        rel="stylesheet">
      <link rel="stylesheet" href="/css/landing.css">
      <link rel="stylesheet" href="/css/robot-control.css">
      <link rel="stylesheet" href="/css/interview-studio.css">
      <link rel="stylesheet" href="/css/cv-intake.css">
      <link rel="stylesheet" href="/css/theme-mode.css">
      <link rel="stylesheet" href="/css/robot-screen.css">
      <c:if test="${not empty _csrf}">
        <meta name="_csrf" content="${_csrf.token}" />
        <meta name="_csrf_header" content="${_csrf.headerName}" />
      </c:if>
    </head>

    <body class="iv-body">

      <!-- TOP NAVIGATION
      <header class="iv-header">
        <div class="iv-container">
          <nav class="iv-nav" aria-label="Điều hướng LingoPrep">
            <a href="/" class="iv-brand">
              <span class="iv-brand-mark" aria-hidden="true">
                <svg width="16" height="16" viewBox="0 0 16 16" fill="none">
                  <rect x="2" y="5" width="2" height="6" rx="1" fill="currentColor" />
                  <rect x="7" y="2.5" width="2" height="11" rx="1" fill="currentColor" />
                  <rect x="12" y="4.5" width="2" height="7" rx="1" fill="currentColor" />
                </svg>
              </span>
              <span>LingoPrep</span>
            </a>


             <div class="iv-nav-right">
              <button type="button" id="ivThemeToggle" class="iv-theme-btn" aria-label="Chuyển chế độ sáng tối">
                <i class="bi bi-moon"></i>
                <span>Nền tối dịu</span>
              </button>
            </div> 
          </nav>
        </div>
      </header> -->

      <jsp:include page="../layout/head.jsp" />

      <main class="iv-main">
        <div class="iv-container">

          <!-- =========================================================
           GIAI ĐOẠN 1: THIẾT LẬP BỐI CẢNH PHỎNG VẤN
      ========================================================= -->
          <section id="ivSetupView" class="iv-setup-view" aria-label="Thiết lập bối cảnh phỏng vấn">
            <div class="iv-setup-header">
              <h1>Thiết lập buổi phỏng vấn</h1>
              <p>
                Chọn ngành nghề, ngôn ngữ, nguồn giọng nói và dán nhanh JD/CV để robot hỏi sát thực tế.
              </p>
            </div>

            <div class="iv-setup-grid">
              <!-- Cột trái: Nội dung & Giọng nói -->
              <div class="iv-card iv-setup-card">
                <div class="iv-field-group">
                  <label class="iv-label">Ngành nghề ứng tuyển</label>
                  <div class="iv-choice-row iv-choice-row--2">
                    <button type="button" class="iv-choice-btn is-selected" data-industry="IT">
                      <span>IT / Lập trình</span>
                      <small>Dự án, debug, thiết kế hệ thống</small>
                    </button>
                    <button type="button" class="iv-choice-btn" data-industry="MARKETING">
                      <span>Kinh doanh / Marketing</span>
                      <small>Chiến dịch, chuyển đổi, xử lý từ chối</small>
                    </button>
                    <button type="button" class="iv-choice-btn" data-industry="ADMIN_CS">
                      <span>Hành chính / CSKH</span>
                      <small>Xử lý khiếu nại, sắp xếp ưu tiên</small>
                    </button>
                    <button type="button" class="iv-choice-btn" data-industry="GENERAL">
                      <span>Tổng hợp</span>
                      <small>Phỏng vấn hành vi, làm việc nhóm</small>
                    </button>
                  </div>
                </div>

                <div class="iv-field-group">
                  <label class="iv-label">Ngôn ngữ phỏng vấn</label>
                  <div class="iv-choice-row">
                    <button type="button" class="iv-choice-btn is-selected" data-language="vi-VN">
                      <span>Tiếng Việt</span>
                      <small class="iv-mono">vi-VN</small>
                    </button>
                    <button type="button" class="iv-choice-btn" data-language="en-US">
                      <span>English</span>
                      <small class="iv-mono">en-US</small>
                    </button>
                    <button type="button" class="iv-choice-btn" data-language="ja-JP">
                      <span>日本語</span>
                      <small class="iv-mono">ja-JP</small>
                    </button>
                    <button type="button" class="iv-choice-btn" data-language="ko-KR">
                      <span>한국어</span>
                      <small class="iv-mono">ko-KR</small>
                    </button>
                  </div>
                </div>

                <div class="iv-field-group">
                  <label class="iv-label">Tốc độ giọng đọc của robot</label>
                  <div class="iv-choice-row iv-choice-row--3">
                    <button type="button" class="iv-choice-btn" data-rate="0.85">
                      <span class="iv-mono">0.85x</span>
                      <small>Chậm dễ nghe</small>
                    </button>
                    <button type="button" class="iv-choice-btn is-selected" data-rate="1.0">
                      <span class="iv-mono">1.0x</span>
                      <small>Nhịp bình thường</small>
                    </button>
                    <button type="button" class="iv-choice-btn" data-rate="1.15">
                      <span class="iv-mono">1.15x</span>
                      <small>Nhịp nhanh</small>
                    </button>
                  </div>
                </div>

                <div class="iv-field-group">
                  <label class="iv-label">Nguồn giọng nói &amp; nhận diện</label>
                  <div class="iv-choice-row iv-choice-row--2">
                    <button type="button" class="iv-choice-btn is-selected" data-voice-engine="webspeech">
                      <span>Web Speech API</span>
                      <small>Chạy ngay trên trình duyệt</small>
                    </button>
                    <button type="button" class="iv-choice-btn" data-voice-engine="gateway">
                      <span>FastAPI AI Gateway</span>
                      <small>Whisper + Supertonic cục bộ</small>
                    </button>
                  </div>
                </div>
              </div>

              <!-- Cột phải: Tùy chọn, CV/JD & Bắt đầu -->
              <div class="iv-card iv-setup-card">
                <div class="iv-toggle-grid">
                  <label class="iv-toggle-row iv-toggle-card" for="ivBilingualToggle">
                    <div>
                      <span>Phụ đề song ngữ có kiểm soát</span>
                      <small>Ẩn dịch mặc định; bấm để xem tiếng Việt.</small>
                    </div>
                    <input type="checkbox" id="ivBilingualToggle" class="iv-switch" checked>
                  </label>

                  <label class="iv-toggle-row iv-toggle-card" for="ivAutoStopToggle">
                    <div>
                      <span>Tự dừng khi ngừng nói</span>
                      <small>Dùng với Web Speech API trên Chrome/Edge.</small>
                    </div>
                    <input type="checkbox" id="ivAutoStopToggle" class="iv-switch">
                  </label>
                </div>

                <div class="iv-field-group iv-setup-jd-group">
                  <div class="cv-field-head">
                    <label class="iv-label" for="ivJdInput">Dán nhanh JD hoặc tóm tắt CV (tùy chọn)</label>
                    <div class="cv-trigger-wrap">
                      <button type="button" id="cvAddBtn" class="cv-plus-btn"
                        title="Thêm CV từ ảnh hoặc tệp"
                        aria-label="Thêm CV từ ảnh hoặc tệp"
                        aria-haspopup="menu"
                        aria-expanded="false"
                        aria-controls="cvActionMenu">
                        <i class="bi bi-plus-lg" aria-hidden="true"></i>
                      </button>

                      <div id="cvActionMenu" class="cv-popover iv-hidden" role="menu"
                        aria-label="Tùy chọn nhập CV">
                        <button type="button" id="cvCameraOption" class="cv-popover-item" role="menuitem">
                          <span class="cv-popover-icon" aria-hidden="true">
                            <i class="bi bi-camera"></i>
                          </span>
                          <span class="cv-popover-copy">
                            <strong>Chụp ảnh CV</strong>
                            <small>Mở camera, đọc chữ OCR tự động</small>
                          </span>
                        </button>

                        <button type="button" id="cvUploadOption" class="cv-popover-item" role="menuitem">
                          <span class="cv-popover-icon" aria-hidden="true">
                            <i class="bi bi-file-earmark-arrow-up"></i>
                          </span>
                          <span class="cv-popover-copy">
                            <strong>Tải file lên</strong>
                            <small>PDF, DOCX, TXT, JPG/PNG · tối đa 10 MB</small>
                          </span>
                        </button>
                      </div>
                    </div>
                  </div>

                  <input type="file" id="cvFileInput" class="cv-sr-input"
                    accept=".pdf,.docx,.txt,.md,.jpg,.jpeg,.png,.webp" tabindex="-1">
                  <input type="file" id="cvCameraFallbackInput" class="cv-sr-input"
                    accept="image/*" capture="environment" tabindex="-1">

                  <div id="cvStatusStack" class="cv-status-stack iv-hidden" aria-live="polite">
                    <div id="cvFileChip" class="cv-file-chip iv-hidden">
                      <span class="cv-file-chip-main">
                        <i class="bi bi-file-earmark-text" aria-hidden="true"></i>
                        <span id="cvFileName" class="cv-file-name"></span>
                      </span>
                      <span class="cv-file-chip-actions">
                        <button type="button" id="cvReplaceFileBtn" class="cv-chip-btn">Thay file</button>
                        <button type="button" id="cvRemoveFileBtn" class="cv-chip-btn cv-chip-btn--remove"
                          aria-label="Xóa tệp CV">Xóa</button>
                      </span>
                    </div>

                    <div id="cvProgressBox" class="cv-progress-box iv-hidden">
                      <div class="cv-progress-head">
                        <span id="cvProgressLabel">Đang phân tích CV...</span>
                        <span id="cvProgressPercent" class="iv-mono"></span>
                      </div>
                      <div class="cv-progress-track">
                        <div id="cvProgressFill" class="cv-progress-fill"></div>
                      </div>
                    </div>

                    <div id="cvErrorBanner" class="cv-error-banner iv-hidden" role="alert"></div>
                  </div>

                  <textarea id="ivJdInput" class="iv-textarea iv-setup-textarea"
                    placeholder="Dán mô tả công việc (JD), tóm tắt CV hoặc bấm nút (+) để chụp ảnh / tải file CV lên. Bạn có thể chỉnh sửa trực tiếp các ý đã rút gọn."></textarea>

                  <div id="cvSummaryCard" class="cv-summary-card iv-hidden" aria-live="polite">
                    <div class="cv-summary-head">
                      <span id="cvSummaryTitle" class="cv-summary-title"></span>
                      <div class="cv-summary-actions">
                        <button type="button" id="cvQuickEditBtn" class="cv-link-action">Chỉnh sửa nhanh</button>
                        <button type="button" id="cvClearCvBtn" class="cv-link-action cv-link-action--danger">Xóa CV</button>
                      </div>
                    </div>

                    <div id="cvSkillSection" class="iv-hidden">
                      <span class="cv-summary-section-label">Kỹ năng cốt lõi</span>
                      <div id="cvSkillTags" class="cv-skill-tags"></div>
                    </div>

                    <div id="cvProjectSection" class="iv-hidden">
                      <span class="cv-summary-section-label">Dự án sẽ được hỏi xoáy</span>
                      <ul id="cvProjectList" class="cv-project-list"></ul>
                    </div>
                  </div>
                </div>

                <div class="iv-setup-footer">
                  <div class="rag-footer-meta">
                    <span class="iv-help">4 câu hỏi khung + tối đa 1 nhịp hỏi xoáy/câu.</span>
                    <span id="ivRagStatusLine" class="rag-status-line iv-mono iv-hidden" aria-live="polite"></span>
                  </div>
                  <button type="button" id="ivStartBtn" class="iv-btn-primary iv-start-btn">
                    <i class="bi bi-play-fill"></i>
                    <span>Bắt đầu buổi phỏng vấn</span>
                  </button>
                </div>
              </div>
            </div>
          </section>

          <!-- =========================================================
           GIAI ĐOẠN 2: PHÒNG PHỎNG VẤN TRỰC TIẾP (ROBOT STAGE LAYOUT)
      ========================================================= -->
          <section id="ivRoomView" class="iv-room-shell rs-room-stage iv-hidden" aria-label="Phòng phỏng vấn trực tiếp">
            <div class="iv-room-topbar">
              <div class="iv-room-progress">
                <span id="ivProgressPill" class="iv-progress-pill iv-mono">Câu 1 / 4</span>
                <span id="ivFollowUpPill" class="iv-followup-pill iv-hidden">Hỏi xoáy 1 nhịp</span>
                <span id="ivCvFocusPill" class="cv-focus-pill iv-hidden"></span>
                <span id="ivRagContextPill" class="rag-context-pill iv-hidden"></span>
              </div>

              <div class="iv-telemetry-bar iv-mono">
                <span id="ivTimerWrap" class="iv-metric-item" title="Thời gian trả lời câu hiện tại">
                  <i class="bi bi-stopwatch"></i>
                  <span id="ivTimerValue">00:00</span>
                </span>
                <span class="iv-metric-item" title="Tốc độ nói ước tính">
                  <span id="ivLiveWpm">0 WPM</span>
                </span>
                <span class="iv-metric-item" title="Số từ đệm phát hiện trong câu hiện tại">
                  <span id="ivLiveFillers">0 từ đệm</span>
                </span>
                <button type="button" id="rsToggleLogBtn" class="rs-topbar-btn" aria-expanded="true"
                  aria-controls="ivLogDrawer" title="Ẩn/hiện cột diễn biến">
                  <i class="bi bi-layout-sidebar-inset-reverse" aria-hidden="true"></i>
                  <span>Diễn biến</span>
                </button>
                <button type="button" id="rsFocusModeBtn" class="rs-topbar-btn" aria-pressed="false"
                  title="Bật chế độ màn hình Robot toàn màn hình">
                  <i class="bi bi-display" aria-hidden="true"></i>
                  <span>Màn hình Robot</span>
                </button>
                <button type="button" id="ivFinishNowBtn" class="iv-btn-outline">
                  Kết thúc &amp; chấm điểm
                </button>
              </div>
            </div>

            <div class="iv-room-grid">
              <!-- Sân khấu trung tâm: Mặt Robot OLED Visor + Câu hỏi + Bảng điều khiển cảm ứng -->
              <div class="iv-stage-card">
                <div class="rs-stage-center">
                  <div class="rs-visor-stage">
                    <div class="rs-visor-bezel">
                      <div id="ivRobotBox" class="iv-robot-box rs-visor-box" data-state="ready" aria-hidden="true">
                        <svg class="rs-visor-svg" viewBox="0 0 320 148" fill="none" xmlns="http://www.w3.org/2000/svg">
                          <!-- Subtle OLED top glass sheen -->
                          <path d="M16 10 H304" stroke="#FFFFFF" stroke-opacity="0.06" stroke-width="1" stroke-linecap="round" />
                          <!-- Precision corner alignment hairlines -->
                          <path d="M16 24 V16 H24 M296 16 H304 V24 M16 124 V132 H24 M296 132 H304 V124"
                            stroke="#9CA3AF" stroke-opacity="0.22" stroke-width="1.25" stroke-linecap="round" stroke-linejoin="round" />

                          <!-- Analyzing subtle sweep band -->
                          <rect class="rs-scan-line" x="130" y="108" width="60" height="4" rx="2" />

                          <!-- Expressive OLED Eyes (Pure Vector — Zero Mask Overlap) -->
                          <g class="rs-eyes-group">
                            <!-- Left eye -->
                            <g class="rs-eye-wrap">
                              <rect class="rs-eye-capsule" x="88" y="34" width="38" height="46" rx="16" />
                              <circle class="rs-eye-glint" cx="101" cy="46" r="3.5" />
                              <path class="rs-eye-happy" d="M88 64 C96 42, 118 42, 126 64" stroke-width="9" stroke-linecap="round" />
                              <rect class="rs-eye-focus" x="86" y="48" width="42" height="17" rx="8.5" />
                            </g>
                            <!-- Right eye -->
                            <g class="rs-eye-wrap">
                              <rect class="rs-eye-capsule" x="194" y="34" width="38" height="46" rx="16" />
                              <circle class="rs-eye-glint" cx="207" cy="46" r="3.5" />
                              <path class="rs-eye-happy" d="M194 64 C202 42, 224 42, 232 64" stroke-width="9" stroke-linecap="round" />
                              <rect class="rs-eye-focus" x="192" y="48" width="42" height="17" rx="8.5" />
                            </g>
                          </g>

                          <!-- State: Ready — calm horizon line -->
                          <line class="rs-mouth-idle" x1="132" y1="110" x2="188" y2="110" stroke-width="2.5" stroke-linecap="round" />

                          <!-- State: Speaking — 7-bar smooth equalizer -->
                          <g class="rs-eq-group">
                            <rect class="rs-eq-bar" x="122" y="104" width="5" height="12" rx="2.5" />
                            <rect class="rs-eq-bar" x="134" y="99" width="5" height="22" rx="2.5" />
                            <rect class="rs-eq-bar" x="146" y="96" width="5" height="28" rx="2.5" />
                            <rect class="rs-eq-bar" x="157.5" y="94" width="5" height="32" rx="2.5" />
                            <rect class="rs-eq-bar" x="169" y="96" width="5" height="28" rx="2.5" />
                            <rect class="rs-eq-bar" x="181" y="99" width="5" height="22" rx="2.5" />
                            <rect class="rs-eq-bar" x="193" y="104" width="5" height="12" rx="2.5" />
                          </g>

                          <!-- State: Listening — soft warm capture wave -->
                          <g class="rs-listen-group">
                            <path class="rs-listen-arc" d="M108 102 C102 106 102 114 108 118" stroke-width="1.8" stroke-linecap="round" />
                            <path class="rs-listen-arc" d="M212 102 C218 106 218 114 212 118" stroke-width="1.8" stroke-linecap="round" />
                            <rect class="rs-listen-bar" x="132" y="104" width="5" height="12" rx="2.5" />
                            <rect class="rs-listen-bar" x="145" y="100" width="5" height="20" rx="2.5" />
                            <rect class="rs-listen-bar" x="157.5" y="97" width="5" height="26" rx="2.5" />
                            <rect class="rs-listen-bar" x="170" y="100" width="5" height="20" rx="2.5" />
                            <rect class="rs-listen-bar" x="183" y="104" width="5" height="12" rx="2.5" />
                          </g>

                          <!-- State: Analyzing — 3 rhythmic thinking dots -->
                          <g class="rs-think-group">
                            <circle class="rs-think-dot" cx="142" cy="110" r="4" />
                            <circle class="rs-think-dot" cx="160" cy="110" r="4" />
                            <circle class="rs-think-dot" cx="178" cy="110" r="4" />
                          </g>
                        </svg>
                      </div>
                    </div>

                    <div id="ivStateLabel" class="iv-state-label" data-state="ready">
                      <span class="iv-state-dot" aria-hidden="true"></span>
                      <span id="ivStateText">Sẵn sàng</span>
                    </div>
                  </div>

                  <div class="rs-question-block">
                    <p id="ivQuestionText" class="iv-question-text">
                      Câu hỏi phỏng vấn sẽ xuất hiện tại đây.
                    </p>

                    <!-- Phụ đề lớp 2 (chỉ mở khi người dùng bấm) -->
                    <div id="ivSubtitleBox" class="iv-subtitle-box iv-hidden"></div>

                    <!-- Phao cứu sinh (ẩn mặc định) -->
                    <div id="ivHintBox" class="iv-hint-box iv-hidden">
                      <strong>Gợi ý ý chính:</strong>
                      <ul id="ivHintList"></ul>
                    </div>

                    <!-- Cảnh báo quá 2 phút 30 giây -->
                    <div id="ivOvertimeAlert" class="iv-overtime-alert iv-hidden">
                      Bạn đã trả lời vượt quá 02:30. Hãy chốt ngắn phần kết quả để giữ nhịp phỏng vấn gọn gàng.
                    </div>

                    <!-- Thông báo hoàn tất phiên phỏng vấn (khi sessionCompleted = true) -->
                    <div id="ivCompletedBanner" class="iv-completed-banner iv-hidden" role="status" aria-live="polite">
                      <div class="iv-completed-banner-text">
                        <i class="bi bi-check-circle-fill" aria-hidden="true"></i>
                        <span>Đã hoàn tất buổi phỏng vấn</span>
                      </div>
                      <button type="button" id="ivCompletedEvaluateBtn" class="iv-btn-primary">
                        <i class="bi bi-clipboard2-check-fill" aria-hidden="true"></i>
                        <span>Kết thúc &amp; chấm điểm</span>
                      </button>
                    </div>
                  </div>
                </div>

                <!-- Khu điều khiển giọng nói + văn bản cảm ứng gọn phía dưới -->
                <div class="iv-controls-panel">
                  <div class="rs-dock-top-row">
                    <div class="iv-mic-row">
                      <button type="button" id="ivMicMainBtn" class="iv-mic-main-btn">
                        <i class="bi bi-mic-fill"></i>
                        <span id="ivMicBtnLabel">Bấm để nói</span>
                      </button>
                    </div>

                    <div class="iv-quick-actions">
                      <button type="button" id="ivRepeatBtn" class="iv-btn-outline">
                        <i class="bi bi-volume-up"></i> Nhắc lại câu hỏi
                      </button>
                      <button type="button" id="ivToggleSubtitleBtn" class="iv-btn-outline iv-hidden">
                        Hiện bản dịch tiếng Việt
                      </button>
                      <button type="button" id="ivToggleHintBtn" class="iv-btn-outline">
                        <i class="bi bi-lightbulb"></i> Gợi ý ý chính
                      </button>
                      <button type="button" id="ivToggleTextModeBtn" class="iv-btn-outline">
                        <i class="bi bi-keyboard"></i> Gõ văn bản
                      </button>
                    </div>
                  </div>

                  <div class="iv-answer-composer">
                    <textarea id="ivAnswerInput" class="iv-answer-input"
                      placeholder="Lời bạn nói sẽ hiện trực tiếp ở đây, hoặc bấm «Gõ văn bản» để mở rộng..."></textarea>
                    <div class="iv-answer-footer">
                      <span class="iv-help">Mẹo: Trả lời theo mạch STAR (Bối cảnh · Nhiệm vụ · Hành động · Kết
                        quả).</span>
                      <button type="button" id="ivSubmitAnswerBtn" class="iv-btn-primary">
                        <i class="bi bi-send-fill"></i> Gửi câu trả lời
                      </button>
                    </div>
                  </div>
                </div>
              </div>

              <!-- Cột phụ: Nhật ký hỏi đáp trong phiên (có thể đóng/mở gọn) -->
              <aside id="ivLogDrawer" class="iv-log-card" aria-label="Nhật ký hỏi đáp phiên hiện tại">
                <div class="iv-log-head">
                  <span>Diễn biến buổi phỏng vấn</span>
                  <button type="button" id="rsCloseLogBtn" class="rs-log-close-btn"
                    aria-label="Thu gọn cột diễn biến" title="Thu gọn cột diễn biến">
                    <i class="bi bi-x-lg" aria-hidden="true"></i>
                  </button>
                </div>
                <div id="ivLogBody" class="iv-log-body"></div>
              </aside>
            </div>
          </section>

          <!-- =========================================================
           GIAI ĐOẠN 3: BÁO CÁO ĐÁNH GIÁ STAR & LUYỆN LẠI TỪNG CÂU
      ========================================================= -->
          <section id="ivReportView" class="iv-hidden" aria-label="Báo cáo chấm điểm STAR">
            <div class="iv-report-head">
              <div>
                <h1>Báo cáo đánh giá sau phiên</h1>
                <div id="ivReportMeta" class="iv-help iv-mono"></div>
              </div>
              <div class="iv-report-actions">
                <button type="button" id="ivExportMdBtn" class="iv-btn-outline">
                  <i class="bi bi-filetype-md"></i> Tải .md
                </button>
                <button type="button" id="ivExportTxtBtn" class="iv-btn-outline">
                  <i class="bi bi-filetype-txt"></i> Tải .txt
                </button>
                <a href="/page/conversation" class="iv-btn-outline">
                  <i class="bi bi-clock-history"></i> Lịch sử tiến bộ
                </a>
                <button type="button" id="ivNewSessionBtn" class="iv-btn-primary">
                  <i class="bi bi-plus-lg"></i> Phiên mới
                </button>
              </div>
            </div>

            <div class="iv-summary-grid">
              <div class="iv-card iv-score-hero">
                <span class="iv-label">Điểm tổng kết</span>
                <div id="ivReportOverall" class="iv-score-big iv-mono">--/100</div>
                <span id="ivReportModeBadge" class="iv-help"></span>
              </div>

              <div class="iv-card">
                <span class="iv-label">Khung STAR &amp; Độ trôi chảy</span>
                <div id="ivStarBars" class="iv-star-bars"></div>
              </div>

              <div class="iv-card">
                <span class="iv-label">Nhịp nói &amp; Từ đệm lặp</span>
                <div id="ivReportMetricsSummary" class="iv-mono iv-help"></div>
                <div id="ivReportFillerChips" class="iv-filler-list"></div>
                <p id="ivReportStyleNote" class="iv-help"></p>
              </div>
            </div>

            <div class="iv-feedback-grid">
              <div class="iv-card">
                <span class="iv-label">Điểm làm tốt</span>
                <ul id="ivReportStrengths"></ul>
              </div>
              <div class="iv-card">
                <span class="iv-label">Điểm cần sửa ngay</span>
                <ul id="ivReportImprovements"></ul>
              </div>
            </div>

            <div id="ivReportReviews" class="iv-review-list"></div>
          </section>

        </div>
      </main>

      <!-- Modal chụp ảnh CV qua Camera -->
      <div id="cvCameraModal" class="cv-modal-backdrop iv-hidden" role="dialog" aria-modal="true"
        aria-labelledby="cvCameraModalTitle">
        <div class="cv-modal">
          <div class="cv-modal-header">
            <h2 id="cvCameraModalTitle">Chụp ảnh trang CV</h2>
            <button type="button" id="cvCameraCloseBtn" class="cv-modal-close" aria-label="Đóng hộp thoại camera">
              <i class="bi bi-x-lg" aria-hidden="true"></i>
            </button>
          </div>

          <div class="cv-modal-body">
            <p class="cv-camera-hint">
              Đưa trang CV vào trong khung chữ nhật nơi đủ sáng để hệ thống đọc chữ chính xác.
            </p>

            <div id="cvCameraStage" class="cv-camera-stage">
              <video id="cvCameraVideo" class="cv-camera-video" autoplay playsinline muted></video>
              <img id="cvCameraPreview" class="cv-camera-preview iv-hidden" alt="Ảnh CV vừa chụp">
              <div id="cvFrameGuide" class="cv-frame-guide">
                <span class="cv-frame-guide-label">Căn trang CV vừa khung</span>
              </div>
              <canvas id="cvCameraCanvas" class="iv-hidden"></canvas>
            </div>

            <div id="cvCameraFallback" class="cv-camera-fallback iv-hidden">
              <p id="cvCameraFallbackMsg"></p>
              <button type="button" id="cvCameraFallbackPickBtn" class="iv-btn-outline">
                <i class="bi bi-image" aria-hidden="true"></i>
                <span>Chọn ảnh CV từ máy</span>
              </button>
            </div>
          </div>

          <div class="cv-modal-footer">
            <button type="button" id="cvCaptureBtn" class="iv-btn-primary">
              <i class="bi bi-camera" aria-hidden="true"></i>
              <span>Chụp ảnh</span>
            </button>
            <button type="button" id="cvRetakeBtn" class="iv-btn-outline iv-hidden">
              <span>Chụp lại</span>
            </button>
            <button type="button" id="cvUsePhotoBtn" class="iv-btn-primary iv-hidden">
              <span>Dùng ảnh này để phân tích</span>
            </button>
          </div>
        </div>
      </div>

      <!-- Giữ nguyên thứ tự thư viện và script gốc -->
      <script src="https://ajax.googleapis.com/ajax/libs/jquery/3.6.4/jquery.min.js"></script>
      <script src="/js/cv-intake.js"></script>
      <script src="/js/interview-studio.js"></script>
      <script src="/js/main.js"></script>
      <script src="/js/theme-toggle.js"></script>
      <script src="/js/robot-screen-ui.js"></script>
    </body>

    </html>