package vn.websiteRobot.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.NoSuchElementException;

import org.springframework.stereotype.Service;

import vn.websiteRobot.Domain.ChatHistory;
import vn.websiteRobot.Domain.Conversation;
import vn.websiteRobot.Repository.ChatHistoryRepository;
import vn.websiteRobot.Repository.ConversationRepository;

@Service
public class ChatHistoryService {

  private final ChatHistoryRepository chatHistoryRepository;
  private final ConversationRepository conversationRepository;

  public ChatHistoryService(
      ChatHistoryRepository chatHistoryRepository,
      ConversationRepository conversationRepository) {

    this.chatHistoryRepository = chatHistoryRepository;
    this.conversationRepository = conversationRepository;
  }

  public void saveChatHistory(
      Long conversationId,
      String message,
      String answer) {

    Conversation conversation = conversationRepository
        .findById(conversationId)
        .orElseThrow(() -> new NoSuchElementException("Conversation not found"));

    ChatHistory chatHistory = new ChatHistory();

    chatHistory.setConversation(conversation);
    chatHistory.setQuestion(message);
    chatHistory.setAnswer(answer);
    chatHistory.setCreatedAt(LocalDateTime.now());

    chatHistoryRepository.save(chatHistory);
  }

  public List<ChatHistory> getChatHistory(Long id) {
    return this.chatHistoryRepository.findByConversation_IdOrderByCreatedAtAscIdAsc(id);
  }

}
