package iostar.vn.order;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface OrderBatchAllocationRepository extends JpaRepository<OrderBatchAllocation, Long> {

	List<OrderBatchAllocation> findByOrderItemIdOrderByIdAsc(Long orderItemId);

	@Query("""
			SELECT a FROM OrderBatchAllocation a
			JOIN FETCH a.batch b
			JOIN FETCH a.orderItem oi
			WHERE oi.order.id = :orderId
			ORDER BY oi.id ASC, a.id ASC
			""")
	List<OrderBatchAllocation> findByOrderIdWithDetails(@Param("orderId") Long orderId);

	List<OrderBatchAllocation> findByBatchIdAndStatus(Long batchId, AllocationStatus status);

	@Query("""
			SELECT DISTINCT a.batch.id
			FROM OrderBatchAllocation a
			WHERE a.orderItem.order.id = :orderId
			ORDER BY a.batch.id ASC
			""")
	List<Long> findDistinctBatchIdsByOrderId(@Param("orderId") Long orderId);

	@Query("""
			SELECT DISTINCT oi.flashSaleCampaign.id
			FROM OrderItem oi
			WHERE oi.order.id = :orderId
			  AND oi.flashSaleCampaign IS NOT NULL
			ORDER BY oi.flashSaleCampaign.id ASC
			""")
	List<Long> findDistinctFlashSaleCampaignIdsByOrderId(@Param("orderId") Long orderId);

	record AllocationRef(Long allocationId, Long orderId, Long skuId, Long batchId) {
	}

	@Query("""
			SELECT new iostar.vn.order.OrderBatchAllocationRepository$AllocationRef(
				a.id, oi.order.id, oi.sku.id, a.batch.id
			)
			FROM OrderBatchAllocation a
			JOIN a.orderItem oi
			WHERE a.id = :allocationId
			""")
	java.util.Optional<AllocationRef> findRefById(@Param("allocationId") Long allocationId);
}
