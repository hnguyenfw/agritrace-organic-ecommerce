package iostar.vn.inventory;

import iostar.vn.catalog.ProductSku;
import iostar.vn.farm.Farm;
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

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(
		name = "product_batches",
		uniqueConstraints = {
				@UniqueConstraint(name = "uk_batches_code", columnNames = "batch_code"),
				@UniqueConstraint(name = "uk_batches_qr_token", columnNames = "qr_token")
		},
		indexes = @Index(
				name = "idx_batches_sku_exp_qty",
				columnList = "sku_id, expiry_date, on_hand_qty"
		)
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProductBatch {

	public static final String DEFAULT_DATA_SOURCE_LABEL = "Thông tin do AgriTrace ghi nhận";

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "batch_code", nullable = false, length = 64)
	private String batchCode;

	@Column(name = "qr_token", nullable = false, length = 100)
	private String qrToken;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "farm_id", nullable = false)
	private Farm farm;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "sku_id", nullable = false)
	private ProductSku sku;

	@Column(name = "harvest_date", nullable = false)
	private LocalDate harvestDate;

	@Column(name = "expiry_date", nullable = false)
	private LocalDate expiryDate;

	@Column(name = "received_qty", nullable = false)
	private int receivedQty;

	@Column(name = "on_hand_qty", nullable = false)
	private int onHandQty;

	@Column(name = "reserved_qty", nullable = false)
	@Builder.Default
	private int reservedQty = 0;

	@Column(name = "issued_qty", nullable = false)
	@Builder.Default
	private int issuedQty = 0;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 20)
	@Builder.Default
	private BatchStatus status = BatchStatus.SAFE;

	@Column(name = "data_source_label", nullable = false, length = 160)
	@Builder.Default
	private String dataSourceLabel = DEFAULT_DATA_SOURCE_LABEL;

	@Column(name = "note", length = 1000)
	private String note;

	@Column(name = "recall_reason", length = 500)
	private String recallReason;

	@Column(name = "recalled_at")
	private LocalDateTime recalledAt;

	@Column(name = "disposed_at")
	private LocalDateTime disposedAt;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	@Column(name = "updated_at", nullable = false)
	private LocalDateTime updatedAt;

	public int getFreeQty() {
		return onHandQty - reservedQty;
	}
}
