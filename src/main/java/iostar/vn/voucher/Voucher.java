package iostar.vn.voucher;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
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
		name = "vouchers",
		uniqueConstraints = @UniqueConstraint(name = "uk_vouchers_code", columnNames = "code")
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Voucher {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "code", nullable = false, length = 40)
	private String code;

	@Column(name = "description", length = 255)
	private String description;

	@Enumerated(EnumType.STRING)
	@Column(name = "discount_type", nullable = false, length = 16)
	private VoucherDiscountType discountType;

	@Column(name = "discount_value", nullable = false)
	private long discountValue;

	@Column(name = "max_discount_vnd")
	private Long maxDiscountVnd;

	@Column(name = "min_subtotal_vnd", nullable = false)
	@Builder.Default
	private long minSubtotalVnd = 0L;

	@Column(name = "total_quota", nullable = false)
	private int totalQuota;

	@Column(name = "used_count", nullable = false)
	@Builder.Default
	private int usedCount = 0;

	@Column(name = "max_per_user", nullable = false)
	@Builder.Default
	private int maxPerUser = 1;

	@Column(name = "start_at", nullable = false)
	private LocalDateTime startAt;

	@Column(name = "end_at", nullable = false)
	private LocalDateTime endAt;

	@Column(name = "active", nullable = false)
	@Builder.Default
	private boolean active = true;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	@Column(name = "updated_at", nullable = false)
	private LocalDateTime updatedAt;
}
