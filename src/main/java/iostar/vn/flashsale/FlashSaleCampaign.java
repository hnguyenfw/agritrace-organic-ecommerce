package iostar.vn.flashsale;

import iostar.vn.inventory.ProductBatch;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

import java.time.LocalDateTime;

@Entity
@Table(
		name = "flash_sale_campaigns",
		indexes = {
				@Index(name = "idx_flash_sale_batch_active", columnList = "batch_id, active"),
				@Index(name = "idx_flash_sale_active_window", columnList = "active, start_at, end_at")
		}
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FlashSaleCampaign {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "batch_id", nullable = false)
	private ProductBatch batch;

	@Column(name = "title", nullable = false, length = 160)
	private String title;

	@Column(name = "discount_percent", nullable = false)
	private int discountPercent;

	@Column(name = "sale_price_vnd", nullable = false)
	private long salePriceVnd;

	@Column(name = "quota_qty", nullable = false)
	private int quotaQty;

	@Column(name = "reserved_qty", nullable = false)
	@Builder.Default
	private int reservedQty = 0;

	@Column(name = "sold_qty", nullable = false)
	@Builder.Default
	private int soldQty = 0;

	@Column(name = "max_qty_per_user", nullable = false)
	@Builder.Default
	private int maxQtyPerUser = 2;

	@Column(name = "start_at", nullable = false)
	private LocalDateTime startAt;

	@Column(name = "end_at", nullable = false)
	private LocalDateTime endAt;

	@Column(name = "active", nullable = false)
	@Builder.Default
	private boolean active = true;

	@Column(name = "created_by", length = 160)
	private String createdBy;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	@Column(name = "updated_at", nullable = false)
	private LocalDateTime updatedAt;

	public int getRemainingQuota() {
		return Math.max(0, quotaQty - reservedQty - soldQty);
	}
}
