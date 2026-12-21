package iostar.vn.order;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, Long> {

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT o FROM Order o WHERE o.id = :id")
	Optional<Order> findByIdForUpdate(@Param("id") Long id);

	Optional<Order> findByUserIdAndIdempotencyKey(Long userId, String idempotencyKey);

	Optional<Order> findByOrderCode(String orderCode);

	boolean existsByOrderCode(String orderCode);

	long countByUserIdAndOrderStatusAndPaymentMethod(
			Long userId,
			OrderStatus orderStatus,
			PaymentMethod paymentMethod
	);

	@Query("""
			SELECT COALESCE(SUM(oi.quantity), 0)
			FROM OrderItem oi
			WHERE oi.order.user.id = :userId
			  AND oi.flashSaleCampaign.id = :flashSaleId
			  AND oi.order.orderStatus NOT IN :excludedStatuses
			""")
	int sumFlashSaleQuantityByUserAndCampaignExcludingStatuses(
			@Param("userId") Long userId,
			@Param("flashSaleId") Long flashSaleId,
			@Param("excludedStatuses") Collection<OrderStatus> excludedStatuses
	);
}
