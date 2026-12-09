<%@page contentType="text/html" pageEncoding="UTF-8" %>
  <%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
    <%@taglib uri="http://www.springframework.org/tags/form" prefix="form" %>
      <%@ taglib uri="http://java.sun.com/jsp/jstl/fmt" prefix="fmt" %>

        <div class="col-lg-7 d-flex">
          <section class="rm-card p-4 w-100 d-flex flex-column">
            <!-- Tiêu đề khung trò chuyện -->
            <div class="d-flex flex-wrap justify-content-between align-items-center mb-3 pb-2 border-bottom gap-2">
              <div>
                <h2 class="h5 fw-semibold mb-0">Màn hình nội dung trò chuyện</h2>

              </div>
              <a href="/robot/chat/delete" class="btn btn-sm btn-outline-secondary">
                <i class="bi bi-journal-text me-1"></i>Xoá cuộc trò chuyện
              </a>
            </div>



            <div id="chatDisplayBox" class="chat-display-area d-flex flex-column gap-3 mb-3">

              <c:forEach var="item" items="${chatHistory}">

                <div class="d-flex flex-column align-items-end">
                  <c:if test="${not empty item.question}">
                    <span class="small text-secondary mb-1 font-mono-tabular">Người điều khiển</span>
                    <div class="chat-bubble chat-bubble-user">
                      <p>${item.question}</p>
                    </div>
                  </c:if>
                </div>


                <div class="d-flex flex-column align-items-start">
                  <span class="small text-secondary mb-1 font-mono-tabular">Robot-HT</span>
                  <div class="chat-bubble chat-bubble-robot">
                    <c:if test="${not empty item.answer}">
                      <p class="answerChat">${item.answer}</p>
                    </c:if>

                  </div>

                </div>





              </c:forEach>

            </div>


            <form id="chatInputForm" action="/api/robot/chat" method="post" class="mt-auto">
              <label id="mic-status" for="txtChatMessage" class="form-label fw-semibold small mb-1">
                Nhập nội dung trò chuyện với Robot
              </label>

              <div class="input-group">

                <input type="text" id="chat-message-input" name="messageContent" class="input-chat form-control py-2"
                  placeholder="Nhập câu hỏi hoặc lời nhắn cho Robot-HT" autocomplete="off">
                <!-- Nút Micro -->
                <button type="button" class="mic-button" id="mic-button">
                  <i class="fa-solid fa-microphone"></i>
                </button>
                <button type="submit" id="btnSendChat" name="action"
                  class="btn btn-rm-primary px-4 d-inline-flex align-items-center gap-2">
                  <i class="bi bi-send-fill"></i>

                  <span>Gửi tin nhắn</span>
                </button>

              </div>

              <input type="hidden" name="${_csrf.parameterName}" value="${_csrf.token}" />
            </form>
          </section>
        </div>