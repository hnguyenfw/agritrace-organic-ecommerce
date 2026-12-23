package iostar.vn.payment;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PaymentTransactionRepository extends JpaRepository<PaymentTransaction, Long> {

	record PaymentAlertRow(
			Long transactionId,
			String txnRef,
			Long orderId,
			String orderCode,
			long amountVnd,
			PaymentTransactionStatus status,
			int querydrAttempts,
			String note,
			LocalDateTime updatedAt
	) {
	}

	Optional<PaymentTransaction> findByTxnRef(String txnRef);

	@Query("SELECT t FROM PaymentTransaction t JOIN FETCH t.order WHERE t.txnRef = :txnRef")
	Optional<PaymentTransaction> findByTxnRefWithOrder(@Param("txnRef") String txnRef);

	boolean existsByTxnRef(String txnRef);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT t FROM PaymentTransaction t WHERE t.txnRef = :txnRef")
	Optional<PaymentTransaction> findByTxnRefForUpdate(@Param("txnRef") String txnRef);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT t FROM PaymentTransaction t WHERE t.id = :id")
	Optional<PaymentTransaction> findByIdForUpdate(@Param("id") Long id);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
			SELECT t FROM PaymentTransaction t
			WHERE t.order.id = :orderId
			ORDER BY t.createdAt DESC, t.id DESC
			""")
	List<PaymentTransaction> findByOrderIdForUpdateOrderByLatest(@Param("orderId") Long orderId);

	Optional<PaymentTransaction> findTopByOrderIdOrderByCreatedAtDescIdDesc(Long orderId);

	@Query("SELECT t.id FROM PaymentTransaction t WHERE t.status = :status ORDER BY t.createdAt ASC, t.id ASC")
	List<Long> findIdsByStatus(@Param("status") PaymentTransactionStatus status);

	@Query("SELECT t.order.id FROM PaymentTransaction t WHERE t.id = :txnId")
	Optional<Long> findOrderIdById(@Param("txnId") Long txnId);

	@Query("SELECT t.order.id FROM PaymentTransaction t WHERE t.txnRef = :txnRef")
	Optional<Long> findOrderIdByTxnRef(@Param("txnRef") String txnRef);

	List<PaymentTransaction> findByStatusInOrderByUpdatedAtDescIdDesc(Collection<PaymentTransactionStatus> statuses);

	List<PaymentTransaction> findAllByOrderByCreatedAtDescIdDesc();

	@Query("""
			SELECT new iostar.vn.payment.PaymentTransactionRepository$PaymentAlertRow(
				t.id, t.txnRef, o.id, o.orderCode, t.amountVnd, t.status, t.querydrAttempts,
				COALESCE(t.refundReason, t.reconciliationNote), t.updatedAt
			)
			FROM PaymentTransaction t
			JOIN t.order o
			WHERE t.status = :status
			ORDER BY t.updatedAt DESC, t.id DESC
			""")
	List<PaymentAlertRow> findTopAlertRowsByStatus(
			@Param("status") PaymentTransactionStatus status,
			Pageable pageable
	);

	long countByStatus(PaymentTransactionStatus status);
}
