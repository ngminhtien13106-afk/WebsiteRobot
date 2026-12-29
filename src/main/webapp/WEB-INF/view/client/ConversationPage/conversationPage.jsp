<%@page contentType="text/html" pageEncoding="UTF-8" %>
  <%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
    <%@taglib uri="http://www.springframework.org/tags/form" prefix="form" %>
      <%@ taglib uri="http://java.sun.com/jsp/jstl/fmt" prefix="fmt" %>
        <!DOCTYPE html>
        <html lang="vi">

        <head>
          <meta charset="UTF-8">
          <meta name="viewport" content="width=device-width, initial-scale=1.0">
          <title>Lịch sử &amp; Tiến bộ phỏng vấn — LingoPrep</title>

          <link href="https://cdn.jsdelivr.net/npm/bootstrap@5.3.3/dist/css/bootstrap.min.css" rel="stylesheet">
          <link href="https://cdn.jsdelivr.net/npm/bootstrap-icons@1.11.3/font/bootstrap-icons.min.css"
            rel="stylesheet">
          <link rel="preconnect" href="https://fonts.googleapis.com">
          <link rel="preconnect" href="https://fonts.gstatic.com" crossorigin>
          <link
            href="https://fonts.googleapis.com/css2?family=Be+Vietnam+Pro:wght@400;500;600;700&amp;family=JetBrains+Mono:wght@400;500&amp;family=Noto+Sans+JP:wght@400;500;700&amp;family=Noto+Sans+KR:wght@400;500;700&amp;display=swap"
            rel="stylesheet">

          <link rel="stylesheet" href="/css/landing.css">
          <link rel="stylesheet" href="/css/robot-control.css">
          <link rel="stylesheet" href="/css/microphone.css">

          <meta name="_csrf" content="${_csrf.token}" />
          <meta name="_csrf_header" content="${_csrf.headerName}" />
        </head>

        <body class="lp-page">

          <!-- head -->
          <jsp:include page="../layout/head.jsp" />

          <div class="lp-stage">
            <section class="lp-panel lp-panel--workspace is-active" aria-label="Lịch sử luyện phỏng vấn">
              <div class="lp-container">
                <main class="lp-workspace-fill p-0">
                  <div class="row g-3 align-items-stretch lp-workspace-row">


                    <div class="col-12 col-lg m-0 rm-history-col">
                      <!-- Tiến bộ các phiên chấm điểm STAR (localStorage) -->
                      <section class="rm-card rm-star-history-card">
                        <div class="rm-card-header-bar">
                          <h2 class="h6 fw-semibold mb-0">Tiến bộ các phiên phỏng vấn STAR</h2>
                          <span id="ivHistorySummary" class="font-mono-tabular small text-secondary"></span>
                        </div>
                        <div id="ivHistoryList" class="rm-star-history-grid"></div>
                      </section>

                      <!-- Bảng lịch sử hội thoại MySQL gốc (giữ nguyên thuộc tính) -->
                      <section class="rm-card overflow-hidden section-border rm-history-table-card">
                        <div class="rm-card-header-bar">
                          <h2 class="h6 fw-semibold mb-0">Lịch sử hội thoại đã lưu</h2>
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
                                  <td>
                                    <c:if test="${not empty itemConversation.chatHistory}">
                                      ${itemConversation.chatHistory.get(0).question}
                                    </c:if>
                                    <c:if test="${empty itemConversation.chatHistory}">
                                      Chưa có câu hỏi nào trong phiên này
                                    </c:if>
                                  </td>
                                  <td>
                                    <a href="/page/conversation/view/${itemConversation.id}" class="rm-btn-view">
                                      Mở lại
                                    </a>
                                    <a href="/page/conversation/delete/${itemConversation.id}" class="rm-btn-delete">
                                      Xóa
                                    </a>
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
                            <li class="page-item">
                              <a class="${1 eq currentPage ? 'page-link disabled' : 'page-link'}"
                                href="/page/conversation?page=${currentPage - 1}" aria-label="Trang trước">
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
                            <li class="page-item">
                              <a class="${currentPage >= totalPage ? 'page-link disabled' : 'page-link'}"
                                href="/page/conversation?page=${currentPage + 1}" aria-label="Trang sau">
                                <span aria-hidden="true">&raquo;</span>
                              </a>
                            </li>
                          </ul>
                        </nav>
                      </div>
                    </div>
                  </div>
                </main>
              </div>
            </section>
          </div>

          <footer class="lp-footer">
            <div class="lp-container">
              <div class="lp-footer-inner">
                <div class="lp-footer-brand">
                  <strong>LingoPrep</strong>
                  <span>Luyện phỏng vấn đa ngôn ngữ · vi-VN, en-US, ja-JP, ko-KR</span>
                </div>

                <div class="lp-footer-links">
                  <a href="/?view=home">Trang chủ</a>
                  <a href="/interview">Phòng phỏng vấn</a>
                  <a href="/?view=scoring">Cách chấm điểm</a>
                  <a href="/page/conversation">Lịch sử</a>
                </div>
              </div>
            </div>
          </footer>

          <script src="https://ajax.googleapis.com/ajax/libs/jquery/3.6.4/jquery.min.js"></script>
          <script src="/js/main.js"></script>

          <script src="/js/history-progress.js"></script>

        </body>

        </html>