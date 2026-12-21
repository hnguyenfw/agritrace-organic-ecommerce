package iostar.vn.payment;

import iostar.vn.order.Order;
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
		name = "payment_transactions",
		uniqueConstraints = {
				@UniqueConstraint(name = "uk_payment_txn_ref", columnNames = "txn_ref")
		},
		indexes = {
				@Index(name = "idx_payment_txn_status_expire", columnList = "status, expire_at"),
				@Index(name = "idx_payment_txn_order", columnList = "order_id")
		}
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PaymentTransaction {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "order_id", nullable = false)
	private Order order;

	@Column(name = "provider", nullable = false, length = 20)
	@Builder.Default
	private String provider = "VNPAY";

	@Column(name = "txn_ref", nullable = false, length = 64)
	private String txnRef;

	@Column(name = "amount_vnd", nullable = false)
	private long amountVnd;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 32)
	@Builder.Default
	private PaymentTransactionStatus status = PaymentTransactionStatus.INITIATED;

	@Column(name = "vnp_transaction_no", length = 64)
	private String vnpTransactionNo;

	@Column(name = "vnp_bank_code", length = 32)
	private String vnpBankCode;

	@Column(name = "vnp_response_code", length = 16)
	private String vnpResponseCode;

	@Column(name = "vnp_transaction_status", length = 16)
	private String vnpTransactionStatus;

	@Column(name = "vnp_pay_date", length = 20)
	private String vnpPayDate;

	@Column(name = "client_ip", length = 64)
	private String clientIp;

	@Column(name = "expire_at", nullable = false)
	private LocalDateTime expireAt;

	@Column(name = "querydr_attempts", nullable = false)
	@Builder.Default
	private int querydrAttempts = 0;

	@Column(name = "last_querydr_at")
	private LocalDateTime lastQuerydrAt;

	@Column(name = "reconciliation_note", length = 1000)
	private String reconciliationNote;

	@Column(name = "refund_reason", length = 500)
	private String refundReason;

	@Column(name = "refund_ref", length = 64)
	private String refundRef;

	@Column(name = "refunded_at")
	private LocalDateTime refundedAt;

	@Column(name = "raw_payload", length = 4000)
	private String rawPayload;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	@Column(name = "updated_at", nullable = false)
	private LocalDateTime updatedAt;
}
