package iostar.vn.postpurchase;

import iostar.vn.auth.User;
import iostar.vn.order.OrderItem;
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

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(
		name = "order_complaints",
		uniqueConstraints = {
				@UniqueConstraint(name = "uk_order_complaints_code", columnNames = "complaint_code")
		},
		indexes = {
				@Index(name = "idx_order_complaints_order_item", columnList = "order_item_id"),
				@Index(name = "idx_order_complaints_status_created", columnList = "status, created_at")
		}
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OrderComplaint {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "complaint_code", nullable = false, length = 40)
	private String complaintCode;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "order_item_id", nullable = false)
	private OrderItem orderItem;

	@Column(name = "reason", nullable = false, length = 160)
	private String reason;

	@Column(name = "description", nullable = false, columnDefinition = "TEXT")
	private String description;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 16)
	@Builder.Default
	private ComplaintStatus status = ComplaintStatus.OPEN;

	@Column(name = "admin_note", columnDefinition = "TEXT")
	private String adminNote;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "handled_by_id")
	private User handledBy;

	@Column(name = "resolved_at")
	private LocalDateTime resolvedAt;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	@Column(name = "updated_at", nullable = false)
	private LocalDateTime updatedAt;

	@OneToMany(mappedBy = "complaint", cascade = CascadeType.ALL, orphanRemoval = true)
	@Builder.Default
	private List<ComplaintBatch> complaintBatches = new ArrayList<>();

	@OneToMany(mappedBy = "complaint", cascade = CascadeType.ALL, orphanRemoval = true)
	@Builder.Default
	private List<ComplaintImage> images = new ArrayList<>();
}
