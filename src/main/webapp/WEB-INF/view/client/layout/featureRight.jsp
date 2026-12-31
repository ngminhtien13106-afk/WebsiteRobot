<%@page contentType="text/html" pageEncoding="UTF-8" %>
  <%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>

    <div class="col-12 col-lg-9 m-0">
      <section class="rm-chat-card">

        <!-- Chat Header -->
        <div class="chat-header">
          <div class="d-flex align-items-center gap-3">
            <div class="rs-chat-visor-bezel" aria-hidden="true">
              <div id="chatRobotVisor" class="rs-mini-visor" data-state="ready">
                <svg class="rs-mini-visor-svg" viewBox="0 0 112 56" fill="none" xmlns="http://www.w3.org/2000/svg">
                  <g class="rs-eyes-group">
                    <g class="rs-eye-wrap">
                      <rect class="rs-eye-capsule" x="26" y="11" width="15" height="19" rx="6.5" />
                      <circle class="rs-eye-glint" cx="31.5" cy="16" r="1.6" />
                      <path class="rs-eye-happy" d="M25 24 C29 14, 38 14, 42 24" stroke-width="4" stroke-linecap="round" />
                      <rect class="rs-eye-focus" x="25" y="17" width="17" height="7" rx="3.5" />
                    </g>
                    <g class="rs-eye-wrap">
                      <rect class="rs-eye-capsule" x="71" y="11" width="15" height="19" rx="6.5" />
                      <circle class="rs-eye-glint" cx="76.5" cy="16" r="1.6" />
                      <path class="rs-eye-happy" d="M70 24 C74 14, 83 14, 87 24" stroke-width="4" stroke-linecap="round" />
                      <rect class="rs-eye-focus" x="70" y="17" width="17" height="7" rx="3.5" />
                    </g>
                  </g>

                  <!-- Ready -->
                  <line class="rs-mouth-idle" x1="44" y1="43" x2="68" y2="43" stroke-width="2" stroke-linecap="round" />

                  <!-- Speaking (5-bar equalizer) -->
                  <g class="rs-eq-group">
                    <rect class="rs-eq-bar" x="40" y="40" width="3" height="6" rx="1.5" />
                    <rect class="rs-eq-bar" x="47" y="38" width="3" height="10" rx="1.5" />
                    <rect class="rs-eq-bar" x="54.5" y="36" width="3" height="14" rx="1.5" />
                    <rect class="rs-eq-bar" x="62" y="38" width="3" height="10" rx="1.5" />
                    <rect class="rs-eq-bar" x="69" y="40" width="3" height="6" rx="1.5" />
                  </g>

                  <!-- Listening -->
                  <g class="rs-listen-group">
                    <rect class="rs-listen-bar" x="44" y="40" width="3" height="6" rx="1.5" />
                    <rect class="rs-listen-bar" x="54.5" y="37" width="3" height="12" rx="1.5" />
                    <rect class="rs-listen-bar" x="65" y="40" width="3" height="6" rx="1.5" />
                  </g>

                  <!-- Analyzing -->
                  <g class="rs-think-group">
                    <circle class="rs-think-dot" cx="46" cy="43" r="2.3" />
                    <circle class="rs-think-dot" cx="56" cy="43" r="2.3" />
                    <circle class="rs-think-dot" cx="66" cy="43" r="2.3" />
                  </g>
                </svg>
              </div>
            </div>

            <div>
              <h2 class="chat-title mb-0">Trò chuyện cùng LingoPrep</h2>
              <div class="chat-subtitle">
                <span class="online-dot"></span>
                <span id="chatVisorStatusText">Trò chuyện tự do đa ngôn ngữ, tự động tra cứu kho tri thức khi cần</span>
              </div>
            </div>
          </div>

          <div class="rs-chat-header-actions">
            <button type="button" id="chatRobotFocusBtn" class="rs-chat-focus-btn" aria-pressed="false"
              title="Bật chế độ màn hình Robot toàn màn hình">
              <i class="bi bi-display" aria-hidden="true"></i>
              <span>Màn hình Robot</span>
            </button>
            <button type="button" id="btnNewConver" class="btn-new-chat">
              <i class="bi bi-plus-lg"></i>
              <span>Cuộc trò chuyện mới</span>
            </button>
          </div>
        </div>

        <!-- Chat Display (Scrollable Conversation Area) -->
        <div class="chat-scroll-shell">
          <div id="chatDisplayBox" class="chat-display-area">

            <div class="chat-welcome" id="chatWelcome">
              <div class="welcome-avatar">
                <i class="bi bi-soundwave"></i>
              </div>

              <h3>Bắt đầu trò chuyện cùng LingoPrep</h3>

              <p>
                Chọn ngôn ngữ ở cột trái, đặt bất kỳ câu hỏi nào hoặc bấm micro để trò chuyện trực tiếp
                bằng Tiếng Việt, English, 日本語 hoặc 한국어.
              </p>

              <span class="welcome-hint">
                Nhập câu hỏi hoặc bấm micro bên dưới để bắt đầu ngay.
              </span>
            </div>

            <c:forEach var="item" items="${chatHistory}">

              <!-- User Message -->
              <c:if test="${not empty item.question}">
                <div class="message-row user-row">
                  <div class="message-content">
                    <span class="message-name">Bạn</span>

                    <div class="chat-bubble chat-bubble-user">
                      <p>
                        <c:out value="${item.question}" />
                      </p>
                    </div>
                  </div>

                  <div class="user-avatar">
                    <i class="bi bi-person-fill"></i>
                  </div>
                </div>
              </c:if>

              <!-- Robot Message -->
              <c:if test="${not empty item.answer}">
                <div class="message-row robot-row">

                  <div class="robot-message-avatar">
                    <i class="bi bi-soundwave"></i>
                  </div>

                  <div class="message-content">
                    <span class="message-name">LingoPrep</span>

                    <div class="chat-bubble chat-bubble-robot">
                      <p class="answerChat">
                        <c:out value="${item.answer}" />
                      </p>
                    </div>
                  </div>
                </div>
              </c:if>

            </c:forEach>

          </div>

          <button type="button" id="btnScrollBottom" class="chat-scroll-bottom-btn"
            aria-label="Cuộn xuống tin nhắn mới nhất" title="Cuộn xuống mới nhất">
            <i class="bi bi-arrow-down"></i>
          </button>
        </div>

        <!-- Chat Composer -->
        <div class="chat-composer-wrapper">

          <form id="chatInputForm" action="/api/robot/chat" method="post">

            <div class="composer-toolbar">
              <label id="mic-status" for="chat-message-input" class="composer-label">
                Tin nhắn của bạn
              </label>

              <button type="button" id="btnWebSearchToggle" class="web-search-toggle"
                role="switch" aria-checked="false"
                title="Bật để tìm kiếm dữ liệu web thời gian thực cho câu trả lời">
                <i class="bi bi-globe2" aria-hidden="true"></i>
                <span class="web-search-toggle-label">Tìm kiếm web</span>
                <span class="web-search-switch-track" aria-hidden="true">
                  <span class="web-search-switch-thumb"></span>
                </span>
              </button>
            </div>

            <div class="chat-composer">

              <input type="text" id="chat-message-input" name="messageContent" class="chat-input"
                placeholder="Nhập câu hỏi hoặc bấm micro để trò chuyện..." autocomplete="off">

              <button type="button" class="mic-button" id="mic-button" title="Ghi âm giọng nói">
                <i class="fa-solid fa-microphone"></i>
              </button>

              <button type="submit" id="btnSendChat" class="btn-send-chat">
                <i class="bi bi-send-fill"></i>
                <span>Gửi</span>
              </button>

            </div>

            <c:if test="${not empty _csrf}">
              <input type="hidden" name="${_csrf.parameterName}" value="${_csrf.token}" />
            </c:if>

          </form>

        </div>

      </section>
    </div>