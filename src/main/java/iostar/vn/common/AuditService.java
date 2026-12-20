package iostar.vn.common;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class AuditService {

	private final AuditLogRepository auditLogRepository;
	private final Clock clock;

	@Transactional
	public AuditLog record(
			Long actorUserId,
			String actorEmail,
			String module,
			String action,
			String targetRef,
			AuditSeverity severity,
			String details
	) {
		String safeDetails = details != null && details.length() > 4000
				? details.substring(0, 4000)
				: details;
		AuditLog entry = AuditLog.builder()
				.actorUserId(actorUserId)
				.actorEmail(actorEmail)
				.module(module)
				.action(action)
				.targetRef(targetRef)
				.severity(severity != null ? severity : AuditSeverity.INFO)
				.details(safeDetails)
				.createdAt(LocalDateTime.now(clock))
				.build();
		return auditLogRepository.save(entry);
	}
}
