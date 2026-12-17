package vn.websiteRobot.Domain;

import java.time.LocalDateTime;
import java.util.List;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;

@Entity
public class Conversation {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private long id;
  
  private LocalDateTime createdAt;

  @OneToMany(mappedBy = "conversation")
  private List<ChatHistory> ChatHistory;

  public long getId() {
    return id;
  }

  public void setId(long id) {
    this.id = id;
  }

  public LocalDateTime getCreatedAt() {
    return createdAt;
  }

  public void setCreatedAt(LocalDateTime createdAt) {
    this.createdAt = createdAt;
  }

  public List<ChatHistory> getChatHistory() {
    return ChatHistory;
  }

  public void setChatHistory(List<ChatHistory> chatHistory) {
    ChatHistory = chatHistory;
  }
}
