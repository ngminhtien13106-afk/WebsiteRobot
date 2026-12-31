<%@page contentType="text/html" pageEncoding="UTF-8" %>
  <%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>

    <div class="ros-chat-main-col">
      <section class="rm-chat-card" aria-label="Khung hội thoại AI">

        <!-- Compact Robot Console Header -->
        <div class="chat-header">
          <div class="ros-chat-header-left">
            <button type="button" id="rosChatDrawerBtn" class="ros-drawer-toggle-btn"
              aria-expanded="false" aria-controls="rosChatLayout" title="Mở bảng ngôn ngữ & giọng nói">
              <i class="bi bi-sliders" aria-hidden="true"></i>
            </button>
            <div class="ros-ai-engine-pill ros-mono">
              <span class="online-dot"></span>
              <span>qwen3:1.7b + RAG</span>
            </div>
          </div>

          <div class="ros-chat-header-actions">
            <button type="button" id="btnWebSearchToggle" class="web-search-toggle"
              role="switch" aria-checked="false"
              title="Bật để tìm kiếm dữ liệu web thời gian thực cho câu trả lời">
              <i class="bi bi-globe2" aria-hidden="true"></i>
              <span class="web-search-toggle-label">Tìm kiếm web</span>
              <span class="web-search-switch-track" aria-hidden="true">
                <span class="web-search-switch-thumb"></span>
              </span>
            </button>

            <button type="button" id="btnNewConver" class="btn-new-chat">
              <i class="bi bi-plus-lg"></i>
              <span>Cuộc trò chuyện mới</span>
            </button>
          </div>
        </div>

        <!-- Scrollable Message Area -->
        <div class="chat-scroll-shell">
          <div id="chatDisplayBox" class="chat-display-area">

            <div class="chat-welcome" id="chatWelcome">
              <div class="welcome-avatar">
                <i class="bi bi-soundwave"></i>
              </div>
              <h3>Bắt đầu trò chuyện cùng LingoPrep</h3>
              <p>
                Chọn ngôn ngữ ở cột trái, bật Tìm kiếm web khi cần thông tin mới hoặc bấm nút Micro bên dưới để nói trực tiếp.
              </p>
              <span class="welcome-hint">
                Hỗ trợ Tiếng Việt, English, 日本語 và 한국어.
              </span>
            </div>

            <c:forEach var="item" items="${chatHistory}">
              <c:if test="${not empty item.question}">
                <div class="message-row user-row">
                  <div class="message-content">
                    <span class="message-name">Bạn</span>
                    <div class="chat-bubble chat-bubble-user">
                      <p><c:out value="${item.question}" /></p>
                    </div>
                  </div>
                  <div class="user-avatar">
                    <i class="bi bi-person-fill"></i>
                  </div>
                </div>
              </c:if>

              <c:if test="${not empty item.answer}">
                <div class="message-row robot-row">
                  <div class="robot-message-avatar">
                    <i class="bi bi-soundwave"></i>
                  </div>
                  <div class="message-content">
                    <span class="message-name">LingoPrep</span>
                    <div class="chat-bubble chat-bubble-robot">
                      <p class="answerChat"><c:out value="${item.answer}" /></p>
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

        <!-- Fixed Bottom Touch Composer -->
        <div class="chat-composer-wrapper">
          <form id="chatInputForm" action="/api/robot/chat" method="post">
            <div class="composer-toolbar">
              <label id="mic-status" for="chat-message-input" class="composer-label">
                Tin nhắn của bạn
              </label>
            </div>

            <div class="chat-composer">
              <button type="button" class="mic-button" id="mic-button" title="Ghi âm giọng nói">
                <i class="fa-solid fa-microphone"></i>
              </button>

              <input type="text" id="chat-message-input" name="messageContent" class="chat-input"
                placeholder="Nhập câu hỏi hoặc bấm Micro để nói..." autocomplete="off">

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
