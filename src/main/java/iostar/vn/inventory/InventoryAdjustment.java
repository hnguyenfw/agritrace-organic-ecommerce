package iostar.vn.inventory;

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
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(
		name = "inventory_adjustments",
		uniqueConstraints = @UniqueConstraint(name = "uk_inv_adj_voucher_code", columnNames = "voucher_code"),
		indexes = @Index(
				name = "idx_inv_adj_reason_created",
				columnList = "reason, created_at"
		)
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InventoryAdjustment {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "voucher_code", nullable = false, length = 64)
	private String voucherCode;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "batch_id", nullable = false)
	private ProductBatch batch;

	@Enumerated(EnumType.STRING)
	@Column(name = "reason", nullable = false, length = 30)
	private AdjustmentReason reason;

	@Column(name = "delta_qty", nullable = false)
	private int deltaQty;

	@Column(name = "before_on_hand_qty", nullable = false)
	private int beforeOnHandQty;

	@Column(name = "after_on_hand_qty", nullable = false)
	private int afterOnHandQty;

	@Column(name = "note", length = 1000)
	private String note;

	@Column(name = "related_order_id")
	private Long relatedOrderId;

	@Column(name = "actor_id")
	private Long actorId;

	@Column(name = "actor_email", length = 180)
	private String actorEmail;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;
}
