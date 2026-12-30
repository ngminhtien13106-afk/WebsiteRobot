package vn.websiteRobot.Service;

import java.time.LocalDateTime;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import vn.websiteRobot.Domain.Conversation;
import vn.websiteRobot.Repository.ConversationRepository;

@Service
public class ConversationService {

  private final ConversationRepository conversationRepository;

  public ConversationService(ConversationRepository conversationRepository) {
    this.conversationRepository = conversationRepository;
  }

  public Page<Conversation> getAllConversation(Pageable pageable) {
    return this.conversationRepository.findAll(pageable);
  }

  public boolean existsById(Long id) {
    return id != null && this.conversationRepository.existsById(id);
  }

  public Long createConversation() {

    Conversation conversation = new Conversation();
    conversation.setCreatedAt(LocalDateTime.now());

    Conversation savedConversation = conversationRepository.save(conversation);

    return savedConversation.getId();
  }

  public void deleteConversation(Long id) {
    this.conversationRepository.deleteById(id);
  }
}
