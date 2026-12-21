package iostar.vn.dashboard;

import iostar.vn.common.ApiResponse;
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
			@RequestParam(required = false) Long categoryId
	) {
		return ApiResponse.ok(adminDashboardService.getSummary(from, to, categoryId));
	}

	@GetMapping("/charts")
	public ApiResponse<DashboardDtos.ChartsDto> charts(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(defaultValue = "DAY") String granularity,
			@RequestParam(required = false) Long categoryId
	) {
		return ApiResponse.ok(adminDashboardService.getCharts(from, to, granularity, categoryId));
	}

	@GetMapping("/alerts")
	public ApiResponse<DashboardDtos.AlertsDto> alerts() {
		return ApiResponse.ok(adminDashboardService.getAlerts());
	}
}
