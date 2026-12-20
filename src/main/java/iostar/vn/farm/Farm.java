package iostar.vn.farm;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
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
		name = "farms",
		uniqueConstraints = @UniqueConstraint(name = "uk_farms_code", columnNames = "code")
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Farm {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "code", nullable = false, length = 60)
	private String code;

	@Column(name = "name", nullable = false, length = 200)
	private String name;

	@Column(name = "province", length = 120)
	private String province;

	@Column(name = "address", length = 300)
	private String address;

	@Column(name = "farming_area", length = 120)
	private String farmingArea;

	@Column(name = "contact_name", length = 120)
	private String contactName;

	@Column(name = "contact_phone", length = 40)
	private String contactPhone;

	@Column(name = "contact_email", length = 180)
	private String contactEmail;

	@Column(name = "description", columnDefinition = "TEXT")
	private String description;

	@Column(name = "active", nullable = false)
	@Builder.Default
	private boolean active = true;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	@Column(name = "updated_at", nullable = false)
	private LocalDateTime updatedAt;
}
