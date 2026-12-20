package iostar.vn.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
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
		name = "product_skus",
		uniqueConstraints = @UniqueConstraint(name = "uk_product_skus_code", columnNames = "sku_code")
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProductSku {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "product_id", nullable = false)
	private Product product;

	@Column(name = "sku_code", nullable = false, length = 64)
	private String skuCode;

	@Column(name = "variant_name", nullable = false, length = 120)
	private String variantName;

	@Column(name = "unit", nullable = false, length = 40)
	private String unit;

	@Column(name = "price_vnd", nullable = false)
	private long priceVnd;

	@Column(name = "compare_at_price_vnd")
	private Long compareAtPriceVnd;

	@Column(name = "weight_grams", nullable = false)
	@Builder.Default
	private int weightGrams = 500;

	@Column(name = "active", nullable = false)
	@Builder.Default
	private boolean active = true;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	@Column(name = "updated_at", nullable = false)
	private LocalDateTime updatedAt;
}
