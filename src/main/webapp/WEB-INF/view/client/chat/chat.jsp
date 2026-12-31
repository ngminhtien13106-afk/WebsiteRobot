<%@page contentType="text/html" pageEncoding="UTF-8" %>
  <%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
    <%@taglib uri="http://www.springframework.org/tags/form" prefix="form" %>
      <%@ taglib uri="http://java.sun.com/jsp/jstl/fmt" prefix="fmt" %>
        <!DOCTYPE html>
        <html lang="vi">

        <head>
          <meta charset="UTF-8">
          <meta name="viewport" content="width=device-width, initial-scale=1.0">
          <script src="/js/theme-init.js"></script>
          <title>LingoPrep — Luyện phỏng vấn đa ngôn ngữ bằng giọng nói</title>

          <link href="https://cdn.jsdelivr.net/npm/bootstrap@5.3.3/dist/css/bootstrap.min.css" rel="stylesheet">
          <link href="https://cdn.jsdelivr.net/npm/bootstrap-icons@1.11.3/font/bootstrap-icons.min.css"
            rel="stylesheet">
          <link rel="preconnect" href="https://fonts.googleapis.com">
          <link rel="preconnect" href="https://fonts.gstatic.com" crossorigin>
          <link
            href="https://fonts.googleapis.com/css2?family=Be+Vietnam+Pro:wght@400;500;600;700&amp;family=JetBrains+Mono:wght@400;500&amp;family=Noto+Sans+JP:wght@400;500;700&amp;family=Noto+Sans+KR:wght@400;500;700&amp;display=swap"
            rel="stylesheet">
          <link rel="stylesheet" href="https://cdnjs.cloudflare.com/ajax/libs/font-awesome/6.5.2/css/all.min.css">

          <link rel="stylesheet" href="/css/interview-studio.css">
          <link rel="stylesheet" href="/css/landing.css">
          <link rel="stylesheet" href="/css/robot-control.css">
          <link rel="stylesheet" href="/css/microphone.css">
          <link rel="stylesheet" href="/css/volume.css">
          <link rel="stylesheet" href="/css/theme-mode.css">
          <link rel="stylesheet" href="/css/robot-screen.css">


          <c:if test="${not empty _csrf}">
            <meta name="_csrf" content="${_csrf.token}" />
            <meta name="_csrf_header" content="${_csrf.headerName}" />
          </c:if>
        </head>

        <body class="lp-page">

          <!-- head -->
          <jsp:include page="../layout/head.jsp" />

          <div class="lp-stage">
            <section class="lp-panel lp-panel--workspace is-active" aria-label="Phòng trò chuyện">
              <div class="lp-container">
                <main class="lp-workspace-fill p-0">
                  <div class="row g-3 align-items-stretch lp-workspace-row">
                    <jsp:include page="../layout/featureLeft.jsp" />

                    <!-- Right -->
                    <jsp:include page="../layout/featureRight.jsp" />

                    <input type="hidden" id="currentConversationId" value="${conversationId}">
                  </div>
                </main>
              </div>
            </section>
          </div>



          <!-- Giữ nguyên thứ tự thư viện và script gốc -->
          <script src="https://ajax.googleapis.com/ajax/libs/jquery/3.6.4/jquery.min.js"></script>
          <script src="/js/interview-studio.js"></script>
          <script src="/js/voice.js"></script>
          <script src="/js/chatRobot-control.js"></script>
          <script src="/js/main.js"></script>
          <script src="/js/theme-toggle.js"></script>
          <script src="/js/robot-screen-ui.js"></script>


        </body>

        </html>