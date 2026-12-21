package iostar.vn.payment;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PaymentTransactionRepository extends JpaRepository<PaymentTransaction, Long> {

	Optional<PaymentTransaction> findByTxnRef(String txnRef);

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
}
