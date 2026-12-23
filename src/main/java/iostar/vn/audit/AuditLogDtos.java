package iostar.vn.audit;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public final class AuditLogDtos {

	private AuditLogDtos() {
	}

	public enum PaymentAuditCategory {
		PAYMENT_FAILED,
		PAYMENT_RECONCILIATION
	}

	public record AuditLogItem(
			Long id,
			Long actorUserId,
			String actorEmail,
			String module,
			String action,
			String paymentCategory,
			String targetRef,
			String severity,
			String details,
			LocalDateTime createdAt
	) {
	}

	public record AuditLogPageDto(
			List<AuditLogItem> items,
			int page,
			int size,
			long totalElements,
			int totalPages,
			boolean hasNext,
			boolean hasPrevious
	) {
	}

	public record AuditLogSummaryDto(
			long totalEvents,
			long infoCount,
			long warningCount,
			long criticalCount,
			long authFailureCount,
			long settingsChangeCount,
			long inventoryEventCount,
			long paymentFailedCount,
			long paymentReconciliationCount,
			Map<String, Long> eventsByModule,
			Map<String, Long> eventsBySeverity
	) {
	}

	public record AuditLogFilterOptionsDto(
			List<String> modules,
			List<String> actions,
			List<String> severities,
			List<String> paymentCategories
	) {
	}
}
