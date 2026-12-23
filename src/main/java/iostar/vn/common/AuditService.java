package iostar.vn.common;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class AuditService {

	private static final int MAX_DETAILS_LENGTH = 4000;
	private static final int MAX_TARGET_REF_LENGTH = 160;
	private static final String REDACTED = "[REDACTED]";

	private static final Pattern SECRET_PAIR_PATTERN = Pattern.compile(
			"(?i)(\\b(?:password|passwd|pwd|secret|token|access_token|refresh_token|api_?key|authorization|cookie|jsessionid|vnp_securehash|hashsecret)\\b\\s*[:=]\\s*)([^\\s,;\"'&}]+)"
	);
	private static final Pattern BEARER_PATTERN = Pattern.compile(
			"(?i)(\\bBearer\\s+)([A-Za-z0-9._~+/=-]+)"
	);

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
		AuditLog entry = AuditLog.builder()
				.actorUserId(actorUserId)
				.actorEmail(actorEmail)
				.module(module)
				.action(action)
				.targetRef(sanitize(targetRef, MAX_TARGET_REF_LENGTH))
				.severity(severity != null ? severity : AuditSeverity.INFO)
				.details(sanitize(details, MAX_DETAILS_LENGTH))
				.createdAt(LocalDateTime.now(clock))
				.build();
		return auditLogRepository.save(entry);
	}

	public static String sanitize(String raw, int maxLength) {
		if (raw == null) {
			return null;
		}
		String masked = BEARER_PATTERN.matcher(raw).replaceAll("$1" + REDACTED);
		masked = SECRET_PAIR_PATTERN.matcher(masked).replaceAll("$1" + REDACTED);
		if (masked.length() > maxLength) {
			return masked.substring(0, maxLength);
		}
		return masked;
	}
}
