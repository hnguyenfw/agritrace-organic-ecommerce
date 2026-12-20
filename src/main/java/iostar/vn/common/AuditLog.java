package iostar.vn.common;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(
		name = "audit_logs",
		indexes = @Index(name = "idx_audit_logs_module_created", columnList = "module, created_at")
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AuditLog {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "actor_user_id")
	private Long actorUserId;

	@Column(name = "actor_email", length = 180)
	private String actorEmail;

	@Column(name = "module", nullable = false, length = 64)
	private String module;

	@Column(name = "action", nullable = false, length = 100)
	private String action;

	@Column(name = "target_ref", length = 160)
	private String targetRef;

	@Enumerated(EnumType.STRING)
	@Column(name = "severity", nullable = false, length = 16)
	private AuditSeverity severity;

	@Column(name = "details", length = 4000)
	private String details;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;
}
