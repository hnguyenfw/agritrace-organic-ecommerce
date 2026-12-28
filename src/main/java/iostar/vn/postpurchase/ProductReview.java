package iostar.vn.postpurchase;

import iostar.vn.auth.User;
import iostar.vn.catalog.Product;
import iostar.vn.order.OrderItem;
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
import org.hibernate.annotations.Check;

import java.time.LocalDateTime;

@Entity
@Table(
		name = "product_reviews",
		uniqueConstraints = {
				@UniqueConstraint(
						name = "uk_product_reviews_customer_product",
						columnNames = { "customer_id", "product_id" }
				)
		},
		indexes = {
				@Index(name = "idx_product_reviews_product_status_created", columnList = "product_id, status, created_at"),
				@Index(name = "idx_product_reviews_customer", columnList = "customer_id"),
				@Index(name = "idx_product_reviews_order_item", columnList = "order_item_id")
		}
)
@Check(constraints = "rating >= 1 AND rating <= 5 AND edit_count IN (0, 1)")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProductReview {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "customer_id", nullable = false)
	private User customer;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "product_id", nullable = false)
	private Product product;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "order_item_id", nullable = false)
	private OrderItem orderItem;

	@Column(name = "rating", nullable = false)
	private int rating;

	@Column(name = "content", columnDefinition = "TEXT")
	private String content;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 16)
	@Builder.Default
	private ReviewStatus status = ReviewStatus.VISIBLE;

	@Column(name = "edit_count", nullable = false)
	@Builder.Default
	private int editCount = 0;

	@Column(name = "edited_at")
	private LocalDateTime editedAt;

	@Column(name = "hidden_reason", length = 500)
	private String hiddenReason;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "hidden_by_id")
	private User hiddenBy;

	@Column(name = "hidden_at")
	private LocalDateTime hiddenAt;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	@Column(name = "updated_at", nullable = false)
	private LocalDateTime updatedAt;
}
