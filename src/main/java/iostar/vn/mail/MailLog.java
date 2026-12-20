package iostar.vn.mail;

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
		name = "mail_logs",
		indexes = @Index(name = "idx_mail_logs_to_created", columnList = "to_email, created_at")
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MailLog {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "to_email", nullable = false, length = 180)
	private String toEmail;

	@Column(name = "from_email", nullable = false, length = 180)
	private String fromEmail;

	@Column(name = "subject", nullable = false, length = 255)
	private String subject;

	@Column(name = "body", nullable = false, length = 4000)
	private String body;

	@Enumerated(EnumType.STRING)
	@Column(name = "mode", nullable = false, length = 20)
	private MailMode mode;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 20)
	private MailStatus status;

	@Column(name = "error_message", length = 1000)
	private String errorMessage;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;
}
