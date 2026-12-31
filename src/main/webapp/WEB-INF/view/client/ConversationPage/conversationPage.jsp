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
          <title>LingoPrep OS — Nhật ký phiên</title>

          <link href="https://cdn.jsdelivr.net/npm/bootstrap@5.3.3/dist/css/bootstrap.min.css" rel="stylesheet">
          <link href="https://cdn.jsdelivr.net/npm/bootstrap-icons@1.11.3/font/bootstrap-icons.min.css"
            rel="stylesheet">
          <link rel="preconnect" href="https://fonts.googleapis.com">
          <link rel="preconnect" href="https://fonts.gstatic.com" crossorigin>
          <link
            href="https://fonts.googleapis.com/css2?family=Be+Vietnam+Pro:wght@400;500;600;700&amp;family=JetBrains+Mono:wght@400;500;600&amp;family=Noto+Sans+JP:wght@400;500;700&amp;family=Noto+Sans+KR:wght@400;500;700&amp;display=swap"
            rel="stylesheet">

          <link rel="stylesheet" href="/css/landing.css">
          <link rel="stylesheet" href="/css/robot-control.css">
          <link rel="stylesheet" href="/css/microphone.css">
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

          <div class="lp-stage">
            <section class="lp-panel lp-panel--workspace is-active" aria-label="Nhật ký phiên luyện tập">
              <div class="lp-container">
                <main class="ros-history-shell">
                  <!-- Tiến bộ các phiên chấm điểm STAR (Card Grid) -->
                  <section class="rm-card rm-star-history-card">
                    <div class="rm-card-header-bar">
                      <h2 class="h6 fw-semibold mb-0">Phiên phỏng vấn STAR đã lưu</h2>
                      <span id="ivHistorySummary" class="font-mono-tabular small text-secondary"></span>
                    </div>
                    <div id="ivHistoryList" class="rm-star-history-grid"></div>
                  </section>

                  <!-- Nhật ký hội thoại MySQL gốc (giữ nguyên thuộc tính, thao tác & phân trang) -->
                  <section class="rm-card overflow-hidden section-border rm-history-table-card">
                    <div class="rm-card-header-bar">
                      <h2 class="h6 fw-semibold mb-0">Nhật ký hội thoại đã lưu</h2>
                      <span class="font-mono-tabular small text-secondary">
                        Trang ${currentPage} / ${totalPage > 0 ? totalPage : 1}
                      </span>
                    </div>

                    <div class="table-responsive rm-table-scroll">
                      <table id="tblHistoryLogs" class="table table-hover align-middle mb-0 rm-history-table">
                        <thead>
                          <tr>
                            <th scope="col" class="ps-4">Mã phiên</th>
                            <th scope="col">Nội dung mở đầu</th>
                            <th scope="col">Thao tác</th>
                          </tr>
                        </thead>
                        <tbody>
                          <c:forEach items="${AllConversations}" var="itemConversation">
                            <tr>
                              <td class="ps-4 font-mono-tabular">${itemConversation.id}</td>
                              <td class="rm-history-question-cell">
                                <c:if test="${not empty itemConversation.chatHistory}">
                                  <c:out value="${itemConversation.chatHistory.get(0).question}" />
                                </c:if>
                                <c:if test="${empty itemConversation.chatHistory}">
                                  Chưa có câu hỏi nào trong phiên này
                                </c:if>
                              </td>
                              <td>
                                <a href="/page/conversation/view/${itemConversation.id}" class="rm-btn-view">
                                  Mở lại
                                </a>
                                <form method="post" action="/page/conversation/delete/${itemConversation.id}"
                                  class="d-inline">
                                  <c:if test="${not empty _csrf}">
                                    <input type="hidden" name="${_csrf.parameterName}" value="${_csrf.token}" />
                                  </c:if>
                                  <button type="submit" class="rm-btn-delete">
                                    Xóa
                                  </button>
                                </form>
                              </td>
                            </tr>
                          </c:forEach>
                        </tbody>
                      </table>
                    </div>
                  </section>

                  <div class="rm-sidebar-pagination">
                    <nav aria-label="Phân trang lịch sử hội thoại">
                      <ul class="pagination justify-content-center">
                        <li class="${currentPage <= 1 ? 'page-item disabled' : 'page-item'}">
                          <a class="${currentPage <= 1 ? 'page-link disabled' : 'page-link'}"
                            href="/page/conversation?page=${currentPage > 1 ? currentPage - 1 : 1}"
                            aria-label="Trang trước" aria-disabled="${currentPage <= 1 ? 'true' : 'false'}"
                            tabindex="${currentPage <= 1 ? '-1' : '0'}">
                            <span aria-hidden="true">&laquo;</span>
                          </a>
                        </li>
                        <c:if test="${totalPage > 0}">
                          <c:forEach begin="0" end="${totalPage - 1}" varStatus="loop">
                            <li class="page-item">
                              <a class="${(loop.index + 1) eq currentPage ? 'page-link active' : 'page-link'}"
                                href="/page/conversation?page=${loop.index + 1}">${loop.index + 1}</a>
                            </li>
                          </c:forEach>
                        </c:if>
                        <li class="${currentPage >= totalPage ? 'page-item disabled' : 'page-item'}">
                          <a class="${currentPage >= totalPage ? 'page-link disabled' : 'page-link'}"
                            href="/page/conversation?page=${currentPage < totalPage ? currentPage + 1 : (totalPage > 0 ? totalPage : 1)}"
                            aria-label="Trang sau" aria-disabled="${currentPage >= totalPage ? 'true' : 'false'}"
                            tabindex="${currentPage >= totalPage ? '-1' : '0'}">
                            <span aria-hidden="true">&raquo;</span>
                          </a>
                        </li>
                      </ul>
                    </nav>
                  </div>
                </main>
              </div>
            </section>
          </div>

          <script src="https://ajax.googleapis.com/ajax/libs/jquery/3.6.4/jquery.min.js"></script>
          <script src="/js/main.js"></script>
          <script src="/js/history-progress.js"></script>
          <script src="/js/theme-toggle.js"></script>
          <script src="/js/robot-os-ui.js"></script>
          <script defer src="/js/robot-motion.js"></script>

        </body>

        </html>
