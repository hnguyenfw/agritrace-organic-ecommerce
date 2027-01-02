package iostar.vn.audit;

import iostar.vn.common.AuditLog;
import iostar.vn.common.AuditLogRepository;
import iostar.vn.common.AuditService;
import iostar.vn.common.AuditSeverity;
import iostar.vn.common.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class AuditLogQueryService {

	private static final int DEFAULT_PAGE_SIZE = 20;
	private static final int MAX_PAGE_SIZE = 100;
	private static final Set<String> EMPTY_ACTION_PLACEHOLDER = Set.of("__NONE__");

	static final Set<String> AUTH_FAILURE_ACTIONS = Set.of(
			"LOGIN_FAIL",
			"ACCESS_DENIED",
			"LOCK_USER",
			"LOCK_ACCOUNT"
	);

	static final Set<String> PAYMENT_FAILED_ACTIONS = Set.of(
			"VNPAY_IPN_FAILED",
			"VNPAY_QUERYDR_FAILED_RELEASED",
			"PAYMENT_FAILED"
	);

	static final Set<String> PAYMENT_RECONCILIATION_ACTIONS = Set.of(
			"VNPAY_IPN_AMOUNT_MISMATCH",
			"VNPAY_LATE_SUCCESS_IPN",
			"VNPAY_QUERYDR_RECONCILE",
			"VNPAY_QUERYDR_RECONCILIATION",
			"VNPAY_QUERYDR_RETRY_SCHEDULED",
			"VNPAY_QUERYDR_BAD_SIGNATURE",
			"VNPAY_QUERYDR_AMOUNT_MISMATCH",
			"VNPAY_QUERYDR_LATE_PAID",
			"VNPAY_SIMULATED_REFUND"
	);

	private final AuditLogRepository auditLogRepository;

	@Transactional(readOnly = true)
	public AuditLogDtos.AuditLogPageDto search(
			LocalDate from,
			LocalDate to,
			String module,
			String action,
			String actorEmail,
			Long actorUserId,
			AuditSeverity severity,
			AuditLogDtos.PaymentAuditCategory paymentCategory,
			String keyword,
			Integer page,
			Integer size
	) {
		validateDateRange(from, to);
		LocalDateTime start = from != null ? from.atStartOfDay() : null;
		LocalDateTime endExclusive = to != null ? to.plusDays(1).atStartOfDay() : null;

		int safePage = (page == null || page < 0) ? 0 : page;
		int safeSize = (size == null || size <= 0) ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);

		boolean filterByActions = paymentCategory != null;
		Set<String> targetActions = resolvePaymentActions(paymentCategory);

		Page<AuditLog> result = auditLogRepository.search(
				start,
				endExclusive,
				normalize(module),
				normalize(action),
				normalize(actorEmail),
				actorUserId,
				severity,
				filterByActions,
				targetActions,
				normalize(keyword),
				PageRequest.of(safePage, safeSize)
		);

		List<AuditLogDtos.AuditLogItem> items = result.getContent().stream()
				.map(AuditLogQueryService::toItem)
				.toList();

		return new AuditLogDtos.AuditLogPageDto(
				items,
				result.getNumber(),
				result.getSize(),
				result.getTotalElements(),
				result.getTotalPages(),
				result.hasNext(),
				result.hasPrevious()
		);
	}

	@Transactional(readOnly = true)
	public AuditLogDtos.AuditLogItem getById(Long id) {
		AuditLog entry = auditLogRepository.findById(id)
				.orElseThrow(() -> new BusinessException("AUDIT_LOG_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy bản ghi nhật ký #" + id));
		return toItem(entry);
	}

	@Transactional(readOnly = true)
	public AuditLogDtos.AuditLogSummaryDto getSummary(LocalDate from, LocalDate to) {
		validateDateRange(from, to);
		LocalDateTime start = from != null ? from.atStartOfDay() : null;
		LocalDateTime endExclusive = to != null ? to.plusDays(1).atStartOfDay() : null;

		Map<String, Long> eventsByModule = new LinkedHashMap<>();
		for (Object[] row : auditLogRepository.countByModuleBetween(start, endExclusive)) {
			eventsByModule.put(String.valueOf(row[0]), toLong(row[1]));
		}

		Map<String, Long> eventsBySeverity = new LinkedHashMap<>();
		for (AuditSeverity sev : AuditSeverity.values()) {
			eventsBySeverity.put(sev.name(), 0L);
		}
		for (Object[] row : auditLogRepository.countBySeverityBetween(start, endExclusive)) {
			AuditSeverity sev = (AuditSeverity) row[0];
			eventsBySeverity.put(sev.name(), toLong(row[1]));
		}

		long infoCount = eventsBySeverity.getOrDefault(AuditSeverity.INFO.name(), 0L);
		long warningCount = eventsBySeverity.getOrDefault(AuditSeverity.WARNING.name(), 0L);
		long criticalCount = eventsBySeverity.getOrDefault(AuditSeverity.CRITICAL.name(), 0L);
		long totalEvents = infoCount + warningCount + criticalCount;

		long authFailureCount = auditLogRepository.countByActionInBetween(AUTH_FAILURE_ACTIONS, start, endExclusive);
		long settingsChangeCount = eventsByModule.getOrDefault("SETTINGS", 0L);
		long inventoryEventCount = eventsByModule.getOrDefault("INVENTORY", 0L);
		long paymentFailedCount = auditLogRepository.countByActionInBetween(PAYMENT_FAILED_ACTIONS, start, endExclusive);
		long paymentReconciliationCount = auditLogRepository.countByActionInBetween(
				PAYMENT_RECONCILIATION_ACTIONS, start, endExclusive);

		return new AuditLogDtos.AuditLogSummaryDto(
				totalEvents,
				infoCount,
				warningCount,
				criticalCount,
				authFailureCount,
				settingsChangeCount,
				inventoryEventCount,
				paymentFailedCount,
				paymentReconciliationCount,
				eventsByModule,
				eventsBySeverity
		);
	}

	@Transactional(readOnly = true)
	public AuditLogDtos.AuditLogFilterOptionsDto getFilterOptions() {
		return new AuditLogDtos.AuditLogFilterOptionsDto(
				auditLogRepository.findDistinctModules(),
				auditLogRepository.findDistinctActions(),
				Arrays.stream(AuditSeverity.values()).map(Enum::name).toList(),
				Arrays.stream(AuditLogDtos.PaymentAuditCategory.values()).map(Enum::name).toList()
		);
	}

	private static AuditLogDtos.AuditLogItem toItem(AuditLog entry) {
		return new AuditLogDtos.AuditLogItem(
				entry.getId(),
				entry.getActorUserId(),
				entry.getActorEmail(),
				entry.getModule(),
				entry.getAction(),
				classifyPaymentCategory(entry.getAction()),
				AuditService.sanitize(entry.getTargetRef(), 160),
				entry.getSeverity().name(),
				AuditService.sanitize(entry.getDetails(), 4000),
				entry.getCreatedAt()
		);
	}

	private static String classifyPaymentCategory(String action) {
		if (action == null) {
			return null;
		}
		if (PAYMENT_FAILED_ACTIONS.contains(action)) {
			return AuditLogDtos.PaymentAuditCategory.PAYMENT_FAILED.name();
		}
		if (PAYMENT_RECONCILIATION_ACTIONS.contains(action)) {
			return AuditLogDtos.PaymentAuditCategory.PAYMENT_RECONCILIATION.name();
		}
		return null;
	}

	private static Set<String> resolvePaymentActions(AuditLogDtos.PaymentAuditCategory category) {
		if (category == null) {
			return EMPTY_ACTION_PLACEHOLDER;
		}
		return category == AuditLogDtos.PaymentAuditCategory.PAYMENT_FAILED
				? PAYMENT_FAILED_ACTIONS
				: PAYMENT_RECONCILIATION_ACTIONS;
	}

	private static void validateDateRange(LocalDate from, LocalDate to) {
		if (from != null && to != null && from.isAfter(to)) {
			throw new BusinessException("INVALID_DATE_RANGE", HttpStatus.BAD_REQUEST,
					"Ngày bắt đầu không được lớn hơn ngày kết thúc");
		}
	}

	private static String normalize(String value) {
		return (value == null || value.isBlank()) ? null : value.trim();
	}

	private static long toLong(Object value) {
		if (value == null) {
			return 0L;
		}
		if (value instanceof Number num) {
			return num.longValue();
		}
		return Long.parseLong(value.toString());
	}
}
