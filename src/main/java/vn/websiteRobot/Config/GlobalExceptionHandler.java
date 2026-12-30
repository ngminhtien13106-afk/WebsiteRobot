package vn.websiteRobot.Config;

import java.util.Map;
import java.util.NoSuchElementException;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class GlobalExceptionHandler {

  @ExceptionHandler(IllegalArgumentException.class)
  public ResponseEntity<Map<String, Object>> handleIllegalArgument(IllegalArgumentException ex) {
    String message = ex.getMessage() != null ? ex.getMessage() : "Dữ liệu đầu vào không hợp lệ";
    return ResponseEntity.badRequest().body(Map.of(
        "status", "error",
        "message", message));
  }

  @ExceptionHandler(NoSuchElementException.class)
  public ResponseEntity<Map<String, Object>> handleNotFound(NoSuchElementException ex) {
    String message = ex.getMessage() != null ? ex.getMessage() : "Không tìm thấy dữ liệu yêu cầu";
    return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of(
        "status", "error",
        "message", message));
  }

  @ExceptionHandler(ResponseStatusException.class)
  public ResponseEntity<Map<String, Object>> handleResponseStatus(ResponseStatusException ex) {
    String message = ex.getReason() != null ? ex.getReason() : "Yêu cầu không hợp lệ";
    return ResponseEntity.status(ex.getStatusCode()).body(Map.of(
        "status", "error",
        "message", message));
  }

  @ExceptionHandler({
      MissingServletRequestParameterException.class,
      MethodArgumentTypeMismatchException.class,
      HttpMessageNotReadableException.class
  })
  public ResponseEntity<Map<String, Object>> handleBadRequest(Exception ex) {
    return ResponseEntity.badRequest().body(Map.of(
        "status", "error",
        "message", "Tham số yêu cầu không hợp lệ"));
  }

  @ExceptionHandler(RuntimeException.class)
  public ResponseEntity<Map<String, Object>> handleRuntime(RuntimeException ex) {
    String message = ex.getMessage() != null ? ex.getMessage() : "Lỗi xử lý hệ thống";
    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
        "status", "error",
        "message", message));
  }
}
