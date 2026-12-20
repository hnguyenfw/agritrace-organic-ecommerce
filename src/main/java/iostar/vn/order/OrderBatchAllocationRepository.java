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
}
