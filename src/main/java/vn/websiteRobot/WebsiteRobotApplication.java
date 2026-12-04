package vn.websiteRobot;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(exclude = org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration.class)
public class WebsiteRobotApplication {

	public static void main(String[] args) {
		SpringApplication.run(WebsiteRobotApplication.class, args);
	}

}
