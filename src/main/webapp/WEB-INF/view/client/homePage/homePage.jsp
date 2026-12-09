<%@page contentType="text/html" pageEncoding="UTF-8" %>
  <%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
    <%@taglib uri="http://www.springframework.org/tags/form" prefix="form" %>
      <%@ taglib uri="http://java.sun.com/jsp/jstl/fmt" prefix="fmt" %>
        <!DOCTYPE html>
        <html lang="vi">

        <head>
          <meta charset="UTF-8">
          <meta name="viewport" content="width=device-width, initial-scale=1.0">
          <title>Điều khiển Robot &amp; Trò chuyện — RoboMate-01</title>

          <!-- Bootstrap 5.3 CSS (Bắt buộc theo yêu cầu chỉ sử dụng Bootstrap) -->
          <link href="https://cdn.jsdelivr.net/npm/bootstrap@5.3.3/dist/css/bootstrap.min.css" rel="stylesheet">
          <!-- Bootstrap Icons để hiển thị biểu tượng điều hướng, robot và trò chuyện -->
          <link href="https://cdn.jsdelivr.net/npm/bootstrap-icons@1.11.3/font/bootstrap-icons.min.css"
            rel="stylesheet">
          <!-- Google Fonts theo Design System RoboMate-01 -->
          <link
            href="https://fonts.googleapis.com/css2?family=Hanken+Grotesk:wght@400;500;600;700&amp;family=Outfit:wght@500;600;700&amp;family=Reddit+Mono:wght@400;500&amp;display=swap"
            rel="stylesheet">

          <link rel="stylesheet" href="https://cdnjs.cloudflare.com/ajax/libs/font-awesome/6.5.2/css/all.min.css">

          <!-- CSS tùy chỉnh RoboMate-01 -->
          <link rel="stylesheet" href="/css/robot-control.css">
          <link rel="stylesheet" href="/css/microphone.css">
          <meta name="_csrf" content="${_csrf.token}" />
          <meta name="_csrf_header" content="${_csrf.headerName}" />

        </head>

        <body>

          <jsp:include page="../layout/header.jsp" />


          <main class="container-xl py-4 ">
            <div class="d-flex flex-wrap justify-content-between align-items-center mb-3 gap-2">
              <div>
                <h1 class="h4 fw-bold mb-1">Bảng điều khiển vận hành &amp; Giao tiếp</h1>
                <p class="text-secondary small mb-0">Gửi lệnh di chuyển trực tiếp hoặc trò chuyện với trợ lý
                  Robot-HT</p>
              </div>

            </div>

            <div class="row g-4 align-items-stretch">
              <!-- Left -->
              <jsp:include page="../layout/featureLeft.jsp" />

              <!-- Right -->
              <jsp:include page="../layout/featureRight.jsp" />



            </div>
          </main>


          <script src="/js/voice.js"></script>
          <script src="/js/chatRobot-control.js"></script>
        </body>

        </html>