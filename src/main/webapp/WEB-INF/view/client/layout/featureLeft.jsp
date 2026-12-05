<%@page contentType="text/html" pageEncoding="UTF-8" %>
  <%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
    <%@taglib uri="http://www.springframework.org/tags/form" prefix="form" %>
      <%@ taglib uri="http://java.sun.com/jsp/jstl/fmt" prefix="fmt" %>
        <div class="col-lg-5 d-flex">
          <section class="rm-card p-4 w-100 d-flex flex-column justify-content-between">
            <div>
              <div class="d-flex justify-content-between align-items-center mb-3 pb-2 border-bottom">
                <div>
                  <h2 class="h5 fw-semibold mb-0">Điều khiển di chuyển</h2>
                  <span class="text-secondary small">Chọn hướng hoặc dừng robot</span>
                </div>
              </div>


              <form id="robotMoveForm" action="/robot/move" method="post">
                <!-- Input ẩn lưu mã robot nếu hệ thống quản lý nhiều robot -->
                <input type="hidden" id="txtRobotId" name="robotId" value="ROBOMATE-01">

                <!-- Lưới nút điều hướng D-Pad 3x3 -->
                <div class="dpad-grid my-4">
                  <div></div>

                  <button type="submit" id="btnMoveForward" name="direction" value="FORWARD" class="btn btn-dpad"
                    title="Di chuyển tiến lên">
                    <i class="bi bi-arrow-up fs-4"></i>
                    <span>Tiến lên</span>
                  </button>
                  <div></div>


                  <button type="submit" id="btnTurnLeft" name="direction" value="LEFT" class="btn btn-dpad"
                    title="Xoay / rẽ trái">
                    <i class="bi bi-arrow-left fs-4"></i>
                    <span>Rẽ trái</span>
                  </button>


                  <button type="submit" id="btnStop" name="direction" value="STOP" class="btn btn-dpad btn-dpad-stop"
                    title="Dừng di chuyển hiện tại">
                    <i class="bi bi-stop-circle fs-4"></i>
                    <span>Dừng</span>
                  </button>


                  <button type="submit" id="btnTurnRight" name="direction" value="RIGHT" class="btn btn-dpad"
                    title="Xoay / rẽ phải">
                    <i class="bi bi-arrow-right fs-4"></i>
                    <span>Rẽ phải</span>
                  </button>

                  <div></div>

                  <button type="submit" id="btnMoveBackward" name="direction" value="BACKWARD" class="btn btn-dpad"
                    title="Di chuyển lùi lại">
                    <i class="bi bi-arrow-down fs-4"></i>
                    <span>Lùi lại</span>
                  </button>
                  <div></div>
                </div>

                <!-- Tùy chọn tốc độ di chuyển (Gửi kèm khi bấm nút điều hướng) -->
                <div class="mb-3">
                  <label for="selectSpeed" class="form-label fw-semibold small mb-1">
                    Cấp độ tốc độ (<code>name=&#34;speedLevel&#34;</code>)
                  </label>

                  <select id="selectSpeed" name="speedLevel" class="form-select">
                    <option value="LOW">Chậm (0.4 m/s) — Khu vực hẹp</option>
                    <option value="MEDIUM" selected>Trung bình (0.8 m/s) — Mặc định</option>
                    <option value="HIGH">Nhanh (1.4 m/s) — Hành lang trống</option>
                  </select>
                </div>
              </form>
            </div>


          </section>
        </div>