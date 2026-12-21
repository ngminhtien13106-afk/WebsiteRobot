package vn.websiteRobot.Service;

import java.util.List;

import org.springframework.stereotype.Service;

import vn.websiteRobot.Domain.Conversation;
import vn.websiteRobot.Repository.ConversationRepository;

@Service
public class ConversationService {

  private final ConversationRepository conversationRepository;

  public ConversationService(ConversationRepository conversationRepository) {
    this.conversationRepository = conversationRepository;
  }

  public List<Conversation> getAllConversation() {
    return this.conversationRepository.findAll();
  }

  public Long createConversation() {

    Conversation conversation = new Conversation();

    Conversation savedConversation = conversationRepository.save(conversation);

    return savedConversation.getId();
  }

  public void deleteConversation(Long id) {
    this.conversationRepository.deleteById(id);
  }
}
