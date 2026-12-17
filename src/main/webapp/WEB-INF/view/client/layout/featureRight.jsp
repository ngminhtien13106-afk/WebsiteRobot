<%@page contentType="text/html" pageEncoding="UTF-8" %>
  <%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>

    <div class="col-12 col-lg-9 m-0">
      <section class="rm-chat-card">

        <!-- Chat Header -->
        <div class="chat-header">
          <div class="d-flex align-items-center gap-3">
            <div class="robot-avatar">
              <i class="bi bi-robot"></i>
            </div>

            <div>
              <h2 class="chat-title mb-0">RoboMate</h2>
              <div class="chat-subtitle">
                <span class="online-dot"></span>
                AI Language Assistant
              </div>
            </div>
          </div>

          <button type="button" id="btnNewConver" class="btn-new-chat">
            <i class="bi bi-plus-lg"></i>
            <span>Cuộc trò chuyện mới</span>
          </button>
        </div>

        <!-- Chat Display -->
        <div id="chatDisplayBox" class="chat-display-area">

          <c:if test="${not empty chatHistory}">
            <div class="chat-welcome" id="chatWelcome">
              <div class="welcome-avatar">
                <i class="bi bi-robot"></i>
              </div>

              <h3>Xin chào! Tôi là RoboMate 👋</h3>

              <p>
                Tôi có thể giúp bạn luyện tập tiếng Việt,
                English, 日本語 và 한국어.
              </p>

              <span class="welcome-hint">
                Hãy bắt đầu bằng một câu hỏi bất kỳ nhé!
              </span>
            </div>
          </c:if>

          <c:forEach var="item" items="${chatHistory}">

            <!-- User Message -->
            <c:if test="${not empty item.question}">
              <div class="message-row user-row">
                <div class="message-content">
                  <span class="message-name">Bạn</span>

                  <div class="chat-bubble chat-bubble-user">
                    <p>${item.question}</p>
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
                  <i class="bi bi-robot"></i>
                </div>

                <div class="message-content">
                  <span class="message-name">RoboMate</span>

                  <div class="chat-bubble chat-bubble-robot">
                    <p class="answerChat">${item.answer}</p>
                  </div>
                </div>
              </div>
            </c:if>

          </c:forEach>

        </div>

        <!-- Chat Composer -->
        <div class="chat-composer-wrapper">

          <form id="chatInputForm" action="/api/robot/chat" method="post">

            <label id="mic-status" for="chat-message-input" class="composer-label">
              Tin nhắn của bạn
            </label>

            <div class="chat-composer">

              <input type="text" id="chat-message-input" name="messageContent" class="chat-input"
                placeholder="Nhập tin nhắn cho RoboMate..." autocomplete="off">

              <button type="button" class="mic-button" id="mic-button" title="Nhận diện giọng nói">
                <i class="fa-solid fa-microphone"></i>
              </button>

              <button type="submit" id="btnSendChat" class="btn-send-chat">

                <i class="bi bi-send-fill"></i>
                <span>Gửi</span>
              </button>

            </div>

            <input type="hidden" name="${_csrf.parameterName}" value="${_csrf.token}" />



          </form>

        </div>

      </section>
    </div>