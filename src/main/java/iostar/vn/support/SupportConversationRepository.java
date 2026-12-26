package iostar.vn.support;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface SupportConversationRepository extends JpaRepository<SupportConversation, Long> {

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT c FROM SupportConversation c WHERE c.id = :id")
	Optional<SupportConversation> findByIdForUpdate(@Param("id") Long id);

	Optional<SupportConversation> findByCustomerIdAndActiveContextKey(Long customerId, String activeContextKey);

	boolean existsByIdAndCustomerId(Long id, Long customerId);

	Page<SupportConversation> findByCustomerIdOrderByLastMessageAtDescIdDesc(Long customerId, Pageable pageable);

	@Query(
			value = """
					SELECT c FROM SupportConversation c
					LEFT JOIN c.customer cust
					LEFT JOIN c.order ord
					LEFT JOIN c.batch bat
					WHERE (:status IS NULL OR c.status = :status)
					  AND (:issueCategory IS NULL OR c.issueCategory = :issueCategory)
					  AND (
					      :keyword IS NULL OR :keyword = '' OR
					      LOWER(c.conversationCode) LIKE LOWER(CONCAT('%', :keyword, '%')) OR
					      LOWER(cust.fullName) LIKE LOWER(CONCAT('%', :keyword, '%')) OR
					      LOWER(cust.email) LIKE LOWER(CONCAT('%', :keyword, '%')) OR
					      (ord IS NOT NULL AND LOWER(ord.orderCode) LIKE LOWER(CONCAT('%', :keyword, '%'))) OR
					      (bat IS NOT NULL AND LOWER(bat.batchCode) LIKE LOWER(CONCAT('%', :keyword, '%')))
					  )
					ORDER BY c.lastMessageAt DESC, c.id DESC
					""",
			countQuery = """
					SELECT COUNT(c.id) FROM SupportConversation c
					LEFT JOIN c.customer cust
					LEFT JOIN c.order ord
					LEFT JOIN c.batch bat
					WHERE (:status IS NULL OR c.status = :status)
					  AND (:issueCategory IS NULL OR c.issueCategory = :issueCategory)
					  AND (
					      :keyword IS NULL OR :keyword = '' OR
					      LOWER(c.conversationCode) LIKE LOWER(CONCAT('%', :keyword, '%')) OR
					      LOWER(cust.fullName) LIKE LOWER(CONCAT('%', :keyword, '%')) OR
					      LOWER(cust.email) LIKE LOWER(CONCAT('%', :keyword, '%')) OR
					      (ord IS NOT NULL AND LOWER(ord.orderCode) LIKE LOWER(CONCAT('%', :keyword, '%'))) OR
					      (bat IS NOT NULL AND LOWER(bat.batchCode) LIKE LOWER(CONCAT('%', :keyword, '%')))
					  )
					"""
	)
	Page<SupportConversation> searchAdminInbox(
			@Param("status") SupportConversationStatus status,
			@Param("issueCategory") SupportIssueCategory issueCategory,
			@Param("keyword") String keyword,
			Pageable pageable
	);

	@Query("SELECT COALESCE(SUM(c.adminUnreadCount), 0) FROM SupportConversation c")
	long sumAdminUnreadCount();

	@Query("SELECT COALESCE(SUM(c.customerUnreadCount), 0) FROM SupportConversation c WHERE c.customer.id = :customerId")
	long sumCustomerUnreadCountByCustomerId(@Param("customerId") Long customerId);
}
