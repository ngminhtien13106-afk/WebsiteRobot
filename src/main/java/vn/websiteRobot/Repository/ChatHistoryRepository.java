package vn.websiteRobot.Repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import vn.websiteRobot.Domain.ChatHistory;

public interface ChatHistoryRepository
    extends JpaRepository<ChatHistory, Long> {

  List<ChatHistory> findByConversation_IdOrderByCreatedAtAscIdAsc(
      Long conversationId);

}
