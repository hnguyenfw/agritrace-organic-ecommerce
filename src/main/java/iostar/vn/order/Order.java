package iostar.vn.order;

import iostar.vn.auth.User;
import iostar.vn.shipping.DeliveryMode;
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
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(
		name = "orders",
		uniqueConstraints = {
				@UniqueConstraint(name = "uk_orders_code", columnNames = "order_code"),
				@UniqueConstraint(name = "uk_orders_user_idempotency", columnNames = { "user_id", "idempotency_key" })
		},
		indexes = {
				@Index(name = "idx_orders_status_completed", columnList = "order_status, completed_at"),
				@Index(name = "idx_orders_created", columnList = "created_at"),
				@Index(name = "idx_orders_user_status_method", columnList = "user_id, order_status, payment_method")
		}
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Order {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "order_code", nullable = false, length = 40)
	private String orderCode;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	private User user;

	@Column(name = "idempotency_key", nullable = false, length = 100)
	private String idempotencyKey;

	@Column(name = "cart_hash", nullable = false, length = 64)
	private String cartHash;

	@Enumerated(EnumType.STRING)
	@Column(name = "order_status", nullable = false, length = 24)
	private OrderStatus orderStatus;

	@Enumerated(EnumType.STRING)
	@Column(name = "payment_method", nullable = false, length = 20)
	private PaymentMethod paymentMethod;

	@Enumerated(EnumType.STRING)
	@Column(name = "payment_status", nullable = false, length = 24)
	private PaymentStatus paymentStatus;

	@Enumerated(EnumType.STRING)
	@Column(name = "delivery_mode", nullable = false, length = 24)
	private DeliveryMode deliveryMode;

	@Enumerated(EnumType.STRING)
	@Column(name = "shipment_status", nullable = false, length = 24)
	@Builder.Default
	private ShipmentStatus shipmentStatus = ShipmentStatus.NOT_CREATED;

	@Column(name = "recipient_name", nullable = false, length = 120)
	private String recipientName;

	@Column(name = "recipient_phone", nullable = false, length = 20)
	private String recipientPhone;

	@Column(name = "province_id")
	private Integer provinceId;

	@Column(name = "province_name", length = 120)
	private String provinceName;

	@Column(name = "district_id")
	private Integer districtId;

	@Column(name = "district_name", length = 120)
	private String districtName;

	@Column(name = "ward_code", length = 40)
	private String wardCode;

	@Column(name = "ward_name", length = 120)
	private String wardName;

	@Column(name = "address_line", length = 255)
	private String addressLine;

	@Column(name = "note", length = 500)
	private String note;

	@Column(name = "contains_fresh", nullable = false)
	private boolean containsFresh;

	@Column(name = "total_weight_grams", nullable = false)
	private int totalWeightGrams;

	@Column(name = "subtotal_vnd", nullable = false)
	private long subtotalVnd;

	@Column(name = "voucher_code", length = 40)
	private String voucherCode;

	@Column(name = "discount_vnd", nullable = false)
	@Builder.Default
	private long discountVnd = 0L;

	@Column(name = "shipping_fee_vnd", nullable = false)
	private long shippingFeeVnd;

	@Column(name = "total_amount_vnd", nullable = false)
	private long totalAmountVnd;

	@Column(name = "carrier_label", length = 160)
	private String carrierLabel;

	@Column(name = "ghn_expected_date")
	private LocalDate ghnExpectedDate;

	@Column(name = "expected_delivery_at")
	private LocalDateTime expectedDeliveryAt;

	@Column(name = "payment_expires_at")
	private LocalDateTime paymentExpiresAt;

	@Column(name = "paid_at")
	private LocalDateTime paidAt;

	@Column(name = "confirmed_at")
	private LocalDateTime confirmedAt;

	@Column(name = "packing_started_at")
	private LocalDateTime packingStartedAt;

	@Column(name = "packed_at")
	private LocalDateTime packedAt;

	@Column(name = "shipped_at")
	private LocalDateTime shippedAt;

	@Column(name = "delivered_at")
	private LocalDateTime deliveredAt;

	@Column(name = "completed_at")
	private LocalDateTime completedAt;

	@Column(name = "cancelled_at")
	private LocalDateTime cancelledAt;

	@Column(name = "failed_at")
	private LocalDateTime failedAt;

	@Column(name = "stock_deducted", nullable = false)
	@Builder.Default
	private boolean stockDeducted = false;

	@Column(name = "stock_released", nullable = false)
	@Builder.Default
	private boolean stockReleased = false;

	@Column(name = "cancel_reason", length = 500)
	private String cancelReason;

	@Enumerated(EnumType.STRING)
	@Column(name = "delivery_fail_reason", length = 40)
	private DeliveryFailReason deliveryFailReason;

	@Column(name = "delivery_fail_note", length = 500)
	private String deliveryFailNote;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	@Column(name = "updated_at", nullable = false)
	private LocalDateTime updatedAt;

	@OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
	@Builder.Default
	private List<OrderItem> items = new ArrayList<>();

	public void addItem(OrderItem item) {
		item.setOrder(this);
		this.items.add(item);
	}
}
