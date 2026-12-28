package vn.websiteRobot.Repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import vn.websiteRobot.Domain.Conversation;

public interface ConversationRepository extends JpaRepository<Conversation, Long> {
  Page<Conversation> findAll(Pageable pageable);
}
