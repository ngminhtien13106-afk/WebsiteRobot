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
          <title>LingoPrep OS — Màn hình chờ Robot</title>

          <link href="https://cdn.jsdelivr.net/npm/bootstrap@5.3.3/dist/css/bootstrap.min.css" rel="stylesheet">
          <link href="https://cdn.jsdelivr.net/npm/bootstrap-icons@1.11.3/font/bootstrap-icons.min.css"
            rel="stylesheet">
          <link rel="preconnect" href="https://fonts.googleapis.com">
          <link rel="preconnect" href="https://fonts.gstatic.com" crossorigin>
          <link
            href="https://fonts.googleapis.com/css2?family=Be+Vietnam+Pro:wght@400;500;600;700&amp;family=JetBrains+Mono:wght@400;500;600&amp;family=Noto+Sans+JP:wght@400;500;700&amp;family=Noto+Sans+KR:wght@400;500;700&amp;display=swap"
            rel="stylesheet">

          <link rel="stylesheet" href="/css/landing.css">
          <link rel="stylesheet" href="/css/pet-companion.css">
          <link rel="stylesheet" href="/css/theme-mode.css">
          <link rel="stylesheet" href="/css/robot-os-shell.css">
          <link rel="stylesheet" href="/css/robot-os-pages.css">
          <link rel="stylesheet" href="/css/robot-motion.css">

          <c:if test="${not empty _csrf}">
            <meta name="_csrf" content="${_csrf.token}" />
            <meta name="_csrf_header" content="${_csrf.headerName}" />
          </c:if>
        </head>

        <body class="lp-page ros-shell-body">

          <jsp:include page="../layout/head.jsp" />

          <main class="lp-stage">
            <jsp:include page="../homePage/homePage.jsp" />
          </main>

          <div id="lpPetCompanionRoot"></div>

          <script src="https://ajax.googleapis.com/ajax/libs/jquery/3.6.4/jquery.min.js"></script>
          <script src="/js/main.js"></script>
          <script src="/js/pet-companion.js"></script>
          <script src="/js/theme-toggle.js"></script>
          <script src="/js/robot-os-ui.js"></script>
          <script defer src="/js/robot-motion.js"></script>

        </body>

        </html>
