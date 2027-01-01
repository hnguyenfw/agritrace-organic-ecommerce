package iostar.vn.dashboard;

import iostar.vn.catalog.DeliveryGroup;
import iostar.vn.common.ApiResponse;
import iostar.vn.common.AuditSeverity;
import iostar.vn.order.PaymentMethod;
import iostar.vn.shipping.DeliveryMode;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/admin/dashboard")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminDashboardApiController {

	private final AdminDashboardService adminDashboardService;

	@GetMapping("/summary")
	public ApiResponse<DashboardDtos.SummaryDto> summary(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) Long categoryId,
			@RequestParam(required = false) PaymentMethod paymentMethod,
			@RequestParam(required = false) DeliveryMode deliveryMode,
			@RequestParam(required = false) String provinceName
	) {
		return ApiResponse.ok(adminDashboardService.getSummary(
				from, to, categoryId, paymentMethod, deliveryMode, provinceName));
	}

	@GetMapping("/charts")
	public ApiResponse<DashboardDtos.ChartsDto> charts(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(defaultValue = "DAY") String granularity,
			@RequestParam(required = false) Long categoryId,
			@RequestParam(required = false) String provinceName
	) {
		return ApiResponse.ok(adminDashboardService.getCharts(from, to, granularity, categoryId, provinceName));
	}

	@GetMapping("/alerts")
	public ApiResponse<DashboardDtos.AlertsDto> alerts() {
		return ApiResponse.ok(adminDashboardService.getAlerts());
	}

	@GetMapping("/filters")
	public ApiResponse<DashboardDtos.FilterOptionsDto> filters() {
		return ApiResponse.ok(adminDashboardService.getFilterOptions());
	}

	@GetMapping("/lifecycle")
	public ApiResponse<DashboardDtos.LifecycleDto> lifecycle(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) Long categoryId,
			@RequestParam(required = false) DeliveryGroup deliveryGroup
	) {
		return ApiResponse.ok(adminDashboardService.getLifecycle(from, to, categoryId, deliveryGroup));
	}

	@GetMapping("/geography")
	public ApiResponse<DashboardDtos.GeographyDto> geography(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) Long categoryId
	) {
		return ApiResponse.ok(adminDashboardService.getGeography(from, to, categoryId));
	}

	@GetMapping("/funnel")
	public ApiResponse<DashboardDtos.FunnelDto> funnel(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) Long categoryId
	) {
		return ApiResponse.ok(adminDashboardService.getFunnel(from, to, categoryId));
	}

	@GetMapping("/marketing")
	public ApiResponse<DashboardDtos.MarketingAnalyticsDto> marketing(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) String utmSource,
			@RequestParam(defaultValue = "ALL") String dataScope
	) {
		return ApiResponse.ok(adminDashboardService.getMarketingAnalytics(from, to, utmSource, dataScope));
	}

	@GetMapping("/blog")
	public ApiResponse<DashboardDtos.BlogAnalyticsDto> blog(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to
	) {
		return ApiResponse.ok(adminDashboardService.getBlogAnalytics(from, to));
	}

	@GetMapping("/monitoring")
	public ApiResponse<DashboardDtos.MonitoringDto> monitoring(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) String module,
			@RequestParam(required = false) AuditSeverity severity,
			@RequestParam(required = false) Integer limit
	) {
		return ApiResponse.ok(adminDashboardService.getMonitoring(from, to, module, severity, limit));
	}
}
