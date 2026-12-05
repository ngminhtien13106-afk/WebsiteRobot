<%@page contentType="text/html" pageEncoding="UTF-8" %>
  <%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
    <%@taglib uri="http://www.springframework.org/tags/form" prefix="form" %>
      <%@ taglib uri="http://java.sun.com/jsp/jstl/fmt" prefix="fmt" %>
        <nav class="navbar navbar-expand-lg navbar-dark rm-navbar py-2 shadow-sm">
          <div class="container-xl">
            <!-- Thương hiệu & tên Robot -->
            <a class="navbar-brand d-flex align-items-center gap-2 fw-bold" href="RobotControl.html">
              <i class="bi bi-robot fs-4"></i>
              <span>Robot-HT</span>
            </a>

            <!-- Nút menu thu gọn trên màn hình nhỏ (Bootstrap Navbar Toggler) -->
            <button class="navbar-toggler" type="button" data-bs-toggle="collapse" data-bs-target="#mainNavbar"
              aria-controls="mainNavbar" aria-expanded="false" aria-label="Mở menu điều hướng">
              <span class="navbar-toggler-icon"></span>
            </button>

            <div class="collapse navbar-collapse" id="mainNavbar">
              <!-- Liên kết chuyển trang giữa Điều khiển và Lịch sử -->
              <ul class="navbar-nav me-auto ms-lg-4 gap-1">
                <li class="nav-item">
                  <!-- Trang hiện tại: Điều khiển & Trò chuyện -->
                  <a class="nav-link active" aria-current="page" href="RobotControl.html">
                    <i class="bi bi-joystick me-1"></i> Điều khiển &amp; Trò chuyện
                  </a>
                </li>
                <li class="nav-item">
                  <!-- Liên kết sang trang Lịch sử (Trong Spring: /robot/history) -->
                  <a class="nav-link" href="../history/History.html">
                    <i class="bi bi-clock-history me-1"></i> Lịch sử
                  </a>
                </li>
              </ul>

              <!-- Hiển thị trạng thái kết nối & pin từ Spring Model (${robotStatus}) -->
              <div class="d-flex align-items-center gap-3 mt-2 mt-lg-0">
                <span class="status-pill d-inline-flex align-items-center gap-1">
                  <i class="bi bi-circle-fill" style="font-size: 0.5rem;"></i>
                  <span>Đang kết nối</span>
                </span>
                <span class="text-white-50 font-mono-tabular small">
                  <i class="bi bi-battery-charging text-white me-1"></i>Pin: <strong class="text-white">86%</strong>
                </span>
              </div>
            </div>
          </div>
        </nav>