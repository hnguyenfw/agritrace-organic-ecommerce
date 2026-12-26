package iostar.vn.support;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SupportMessageRepository extends JpaRepository<SupportMessage, Long> {

	Optional<SupportMessage> findByConversationIdAndClientMessageId(Long conversationId, String clientMessageId);

	List<SupportMessage> findByConversationIdOrderByIdDesc(Long conversationId, Pageable pageable);

	List<SupportMessage> findByConversationIdAndIdLessThanOrderByIdDesc(Long conversationId, Long beforeId, Pageable pageable);

	List<SupportMessage> findByConversationIdAndIdGreaterThanOrderByIdAsc(Long conversationId, Long afterId, Pageable pageable);

	long countByConversationIdAndIdGreaterThanAndSenderRole(Long conversationId, Long afterId, SupportSenderRole senderRole);

	long countByConversationIdAndSenderRole(Long conversationId, SupportSenderRole senderRole);
}
