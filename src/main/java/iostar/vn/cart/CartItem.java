package iostar.vn.cart;

import iostar.vn.auth.User;
import iostar.vn.catalog.ProductSku;
import iostar.vn.flashsale.FlashSaleCampaign;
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
		name = "cart_items",
		uniqueConstraints = @UniqueConstraint(
				name = "uk_cart_items_user_line_key",
				columnNames = { "user_id", "line_key" }
		),
		indexes = @Index(name = "idx_cart_items_user", columnList = "user_id")
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CartItem {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	private User user;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "sku_id", nullable = false)
	private ProductSku sku;

	@Enumerated(EnumType.STRING)
	@Column(name = "sale_type", nullable = false, length = 20)
	private SaleType saleType;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "flash_sale_id")
	private FlashSaleCampaign flashSaleCampaign;

	@Column(name = "line_key", nullable = false, length = 64)
	private String lineKey;

	@Column(name = "quantity", nullable = false)
	private int quantity;

	@Column(name = "selected", nullable = false)
	@Builder.Default
	private boolean selected = true;

	@Column(name = "unit_price_snapshot_vnd", nullable = false)
	private long unitPriceSnapshotVnd;

	@Column(name = "price_change_acknowledged", nullable = false)
	@Builder.Default
	private boolean priceChangeAcknowledged = false;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	@Column(name = "updated_at", nullable = false)
	private LocalDateTime updatedAt;

	public static String buildLineKey(SaleType saleType, Long skuId, Long flashSaleId) {
		if (saleType == SaleType.FLASH_SALE) {
			return "FS:" + flashSaleId;
		}
		return "SKU:" + skuId;
	}
}
