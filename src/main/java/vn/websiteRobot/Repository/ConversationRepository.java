package vn.websiteRobot.Repository;

import org.springframework.data.jpa.repository.JpaRepository;



import vn.websiteRobot.Domain.Conversation;


public interface ConversationRepository extends JpaRepository <Conversation , Long> {

}
