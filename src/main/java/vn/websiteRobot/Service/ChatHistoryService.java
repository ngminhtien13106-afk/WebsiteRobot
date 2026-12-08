package vn.websiteRobot.Service;

import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.google.genai.Chat;

import vn.websiteRobot.Domain.ChatHistory;
import vn.websiteRobot.Repository.ChatHistoryRepository;

@Service
public class ChatHistoryService {

  @Autowired
  private ChatHistoryRepository chatHistoryRepository;

  public void saveChatHistory(String message, String answer) {
    ChatHistory chatHistory = new ChatHistory();
  
      chatHistory.setAnswer(answer);
      chatHistory.setQuestion(message);
      chatHistoryRepository.save(chatHistory);
    
  }

  public List<ChatHistory> getChatHistory() {
    return this.chatHistoryRepository.findAllByOrderByCreatedAtAsc();
  }

  public void deleteChatHistory() {
    this.chatHistoryRepository.deleteAll();
  }

}
