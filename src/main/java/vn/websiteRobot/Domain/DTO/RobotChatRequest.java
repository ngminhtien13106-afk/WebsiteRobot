package vn.websiteRobot.Domain.DTO;

public class RobotChatRequest {

  private String messageContent;

  private String responseLanguage;

  public String getMessageContent() {
    return messageContent;
  }

  public void setMessageContent(String messageContent) {
    this.messageContent = messageContent;
  }

  public String getResponseLanguage() {
    return responseLanguage;
  }

  public void setResponseLanguage(String responseLanguage) {
    this.responseLanguage = responseLanguage;
  }

  // Getter và Setter
}