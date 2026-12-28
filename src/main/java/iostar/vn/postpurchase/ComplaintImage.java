package iostar.vn.postpurchase;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
		name = "complaint_images",
		uniqueConstraints = {
				@UniqueConstraint(
						name = "uk_complaint_images_complaint_order",
						columnNames = { "complaint_id", "display_order" }
				)
		},
		indexes = {
				@Index(name = "idx_complaint_images_complaint", columnList = "complaint_id")
		}
)
@Check(constraints = "display_order >= 1 AND display_order <= 3")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ComplaintImage {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "complaint_id", nullable = false)
	private OrderComplaint complaint;

	@Column(name = "image_url", nullable = false, length = 500)
	private String imageUrl;

	@Column(name = "public_id", length = 255)
	private String publicId;

	@Column(name = "display_order", nullable = false)
	private int displayOrder;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;
}
