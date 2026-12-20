package iostar.vn.order;

import iostar.vn.cart.SaleType;
import iostar.vn.catalog.DeliveryGroup;
import iostar.vn.catalog.ProductSku;
import iostar.vn.flashsale.FlashSaleCampaign;
import jakarta.persistence.CascadeType;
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
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(
		name = "order_items",
		indexes = {
				@Index(name = "idx_order_items_order", columnList = "order_id"),
				@Index(name = "idx_order_items_order_fs", columnList = "order_id, flash_sale_id"),
				@Index(name = "idx_order_items_sku", columnList = "sku_id")
		}
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OrderItem {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "order_id", nullable = false)
	private Order order;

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

	@Column(name = "product_name_snapshot", nullable = false, length = 200)
	private String productNameSnapshot;

	@Column(name = "sku_code_snapshot", nullable = false, length = 64)
	private String skuCodeSnapshot;

	@Column(name = "variant_name_snapshot", nullable = false, length = 120)
	private String variantNameSnapshot;

	@Column(name = "unit_snapshot", nullable = false, length = 40)
	private String unitSnapshot;

	@Enumerated(EnumType.STRING)
	@Column(name = "delivery_group_snapshot", nullable = false, length = 20)
	private DeliveryGroup deliveryGroupSnapshot;

	@Column(name = "weight_grams_snapshot", nullable = false)
	private int weightGramsSnapshot;

	@Column(name = "quantity", nullable = false)
	private int quantity;

	@Column(name = "unit_price_vnd", nullable = false)
	private long unitPriceVnd;

	@Column(name = "line_total_vnd", nullable = false)
	private long lineTotalVnd;

	@OneToMany(mappedBy = "orderItem", cascade = CascadeType.ALL, orphanRemoval = true)
	@Builder.Default
	private List<OrderBatchAllocation> allocations = new ArrayList<>();

	public void addAllocation(OrderBatchAllocation allocation) {
		allocation.setOrderItem(this);
		this.allocations.add(allocation);
	}
}
