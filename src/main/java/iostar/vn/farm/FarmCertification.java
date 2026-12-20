package iostar.vn.farm;

import iostar.vn.catalog.Category;
import iostar.vn.catalog.Product;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.Set;

@Entity
@Table(name = "farm_certifications")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FarmCertification {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "farm_id", nullable = false)
	private Farm farm;

	@Enumerated(EnumType.STRING)
	@Column(name = "cert_type", nullable = false, length = 40)
	private CertificationType type;

	@Column(name = "certificate_number", nullable = false, length = 120)
	private String certificateNumber;

	@Column(name = "issuer", length = 200)
	private String issuer;

	@Column(name = "issue_date", nullable = false)
	private LocalDate issueDate;

	@Column(name = "expiry_date", nullable = false)
	private LocalDate expiryDate;

	@Enumerated(EnumType.STRING)
	@Column(name = "scope_type", nullable = false, length = 20)
	private CertificationScopeType scopeType;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 20)
	@Builder.Default
	private CertificationStatus status = CertificationStatus.ACTIVE;

	@Column(name = "document_url", length = 500)
	private String documentUrl;

	@Column(name = "note", length = 500)
	private String note;

	@ManyToMany(fetch = FetchType.LAZY)
	@JoinTable(
			name = "farm_certification_categories",
			joinColumns = @JoinColumn(name = "cert_id"),
			inverseJoinColumns = @JoinColumn(name = "category_id")
	)
	@Builder.Default
	private Set<Category> scopedCategories = new LinkedHashSet<>();

	@ManyToMany(fetch = FetchType.LAZY)
	@JoinTable(
			name = "farm_certification_products",
			joinColumns = @JoinColumn(name = "cert_id"),
			inverseJoinColumns = @JoinColumn(name = "product_id")
	)
	@Builder.Default
	private Set<Product> scopedProducts = new LinkedHashSet<>();

	@Column(name = "revoked_at")
	private LocalDateTime revokedAt;

	@Column(name = "revoked_reason", length = 500)
	private String revokedReason;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	@Column(name = "updated_at", nullable = false)
	private LocalDateTime updatedAt;
}
