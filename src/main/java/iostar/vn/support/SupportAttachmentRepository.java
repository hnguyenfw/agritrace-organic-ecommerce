package iostar.vn.support;

import org.springframework.data.jpa.repository.JpaRepository;

public interface SupportAttachmentRepository extends JpaRepository<SupportAttachment, Long> {

	boolean existsByConversationIdAndUploaderUserIdAndAttachmentUrl(Long conversationId, Long uploaderUserId, String attachmentUrl);
}
