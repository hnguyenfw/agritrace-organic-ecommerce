package iostar.vn.audit;

import iostar.vn.common.ApiResponse;
import iostar.vn.common.AuditSeverity;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/admin/audit-logs")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminAuditLogApiController {

	private final AuditLogQueryService auditLogQueryService;

	@GetMapping
	public ApiResponse<AuditLogDtos.AuditLogPageDto> list(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) String module,
			@RequestParam(required = false) String action,
			@RequestParam(required = false) String actor,
			@RequestParam(required = false) Long actorUserId,
			@RequestParam(required = false) AuditSeverity severity,
			@RequestParam(required = false) AuditLogDtos.PaymentAuditCategory paymentCategory,
			@RequestParam(required = false) String keyword,
			@RequestParam(defaultValue = "0") Integer page,
			@RequestParam(defaultValue = "20") Integer size
	) {
		return ApiResponse.ok(auditLogQueryService.search(
				from, to, module, action, actor, actorUserId, severity, paymentCategory, keyword, page, size));
	}

	@GetMapping("/{id}")
	public ApiResponse<AuditLogDtos.AuditLogItem> detail(@PathVariable Long id) {
		return ApiResponse.ok(auditLogQueryService.getById(id));
	}

	@GetMapping("/summary")
	public ApiResponse<AuditLogDtos.AuditLogSummaryDto> summary(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to
	) {
		return ApiResponse.ok(auditLogQueryService.getSummary(from, to));
	}

	@GetMapping("/filters")
	public ApiResponse<AuditLogDtos.AuditLogFilterOptionsDto> filters() {
		return ApiResponse.ok(auditLogQueryService.getFilterOptions());
	}
}
