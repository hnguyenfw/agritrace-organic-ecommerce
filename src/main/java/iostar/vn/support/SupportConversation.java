package iostar.vn.support;

import iostar.vn.auth.User;
import iostar.vn.catalog.Product;
import iostar.vn.inventory.ProductBatch;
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
		name = "support_conversations",
		uniqueConstraints = {
				@UniqueConstraint(name = "uk_support_conv_code", columnNames = "conversation_code"),
				@UniqueConstraint(name = "uk_support_conv_customer_active_ctx", columnNames = { "customer_id", "active_context_key" })
		},
		indexes = {
				@Index(name = "idx_support_conv_status_last_msg", columnList = "status, last_message_at"),
				@Index(name = "idx_support_conv_customer_last_msg", columnList = "customer_id, last_message_at"),
				@Index(name = "idx_support_conv_category_last_msg", columnList = "issue_category, last_message_at")
		}
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SupportConversation {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "conversation_code", nullable = false, length = 32)
	private String conversationCode;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "customer_id", nullable = false)
	private User customer;

	@Enumerated(EnumType.STRING)
	@Column(name = "context_type", nullable = false, length = 20)
	private SupportContextType contextType;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "order_id")
	private Order order;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "product_id")
	private Product product;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "batch_id")
	private ProductBatch batch;

	@Column(name = "active_context_key", length = 64)
	private String activeContextKey;

	@Enumerated(EnumType.STRING)
	@Column(name = "issue_category", nullable = false, length = 30)
	@Builder.Default
	private SupportIssueCategory issueCategory = SupportIssueCategory.GENERAL;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 24)
	@Builder.Default
	private SupportConversationStatus status = SupportConversationStatus.OPEN;

	@Column(name = "last_message_id")
	private Long lastMessageId;

	@Column(name = "last_message_preview", length = 200)
	private String lastMessagePreview;

	@Column(name = "last_message_at")
	private LocalDateTime lastMessageAt;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "last_admin_responder_id")
	private User lastAdminResponder;

	@Column(name = "last_admin_responder_name", length = 120)
	private String lastAdminResponderName;

	@Column(name = "customer_unread_count", nullable = false)
	@Builder.Default
	private int customerUnreadCount = 0;

	@Column(name = "admin_unread_count", nullable = false)
	@Builder.Default
	private int adminUnreadCount = 0;

	@Column(name = "customer_last_read_message_id")
	private Long customerLastReadMessageId;

	@Column(name = "admin_last_read_message_id")
	private Long adminLastReadMessageId;

	@Column(name = "offline_notice_sent", nullable = false)
	@Builder.Default
	private boolean offlineNoticeSent = false;

	@Column(name = "resolved_at")
	private LocalDateTime resolvedAt;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "resolved_by_admin_id")
	private User resolvedByAdmin;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	@Column(name = "updated_at", nullable = false)
	private LocalDateTime updatedAt;

	public static String buildActiveContextKey(
			SupportContextType type,
			Long orderId,
			Long productId,
			Long batchId
	) {
		if (type == null) {
			throw new IllegalArgumentException("contextType is required");
		}
		return switch (type) {
			case GENERAL -> "GENERAL";
			case ORDER -> {
				if (orderId == null) {
					throw new IllegalArgumentException("orderId is required for ORDER context");
				}
				yield "ORDER:" + orderId;
			}
			case PRODUCT -> {
				if (productId == null) {
					throw new IllegalArgumentException("productId is required for PRODUCT context");
				}
				yield "PRODUCT:" + productId;
			}
			case BATCH -> {
				if (batchId == null) {
					throw new IllegalArgumentException("batchId is required for BATCH context");
				}
				yield "BATCH:" + batchId;
			}
		};
	}
}
