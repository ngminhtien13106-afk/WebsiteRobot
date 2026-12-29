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




          <main class="container-xl  ">


            <div class="row g-4 align-items-stretch">
              <jsp:include page="../layout/featureLeft.jsp" />
              <div class="col-12 col-lg-9 m-0 ">
                <section class="rm-card overflow-hidden section-border">
                  <div class="d-flex justify-content-between align-items-center px-4 py-3 border-bottom bg-white ">
                    <h2 class="h6 fw-semibold mb-0">Lịch sử cuộc trò chuyện</h2>
                    <span class="font-mono-tabular small text-secondary">Hiển thị 6 / 48 bản ghi</span>
                  </div>

                  <div class="table-responsive">
                    <table id="tblHistoryLogs" class="table table-hover align-middle mb-0">
                      <thead>
                        <tr>
                          <th scope="col" class="ps-4">ID Conversation</th>
                          <th scope="col">Content of the conversation</th>
                          <th scope="col">Action</th>
                        </tr>
                      </thead>
                      <tbody>
                        <!-- Dòng dữ liệu mẫu 1: Hội thoại người dùng -->

                        <c:forEach items="${AllConversations}" var="itemConversation">
                          <tr>
                            <td style="text-align: center;">${itemConversation.id}</td>

                            <td style="flex-wrap: wrap; width: 550px;">
                              <c:if test="${not empty itemConversation.chatHistory}">
                                ${itemConversation.chatHistory.get(0).question}
                              </c:if>

                              <c:if test="${empty itemConversation.chatHistory}">
                                Bạn chưa trò chuyện
                              </c:if>
                            </td>
                            <td>
                              <a href="/page/conversation/view/${itemConversation.id}" class="btn btn-success">
                                View
                              </a>
                              <a href="/page/conversation/delete/${itemConversation.id}" class="btn btn-danger">
                                Delete
                              </a>
                            </td>
                          </tr>
                        </c:forEach>




                      </tbody>
                    </table>
                  </div>


                </section>

                <div class="rm-sidebar-pagination">
                  <nav aria-label="Page navigation example ">
                    <ul class="pagination justify-content-center">
                      <li class="page-item">
                        <a class="${1 eq  currentPage ? 'page-link disabled' : 'page-link'}"
                          href="/page/conversation?page=${currentPage - 1}" aria-label="Previous">
                          <span aria-hidden="true">&laquo;</span>
                          <span class="sr-only">Previous</span>
                        </a>
                      </li>
                      <c:forEach begin="0" end="${totalPage - 1}" varStatus="loop">
                        <!-- <li><a onclick="getCategoryIndex(${loop.index})" href="#">${categoryName}</a></li> -->

                        <li class="page-item"><a
                            class="${(loop.index + 1) eq currentPage ? 'page-link active' : 'page-link'}"
                            href="/page/conversation?page=${loop.index + 1}">${loop.index + 1}</a>
                        </li>
                      </c:forEach>

                      <li class="page-item">
                        <a class="${totalPage eq  currentPage ? 'page-link disabled' : 'page-link'}"
                          href="/page/conversation?page=${currentPage + 1}" aria-label="Next">
                          <span aria-hidden="true">&raquo;</span>
                          <span class="sr-only">Next</span>
                        </a>
                      </li>
                    </ul>
                  </nav>
                </div>
              </div>
            </div>

          </main>


          <script src="https://ajax.googleapis.com/ajax/libs/jquery/3.6.4/jquery.min.js"></script>


          <script src="/js/main.js"></script>

        </body>

        </html>