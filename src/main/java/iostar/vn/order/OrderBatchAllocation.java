package iostar.vn.order;

import iostar.vn.inventory.ProductBatch;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(
		name = "order_batch_allocations",
		indexes = {
				@Index(name = "idx_oba_order_item", columnList = "order_item_id"),
				@Index(name = "idx_oba_batch_status", columnList = "batch_id, status")
		}
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OrderBatchAllocation {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "order_item_id", nullable = false)
	private OrderItem orderItem;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "batch_id", nullable = false)
	private ProductBatch batch;

	@Column(name = "batch_code_snapshot", nullable = false, length = 64)
	private String batchCodeSnapshot;

	@Column(name = "expiry_date_snapshot", nullable = false)
	private LocalDate expiryDateSnapshot;

	@Column(name = "allocated_qty", nullable = false)
	private int allocatedQty;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 24)
	@Builder.Default
	private AllocationStatus status = AllocationStatus.RESERVED;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	@Column(name = "updated_at", nullable = false)
	private LocalDateTime updatedAt;
}
