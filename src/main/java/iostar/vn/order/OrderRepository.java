package iostar.vn.order;

import iostar.vn.cart.SaleType;
import iostar.vn.shipping.DeliveryMode;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, Long> {

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT o FROM Order o WHERE o.id = :id")
	Optional<Order> findByIdForUpdate(@Param("id") Long id);

	Optional<Order> findByUserIdAndIdempotencyKey(Long userId, String idempotencyKey);

	Optional<Order> findByOrderCode(String orderCode);

	List<Order> findByUserIdOrderByCreatedAtDescIdDesc(Long userId);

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

	// --- Dashboard KPI & Chart Aggregate Queries (DB-side) ---

	@Query("""
			SELECT COALESCE(SUM(o.subtotalVnd), 0)
			FROM Order o
			WHERE o.orderStatus = :completedStatus
			  AND o.completedAt >= :start
			  AND o.completedAt < :endExclusive
			""")
	long sumCompletedNetRevenue(
			@Param("completedStatus") OrderStatus completedStatus,
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive
	);

	@Query("""
			SELECT COALESCE(SUM(oi.lineTotalVnd), 0)
			FROM OrderItem oi
			WHERE oi.order.orderStatus = :completedStatus
			  AND oi.order.completedAt >= :start
			  AND oi.order.completedAt < :endExclusive
			  AND oi.sku.product.category.id = :categoryId
			""")
	long sumCompletedNetRevenueByCategory(
			@Param("completedStatus") OrderStatus completedStatus,
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("categoryId") Long categoryId
	);

	@Query("""
			SELECT COUNT(o.id)
			FROM Order o
			WHERE o.createdAt >= :start
			  AND o.createdAt < :endExclusive
			""")
	long countOrdersCreatedBetween(
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive
	);

	@Query("""
			SELECT COUNT(DISTINCT oi.order.id)
			FROM OrderItem oi
			WHERE oi.order.createdAt >= :start
			  AND oi.order.createdAt < :endExclusive
			  AND oi.sku.product.category.id = :categoryId
			""")
	long countOrdersCreatedBetweenByCategory(
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("categoryId") Long categoryId
	);

	@Query("""
			SELECT COUNT(o.id)
			FROM Order o
			WHERE o.orderStatus = :completedStatus
			  AND o.completedAt >= :start
			  AND o.completedAt < :endExclusive
			""")
	long countOrdersCompletedBetween(
			@Param("completedStatus") OrderStatus completedStatus,
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive
	);

	@Query("""
			SELECT COUNT(DISTINCT oi.order.id)
			FROM OrderItem oi
			WHERE oi.order.orderStatus = :completedStatus
			  AND oi.order.completedAt >= :start
			  AND oi.order.completedAt < :endExclusive
			  AND oi.sku.product.category.id = :categoryId
			""")
	long countOrdersCompletedBetweenByCategory(
			@Param("completedStatus") OrderStatus completedStatus,
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("categoryId") Long categoryId
	);

	@Query("""
			SELECT COUNT(o.id)
			FROM Order o
			WHERE o.orderStatus = :cancelledStatus
			  AND o.createdAt >= :start
			  AND o.createdAt < :endExclusive
			""")
	long countOrdersByStatusCreatedBetween(
			@Param("cancelledStatus") OrderStatus cancelledStatus,
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive
	);

	@Query("""
			SELECT COUNT(DISTINCT oi.order.id)
			FROM OrderItem oi
			WHERE oi.order.orderStatus = :cancelledStatus
			  AND oi.order.createdAt >= :start
			  AND oi.order.createdAt < :endExclusive
			  AND oi.sku.product.category.id = :categoryId
			""")
	long countOrdersByStatusCreatedBetweenByCategory(
			@Param("cancelledStatus") OrderStatus cancelledStatus,
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("categoryId") Long categoryId
	);

	@Query("""
			SELECT COALESCE(SUM(oi.quantity), 0),
			       COALESCE(SUM(oi.quantity * oi.weightGramsSnapshot), 0)
			FROM OrderItem oi
			WHERE oi.saleType = :saleType
			  AND oi.order.orderStatus = :completedStatus
			  AND oi.order.completedAt >= :start
			  AND oi.order.completedAt < :endExclusive
			  AND (:categoryId IS NULL OR oi.sku.product.category.id = :categoryId)
			""")
	List<Object[]> aggregateCompletedItemsBySaleType(
			@Param("saleType") SaleType saleType,
			@Param("completedStatus") OrderStatus completedStatus,
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("categoryId") Long categoryId
	);

	@Query("""
			SELECT COALESCE(SUM(oi.quantity), 0),
			       COALESCE(SUM(oi.quantity * oi.weightGramsSnapshot), 0)
			FROM OrderItem oi
			WHERE oi.order.orderStatus = :failedStatus
			  AND oi.order.stockDeducted = true
			  AND oi.order.shipmentStatus = :deliveryFailedStatus
			  AND oi.order.failedAt >= :start
			  AND oi.order.failedAt < :endExclusive
			  AND (:categoryId IS NULL OR oi.sku.product.category.id = :categoryId)
			""")
	List<Object[]> aggregateDeliveryFailedLoss(
			@Param("failedStatus") OrderStatus failedStatus,
			@Param("deliveryFailedStatus") ShipmentStatus deliveryFailedStatus,
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("categoryId") Long categoryId
	);

	@Query("""
			SELECT YEAR(o.completedAt), MONTH(o.completedAt), DAY(o.completedAt),
			       COALESCE(SUM(o.subtotalVnd), 0)
			FROM Order o
			WHERE o.orderStatus = :completedStatus
			  AND o.completedAt >= :start
			  AND o.completedAt < :endExclusive
			  AND (:provinceName IS NULL OR LOWER(COALESCE(o.provinceName, 'Khác')) = LOWER(:provinceName))
			GROUP BY YEAR(o.completedAt), MONTH(o.completedAt), DAY(o.completedAt)
			ORDER BY YEAR(o.completedAt), MONTH(o.completedAt), DAY(o.completedAt)
			""")
	List<Object[]> sumCompletedRevenueByDay(
			@Param("completedStatus") OrderStatus completedStatus,
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("provinceName") String provinceName
	);

	@Query("""
			SELECT YEAR(oi.order.completedAt), MONTH(oi.order.completedAt), DAY(oi.order.completedAt),
			       COALESCE(SUM(oi.lineTotalVnd), 0)
			FROM OrderItem oi
			WHERE oi.order.orderStatus = :completedStatus
			  AND oi.order.completedAt >= :start
			  AND oi.order.completedAt < :endExclusive
			  AND oi.sku.product.category.id = :categoryId
			  AND (:provinceName IS NULL OR LOWER(COALESCE(oi.order.provinceName, 'Khác')) = LOWER(:provinceName))
			GROUP BY YEAR(oi.order.completedAt), MONTH(oi.order.completedAt), DAY(oi.order.completedAt)
			ORDER BY YEAR(oi.order.completedAt), MONTH(oi.order.completedAt), DAY(oi.order.completedAt)
			""")
	List<Object[]> sumCompletedRevenueByDayAndCategory(
			@Param("completedStatus") OrderStatus completedStatus,
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("categoryId") Long categoryId,
			@Param("provinceName") String provinceName
	);

	@Query("""
			SELECT YEAR(o.completedAt), MONTH(o.completedAt),
			       COALESCE(SUM(o.subtotalVnd), 0)
			FROM Order o
			WHERE o.orderStatus = :completedStatus
			  AND o.completedAt >= :start
			  AND o.completedAt < :endExclusive
			  AND (:provinceName IS NULL OR LOWER(COALESCE(o.provinceName, 'Khác')) = LOWER(:provinceName))
			GROUP BY YEAR(o.completedAt), MONTH(o.completedAt)
			ORDER BY YEAR(o.completedAt), MONTH(o.completedAt)
			""")
	List<Object[]> sumCompletedRevenueByMonth(
			@Param("completedStatus") OrderStatus completedStatus,
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("provinceName") String provinceName
	);

	@Query("""
			SELECT YEAR(oi.order.completedAt), MONTH(oi.order.completedAt),
			       COALESCE(SUM(oi.lineTotalVnd), 0)
			FROM OrderItem oi
			WHERE oi.order.orderStatus = :completedStatus
			  AND oi.order.completedAt >= :start
			  AND oi.order.completedAt < :endExclusive
			  AND oi.sku.product.category.id = :categoryId
			  AND (:provinceName IS NULL OR LOWER(COALESCE(oi.order.provinceName, 'Khác')) = LOWER(:provinceName))
			GROUP BY YEAR(oi.order.completedAt), MONTH(oi.order.completedAt)
			ORDER BY YEAR(oi.order.completedAt), MONTH(oi.order.completedAt)
			""")
	List<Object[]> sumCompletedRevenueByMonthAndCategory(
			@Param("completedStatus") OrderStatus completedStatus,
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("categoryId") Long categoryId,
			@Param("provinceName") String provinceName
	);

	@Query("""
			SELECT YEAR(o.createdAt), MONTH(o.createdAt), DAY(o.createdAt), COUNT(o.id)
			FROM Order o
			WHERE o.createdAt >= :start
			  AND o.createdAt < :endExclusive
			  AND (:provinceName IS NULL OR LOWER(COALESCE(o.provinceName, 'Khác')) = LOWER(:provinceName))
			GROUP BY YEAR(o.createdAt), MONTH(o.createdAt), DAY(o.createdAt)
			ORDER BY YEAR(o.createdAt), MONTH(o.createdAt), DAY(o.createdAt)
			""")
	List<Object[]> countOrdersCreatedByDay(
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("provinceName") String provinceName
	);

	@Query("""
			SELECT YEAR(oi.order.createdAt), MONTH(oi.order.createdAt), DAY(oi.order.createdAt),
			       COUNT(DISTINCT oi.order.id)
			FROM OrderItem oi
			WHERE oi.order.createdAt >= :start
			  AND oi.order.createdAt < :endExclusive
			  AND oi.sku.product.category.id = :categoryId
			  AND (:provinceName IS NULL OR LOWER(COALESCE(oi.order.provinceName, 'Khác')) = LOWER(:provinceName))
			GROUP BY YEAR(oi.order.createdAt), MONTH(oi.order.createdAt), DAY(oi.order.createdAt)
			ORDER BY YEAR(oi.order.createdAt), MONTH(oi.order.createdAt), DAY(oi.order.createdAt)
			""")
	List<Object[]> countOrdersCreatedByDayAndCategory(
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("categoryId") Long categoryId,
			@Param("provinceName") String provinceName
	);

	@Query("""
			SELECT YEAR(o.createdAt), MONTH(o.createdAt), COUNT(o.id)
			FROM Order o
			WHERE o.createdAt >= :start
			  AND o.createdAt < :endExclusive
			  AND (:provinceName IS NULL OR LOWER(COALESCE(o.provinceName, 'Khác')) = LOWER(:provinceName))
			GROUP BY YEAR(o.createdAt), MONTH(o.createdAt)
			ORDER BY YEAR(o.createdAt), MONTH(o.createdAt)
			""")
	List<Object[]> countOrdersCreatedByMonth(
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("provinceName") String provinceName
	);

	@Query("""
			SELECT YEAR(oi.order.createdAt), MONTH(oi.order.createdAt),
			       COUNT(DISTINCT oi.order.id)
			FROM OrderItem oi
			WHERE oi.order.createdAt >= :start
			  AND oi.order.createdAt < :endExclusive
			  AND oi.sku.product.category.id = :categoryId
			  AND (:provinceName IS NULL OR LOWER(COALESCE(oi.order.provinceName, 'Khác')) = LOWER(:provinceName))
			GROUP BY YEAR(oi.order.createdAt), MONTH(oi.order.createdAt)
			ORDER BY YEAR(oi.order.createdAt), MONTH(oi.order.createdAt)
			""")
	List<Object[]> countOrdersCreatedByMonthAndCategory(
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("categoryId") Long categoryId,
			@Param("provinceName") String provinceName
	);

	// --- BI-01 Extended Filter, Lifecycle, Geography & Funnel Aggregate Queries ---

	@Query("""
			SELECT COALESCE(SUM(o.subtotalVnd), 0)
			FROM Order o
			WHERE o.orderStatus = :completedStatus
			  AND o.completedAt >= :start
			  AND o.completedAt < :endExclusive
			  AND (:paymentMethod IS NULL OR o.paymentMethod = :paymentMethod)
			  AND (:deliveryMode IS NULL OR o.deliveryMode = :deliveryMode)
			  AND (:provinceName IS NULL OR LOWER(COALESCE(o.provinceName, 'Khác')) = LOWER(:provinceName))
			""")
	long sumCompletedNetRevenueFiltered(
			@Param("completedStatus") OrderStatus completedStatus,
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("paymentMethod") PaymentMethod paymentMethod,
			@Param("deliveryMode") DeliveryMode deliveryMode,
			@Param("provinceName") String provinceName
	);

	@Query("""
			SELECT COALESCE(SUM(oi.lineTotalVnd), 0)
			FROM OrderItem oi
			WHERE oi.order.orderStatus = :completedStatus
			  AND oi.order.completedAt >= :start
			  AND oi.order.completedAt < :endExclusive
			  AND oi.sku.product.category.id = :categoryId
			  AND (:paymentMethod IS NULL OR oi.order.paymentMethod = :paymentMethod)
			  AND (:deliveryMode IS NULL OR oi.order.deliveryMode = :deliveryMode)
			  AND (:provinceName IS NULL OR LOWER(COALESCE(oi.order.provinceName, 'Khác')) = LOWER(:provinceName))
			""")
	long sumCompletedNetRevenueByCategoryFiltered(
			@Param("completedStatus") OrderStatus completedStatus,
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("categoryId") Long categoryId,
			@Param("paymentMethod") PaymentMethod paymentMethod,
			@Param("deliveryMode") DeliveryMode deliveryMode,
			@Param("provinceName") String provinceName
	);

	@Query("""
			SELECT COUNT(o.id),
			       COALESCE(SUM(CASE WHEN o.orderStatus = :cancelledStatus THEN 1 ELSE 0 END), 0)
			FROM Order o
			WHERE o.createdAt >= :start
			  AND o.createdAt < :endExclusive
			  AND (:paymentMethod IS NULL OR o.paymentMethod = :paymentMethod)
			  AND (:deliveryMode IS NULL OR o.deliveryMode = :deliveryMode)
			  AND (:provinceName IS NULL OR LOWER(COALESCE(o.provinceName, 'Khác')) = LOWER(:provinceName))
			""")
	List<Object[]> countOrdersAndCancelledFiltered(
			@Param("cancelledStatus") OrderStatus cancelledStatus,
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("paymentMethod") PaymentMethod paymentMethod,
			@Param("deliveryMode") DeliveryMode deliveryMode,
			@Param("provinceName") String provinceName
	);

	@Query("""
			SELECT COUNT(DISTINCT oi.order.id),
			       COUNT(DISTINCT CASE WHEN oi.order.orderStatus = :cancelledStatus THEN oi.order.id ELSE NULL END)
			FROM OrderItem oi
			WHERE oi.order.createdAt >= :start
			  AND oi.order.createdAt < :endExclusive
			  AND oi.sku.product.category.id = :categoryId
			  AND (:paymentMethod IS NULL OR oi.order.paymentMethod = :paymentMethod)
			  AND (:deliveryMode IS NULL OR oi.order.deliveryMode = :deliveryMode)
			  AND (:provinceName IS NULL OR LOWER(COALESCE(oi.order.provinceName, 'Khác')) = LOWER(:provinceName))
			""")
	List<Object[]> countOrdersAndCancelledByCategoryFiltered(
			@Param("cancelledStatus") OrderStatus cancelledStatus,
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("categoryId") Long categoryId,
			@Param("paymentMethod") PaymentMethod paymentMethod,
			@Param("deliveryMode") DeliveryMode deliveryMode,
			@Param("provinceName") String provinceName
	);

	@Query("""
			SELECT COUNT(o.id)
			FROM Order o
			WHERE o.orderStatus = :completedStatus
			  AND o.completedAt >= :start
			  AND o.completedAt < :endExclusive
			  AND (:paymentMethod IS NULL OR o.paymentMethod = :paymentMethod)
			  AND (:deliveryMode IS NULL OR o.deliveryMode = :deliveryMode)
			  AND (:provinceName IS NULL OR LOWER(COALESCE(o.provinceName, 'Khác')) = LOWER(:provinceName))
			""")
	long countOrdersCompletedFiltered(
			@Param("completedStatus") OrderStatus completedStatus,
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("paymentMethod") PaymentMethod paymentMethod,
			@Param("deliveryMode") DeliveryMode deliveryMode,
			@Param("provinceName") String provinceName
	);

	@Query("""
			SELECT COUNT(DISTINCT oi.order.id)
			FROM OrderItem oi
			WHERE oi.order.orderStatus = :completedStatus
			  AND oi.order.completedAt >= :start
			  AND oi.order.completedAt < :endExclusive
			  AND oi.sku.product.category.id = :categoryId
			  AND (:paymentMethod IS NULL OR oi.order.paymentMethod = :paymentMethod)
			  AND (:deliveryMode IS NULL OR oi.order.deliveryMode = :deliveryMode)
			  AND (:provinceName IS NULL OR LOWER(COALESCE(oi.order.provinceName, 'Khác')) = LOWER(:provinceName))
			""")
	long countOrdersCompletedByCategoryFiltered(
			@Param("completedStatus") OrderStatus completedStatus,
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("categoryId") Long categoryId,
			@Param("paymentMethod") PaymentMethod paymentMethod,
			@Param("deliveryMode") DeliveryMode deliveryMode,
			@Param("provinceName") String provinceName
	);

	@Query("""
			SELECT o.orderStatus,
			       COUNT(o.id),
			       COALESCE(SUM(CASE WHEN o.orderStatus = :completedStatus THEN o.subtotalVnd ELSE 0 END), 0)
			FROM Order o
			WHERE o.createdAt >= :start
			  AND o.createdAt < :endExclusive
			  AND (:categoryId IS NULL OR EXISTS (
			      SELECT oi.id FROM OrderItem oi
			      WHERE oi.order = o AND oi.sku.product.category.id = :categoryId
			  ))
			GROUP BY o.orderStatus
			""")
	List<Object[]> aggregateOrderLifecycleByStatus(
			@Param("completedStatus") OrderStatus completedStatus,
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("categoryId") Long categoryId
	);

	@Query("""
			SELECT o.paymentMethod,
			       COUNT(o.id),
			       COALESCE(SUM(CASE WHEN o.orderStatus = :completedStatus THEN 1 ELSE 0 END), 0),
			       COALESCE(SUM(CASE WHEN o.orderStatus = :completedStatus THEN o.subtotalVnd ELSE 0 END), 0)
			FROM Order o
			WHERE o.createdAt >= :start
			  AND o.createdAt < :endExclusive
			  AND (:categoryId IS NULL OR EXISTS (
			      SELECT oi.id FROM OrderItem oi
			      WHERE oi.order = o AND oi.sku.product.category.id = :categoryId
			  ))
			GROUP BY o.paymentMethod
			""")
	List<Object[]> aggregateOrderBreakdownByPaymentMethod(
			@Param("completedStatus") OrderStatus completedStatus,
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("categoryId") Long categoryId
	);

	@Query("""
			SELECT o.deliveryMode,
			       COUNT(o.id),
			       COALESCE(SUM(CASE WHEN o.orderStatus = :completedStatus THEN 1 ELSE 0 END), 0),
			       COALESCE(SUM(CASE WHEN o.orderStatus = :completedStatus THEN o.subtotalVnd ELSE 0 END), 0)
			FROM Order o
			WHERE o.createdAt >= :start
			  AND o.createdAt < :endExclusive
			  AND (:categoryId IS NULL OR EXISTS (
			      SELECT oi.id FROM OrderItem oi
			      WHERE oi.order = o AND oi.sku.product.category.id = :categoryId
			  ))
			GROUP BY o.deliveryMode
			""")
	List<Object[]> aggregateOrderBreakdownByDeliveryMode(
			@Param("completedStatus") OrderStatus completedStatus,
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("categoryId") Long categoryId
	);

	@Query("""
			SELECT o.createdAt, o.completedAt
			FROM Order o
			WHERE o.orderStatus = :completedStatus
			  AND o.completedAt IS NOT NULL
			  AND o.completedAt >= :start
			  AND o.completedAt < :endExclusive
			  AND (:categoryId IS NULL OR EXISTS (
			      SELECT oi.id FROM OrderItem oi
			      WHERE oi.order = o AND oi.sku.product.category.id = :categoryId
			  ))
			""")
	List<Object[]> findCompletedOrderTimestamps(
			@Param("completedStatus") OrderStatus completedStatus,
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("categoryId") Long categoryId
	);

	@Query("""
			SELECT COALESCE(o.provinceName, 'Khác'),
			       COUNT(o.id),
			       COALESCE(SUM(CASE WHEN o.orderStatus = :cancelledStatus THEN 1 ELSE 0 END), 0)
			FROM Order o
			WHERE o.createdAt >= :start
			  AND o.createdAt < :endExclusive
			  AND (:categoryId IS NULL OR EXISTS (
			      SELECT oi.id FROM OrderItem oi
			      WHERE oi.order = o AND oi.sku.product.category.id = :categoryId
			  ))
			GROUP BY COALESCE(o.provinceName, 'Khác')
			""")
	List<Object[]> aggregateCreatedAndCancelledByProvince(
			@Param("cancelledStatus") OrderStatus cancelledStatus,
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("categoryId") Long categoryId
	);

	@Query("""
			SELECT COALESCE(o.provinceName, 'Khác'),
			       COUNT(o.id),
			       COALESCE(SUM(o.subtotalVnd), 0)
			FROM Order o
			WHERE o.orderStatus = :completedStatus
			  AND o.completedAt >= :start
			  AND o.completedAt < :endExclusive
			GROUP BY COALESCE(o.provinceName, 'Khác')
			""")
	List<Object[]> aggregateCompletedRevenueByProvince(
			@Param("completedStatus") OrderStatus completedStatus,
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive
	);

	@Query("""
			SELECT COALESCE(oi.order.provinceName, 'Khác'),
			       COUNT(DISTINCT oi.order.id),
			       COALESCE(SUM(oi.lineTotalVnd), 0)
			FROM OrderItem oi
			WHERE oi.order.orderStatus = :completedStatus
			  AND oi.order.completedAt >= :start
			  AND oi.order.completedAt < :endExclusive
			  AND oi.sku.product.category.id = :categoryId
			GROUP BY COALESCE(oi.order.provinceName, 'Khác')
			""")
	List<Object[]> aggregateCompletedRevenueByProvinceAndCategory(
			@Param("completedStatus") OrderStatus completedStatus,
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("categoryId") Long categoryId
	);

	@Query("""
			SELECT COALESCE(o.provinceName, 'Khác'),
			       COUNT(o.id),
			       COALESCE(SUM(CASE WHEN o.orderStatus = :completedStatus THEN 1 ELSE 0 END), 0),
			       COALESCE(SUM(CASE WHEN o.orderStatus = :cancelledStatus THEN 1 ELSE 0 END), 0),
			       COALESCE(SUM(CASE WHEN o.orderStatus = :completedStatus THEN o.subtotalVnd ELSE 0 END), 0)
			FROM Order o
			WHERE o.createdAt >= :start
			  AND o.createdAt < :endExclusive
			  AND (:categoryId IS NULL OR EXISTS (
			      SELECT oi.id FROM OrderItem oi
			      WHERE oi.order = o AND oi.sku.product.category.id = :categoryId
			  ))
			GROUP BY COALESCE(o.provinceName, 'Khác')
			ORDER BY COALESCE(SUM(CASE WHEN o.orderStatus = :completedStatus THEN o.subtotalVnd ELSE 0 END), 0) DESC,
			         COUNT(o.id) DESC
			""")
	List<Object[]> aggregateDemandByProvince(
			@Param("completedStatus") OrderStatus completedStatus,
			@Param("cancelledStatus") OrderStatus cancelledStatus,
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("categoryId") Long categoryId
	);

	@Query("""
			SELECT
				COUNT(o.id),
				COALESCE(SUM(CASE WHEN o.confirmedAt IS NOT NULL
				                   OR o.orderStatus IN :confirmedOrBeyond
				                  THEN 1 ELSE 0 END), 0),
				COALESCE(SUM(CASE WHEN o.shippedAt IS NOT NULL
				                   OR o.orderStatus IN :shippedOrBeyond
				                  THEN 1 ELSE 0 END), 0),
				COALESCE(SUM(CASE WHEN o.orderStatus = :completedStatus THEN 1 ELSE 0 END), 0)
			FROM Order o
			WHERE o.createdAt >= :start
			  AND o.createdAt < :endExclusive
			  AND (:categoryId IS NULL OR EXISTS (
			      SELECT oi.id FROM OrderItem oi
			      WHERE oi.order = o AND oi.sku.product.category.id = :categoryId
			  ))
			""")
	List<Object[]> aggregateOrderFunnelStages(
			@Param("confirmedOrBeyond") Collection<OrderStatus> confirmedOrBeyond,
			@Param("shippedOrBeyond") Collection<OrderStatus> shippedOrBeyond,
			@Param("completedStatus") OrderStatus completedStatus,
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("categoryId") Long categoryId
	);

	@Query("""
			SELECT oi.saleType,
			       COALESCE(SUM(oi.quantity), 0),
			       COALESCE(SUM(oi.lineTotalVnd), 0)
			FROM OrderItem oi
			WHERE oi.order.orderStatus = :completedStatus
			  AND oi.order.completedAt >= :start
			  AND oi.order.completedAt < :endExclusive
			  AND (:categoryId IS NULL OR oi.sku.product.category.id = :categoryId)
			GROUP BY oi.saleType
			""")
	List<Object[]> aggregateCompletedSaleTypeBreakdown(
			@Param("completedStatus") OrderStatus completedStatus,
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("categoryId") Long categoryId
	);

	@Query("SELECT DISTINCT o.provinceName FROM Order o WHERE o.provinceName IS NOT NULL ORDER BY o.provinceName ASC")
	List<String> findDistinctProvinceNames();
}
