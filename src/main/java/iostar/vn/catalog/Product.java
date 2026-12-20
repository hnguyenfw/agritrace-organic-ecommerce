package iostar.vn.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
		name = "products",
		uniqueConstraints = @UniqueConstraint(name = "uk_products_slug", columnNames = "slug")
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Product {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "category_id", nullable = false)
	private Category category;

	@Column(name = "name", nullable = false, length = 200)
	private String name;

	@Column(name = "slug", nullable = false, length = 220)
	private String slug;

	@Column(name = "short_description", length = 500)
	private String shortDescription;

	@Column(name = "description", columnDefinition = "TEXT")
	private String description;

	@Column(name = "origin", length = 180)
	private String origin;

	@Column(name = "farm_name", length = 180)
	private String farmName;

	@Column(name = "certifications", length = 250)
	private String certifications;

	@Enumerated(EnumType.STRING)
	@Column(name = "delivery_group", nullable = false, length = 20)
	private DeliveryGroup deliveryGroup;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 20)
	@Builder.Default
	private ProductStatus status = ProductStatus.ACTIVE;

	@Column(name = "featured", nullable = false)
	@Builder.Default
	private boolean featured = false;

	@Column(name = "primary_image_url", length = 500)
	private String primaryImageUrl;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	@Column(name = "updated_at", nullable = false)
	private LocalDateTime updatedAt;
}
