package vn.websiteRobot.Config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.fasterxml.jackson.databind.ObjectMapper;

@Configuration
public class JacksonConfig {

  @Bean
  public ObjectMapper objectMapper() {
    // ObjectMapper: Đối tượng của Jackson, dùng để chuyển đổi JSON thành Java
    // Object và ngược lại.
    return new ObjectMapper();
  }
}