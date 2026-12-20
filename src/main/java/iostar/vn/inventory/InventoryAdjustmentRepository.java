package iostar.vn.inventory;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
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
}
