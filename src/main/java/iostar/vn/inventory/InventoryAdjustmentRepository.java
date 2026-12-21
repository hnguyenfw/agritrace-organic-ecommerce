package iostar.vn.inventory;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface InventoryAdjustmentRepository extends JpaRepository<InventoryAdjustment, Long> {

	List<InventoryAdjustment> findByBatchIdOrderByCreatedAtDescIdDesc(Long batchId);

	List<InventoryAdjustment> findByReasonAndCreatedAtBetweenOrderByCreatedAtDesc(
			AdjustmentReason reason,
			LocalDateTime from,
			LocalDateTime to
	);

	boolean existsByVoucherCode(String voucherCode);

	List<InventoryAdjustment> findAllByOrderByCreatedAtDescIdDesc();

	@Query("""
			SELECT COALESCE(SUM(-ia.deltaQty), 0),
			       COALESCE(SUM((-ia.deltaQty) * ia.batch.sku.weightGrams), 0)
			FROM InventoryAdjustment ia
			WHERE ia.reason IN :reasons
			  AND ia.deltaQty < 0
			  AND ia.createdAt >= :start
			  AND ia.createdAt < :endExclusive
			  AND (:categoryId IS NULL OR ia.batch.sku.product.category.id = :categoryId)
			""")
	List<Object[]> aggregateNegativeLossByReasons(
			@Param("reasons") Collection<AdjustmentReason> reasons,
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("categoryId") Long categoryId
	);
}
