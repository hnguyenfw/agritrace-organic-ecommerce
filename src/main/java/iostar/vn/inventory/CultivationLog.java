package iostar.vn.inventory;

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
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(
		name = "cultivation_logs",
		indexes = @Index(
				name = "idx_cult_logs_batch_group",
				columnList = "batch_id, log_group_id, version"
		)
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CultivationLog {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "batch_id", nullable = false)
	private ProductBatch batch;

	@Column(name = "log_group_id", nullable = false, length = 64)
	private String logGroupId;

	@Column(name = "version", nullable = false)
	private int version;

	@Enumerated(EnumType.STRING)
	@Column(name = "stage", nullable = false, length = 40)
	private CultivationStage stage;

	@Column(name = "activity_date", nullable = false)
	private LocalDate activityDate;

	@Column(name = "description", columnDefinition = "TEXT", nullable = false)
	private String description;

	@Column(name = "evidence_url", length = 500)
	private String evidenceUrl;

	@Column(name = "correction_reason", length = 500)
	private String correctionReason;

	@Column(name = "superseded_by_id")
	private Long supersededById;

	@Column(name = "recorded_by_id")
	private Long recordedById;

	@Column(name = "recorded_by_email", length = 180)
	private String recordedByEmail;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;
}
