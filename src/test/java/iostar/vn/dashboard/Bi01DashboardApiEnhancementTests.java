package iostar.vn.dashboard;

import iostar.vn.auth.CustomUserDetails;
import iostar.vn.auth.UserRepository;
import iostar.vn.catalog.DeliveryGroup;
import iostar.vn.common.AuditLog;
import iostar.vn.common.AuditLogRepository;
import iostar.vn.common.AuditSeverity;
import iostar.vn.order.Order;
import iostar.vn.order.OrderRepository;
import iostar.vn.order.OrderStatus;
import iostar.vn.order.PaymentMethod;
import iostar.vn.seed.DataSeeder;
import iostar.vn.shipping.DeliveryMode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
		"agritrace.seed.enabled=false",
		"spring.datasource.url=jdbc:h2:mem:agritrace_bi01;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;TIME ZONE=+07:00"
})
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class Bi01DashboardApiEnhancementTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private DataSeeder dataSeeder;

	@Autowired
	private AdminDashboardService adminDashboardService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private OrderRepository orderRepository;

	@Autowired
	private AuditLogRepository auditLogRepository;

	@Autowired
	private Clock clock;

	private CustomUserDetails adminPrincipal;
	private CustomUserDetails customerPrincipal;

	@BeforeAll
	void seedSixMonthDataset() {
		dataSeeder.seedLoadDatasetIfNeeded();
		adminPrincipal = CustomUserDetails.from(
				userRepository.findByEmailIgnoreCase(DataSeeder.ADMIN_EMAIL).orElseThrow());
		customerPrincipal = CustomUserDetails.from(
				userRepository.findByEmailIgnoreCase(DataSeeder.USER_EMAIL).orElseThrow());

		LocalDateTime now = LocalDateTime.now(clock);
		auditLogRepository.saveAll(List.of(
				AuditLog.builder()
						.actorEmail(DataSeeder.ADMIN_EMAIL)
						.module("SECURITY")
						.action("LOGIN_LOCKOUT")
						.targetRef("user@example.com")
						.severity(AuditSeverity.CRITICAL)
						.details("Tài khoản vượt ngưỡng sai mật khẩu")
						.createdAt(now.minusHours(3))
						.build(),
				AuditLog.builder()
						.actorEmail(DataSeeder.ADMIN_EMAIL)
						.module("PAYMENT")
						.action("VNPAY_RECON_ESCALATED")
						.targetRef(DataSeeder.RECON_DEMO_TXN_REF)
						.severity(AuditSeverity.WARNING)
						.details("Chuyển giao dịch vào hàng đợi đối soát thủ công")
						.createdAt(now.minusHours(2))
						.build(),
				AuditLog.builder()
						.actorEmail(DataSeeder.ADMIN_EMAIL)
						.module("INVENTORY")
						.action("BATCH_ADJUSTMENT")
						.targetRef("ADJ-SEED-001")
						.severity(AuditSeverity.INFO)
						.details("Ghi nhận phiếu điều chỉnh tồn kho")
						.createdAt(now.minusHours(1))
						.build()
		));
	}

	@Test
	void extendedDashboardEndpointsRequireAdminRole() throws Exception {
		String[] endpoints = {
				"/api/admin/dashboard/summary",
				"/api/admin/dashboard/charts",
				"/api/admin/dashboard/alerts",
				"/api/admin/dashboard/filters",
				"/api/admin/dashboard/lifecycle",
				"/api/admin/dashboard/geography",
				"/api/admin/dashboard/funnel",
				"/api/admin/dashboard/blog",
				"/api/admin/dashboard/monitoring"
		};

		for (String endpoint : endpoints) {
			mockMvc.perform(get(endpoint).with(user(customerPrincipal)))
					.andExpect(status().isForbidden());
			mockMvc.perform(get(endpoint).with(user(adminPrincipal)))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.success").value(true));
		}
	}

	@Test
	void summaryExtendedFiltersMatchDatabaseAndKeepKpi004TimeIndependent() {
		LocalDate today = LocalDate.now(clock);
		LocalDate from = today.minusDays(179);
		LocalDateTime start = from.atStartOfDay();
		LocalDateTime endExclusive = today.plusDays(1).atStartOfDay();

		DashboardDtos.SummaryDto full = adminDashboardService.getSummary(from, today, null);
		DashboardDtos.SummaryDto vnpayOnly = adminDashboardService.getSummary(
				from, today, null, PaymentMethod.VNPAY, null, null);
		DashboardDtos.SummaryDto freshSameDay = adminDashboardService.getSummary(
				from, today, null, null, DeliveryMode.FRESH_SAME_DAY, "TP. Hồ Chí Minh");

		List<Order> allOrders = orderRepository.findAll();
		long expectedVnpayRevenue = allOrders.stream()
				.filter(o -> o.getOrderStatus() == OrderStatus.COMPLETED
						&& o.getPaymentMethod() == PaymentMethod.VNPAY
						&& o.getCompletedAt() != null
						&& !o.getCompletedAt().isBefore(start)
						&& o.getCompletedAt().isBefore(endExclusive))
				.mapToLong(Order::getSubtotalVnd)
				.sum();
		long expectedVnpayTotal = allOrders.stream()
				.filter(o -> o.getPaymentMethod() == PaymentMethod.VNPAY
						&& !o.getCreatedAt().isBefore(start)
						&& o.getCreatedAt().isBefore(endExclusive))
				.count();
		long expectedFreshSameDayRevenue = allOrders.stream()
				.filter(o -> o.getOrderStatus() == OrderStatus.COMPLETED
						&& o.getDeliveryMode() == DeliveryMode.FRESH_SAME_DAY
						&& "TP. Hồ Chí Minh".equalsIgnoreCase(o.getProvinceName())
						&& o.getCompletedAt() != null
						&& !o.getCompletedAt().isBefore(start)
						&& o.getCompletedAt().isBefore(endExclusive))
				.mapToLong(Order::getSubtotalVnd)
				.sum();

		assertThat(vnpayOnly.kpi001NetRevenueVnd()).isEqualTo(expectedVnpayRevenue);
		assertThat(vnpayOnly.kpi002TotalOrders()).isEqualTo(expectedVnpayTotal);
		assertThat(freshSameDay.kpi001NetRevenueVnd()).isEqualTo(expectedFreshSameDayRevenue);

		// KPI-004 must remain identical across different date filters
		DashboardDtos.SummaryDto last7Days = adminDashboardService.getSummary(today.minusDays(6), today, null);
		assertThat(last7Days.kpi004OnHandQty()).isEqualTo(full.kpi004OnHandQty());
		assertThat(last7Days.kpi004FreeQty()).isEqualTo(full.kpi004FreeQty());
		assertThat(last7Days.kpi004NearExpiryBatches()).isEqualTo(full.kpi004NearExpiryBatches());
		assertThat(last7Days.kpi004ExpiredUndisposedBatches()).isEqualTo(full.kpi004ExpiredUndisposedBatches());
	}

	@Test
	void lifecycleGeographyFunnelBlogMonitoringAndFiltersReturnAccurateAggregates() {
		LocalDate today = LocalDate.now(clock);
		LocalDate from = today.minusDays(179);

		DashboardDtos.SummaryDto summary = adminDashboardService.getSummary(from, today, null);

		// 1. Filters
		DashboardDtos.FilterOptionsDto filters = adminDashboardService.getFilterOptions();
		assertThat(filters.categories()).hasSize(5);
		assertThat(filters.farms()).hasSize(6);
		assertThat(filters.provinces()).contains("TP. Hồ Chí Minh");
		assertThat(filters.paymentMethods()).contains("COD", "VNPAY");
		assertThat(filters.auditModules()).contains("SECURITY", "PAYMENT", "INVENTORY");

		// 2. Lifecycle
		DashboardDtos.LifecycleDto lifecycle = adminDashboardService.getLifecycle(from, today, null, null);
		long lifecycleOrderSum = lifecycle.orderLifecycle().stream()
				.mapToLong(DashboardDtos.OrderStatusLifecycleItem::orderCount).sum();
		long lifecycleRevenueSum = lifecycle.orderLifecycle().stream()
				.mapToLong(DashboardDtos.OrderStatusLifecycleItem::netRevenueVnd).sum();
		long lifecycleBatchSum = lifecycle.batchLifecycle().stream()
				.mapToLong(DashboardDtos.BatchLifecycleItem::batchCount).sum();
		assertThat(lifecycleOrderSum).isEqualTo(DataSeeder.LOAD_TARGET_ORDERS);
		assertThat(lifecycleRevenueSum).isEqualTo(summary.kpi001NetRevenueVnd());
		assertThat(lifecycle.averageFulfillmentHours()).isNotNull().isPositive();
		assertThat(lifecycleBatchSum).isEqualTo(DataSeeder.LOAD_TARGET_BATCHES);
		assertThat(lifecycle.expiryAgingBuckets()).containsKeys("EXPIRED", "0_2_DAYS", "3_7_DAYS", "8_30_DAYS", "OVER_30_DAYS");

		// Batch lifecycle ignores date window (current snapshot)
		DashboardDtos.LifecycleDto shortLifecycle = adminDashboardService.getLifecycle(
				today.minusDays(6), today, null, DeliveryGroup.FRESH);
		assertThat(shortLifecycle.batchLifecycle().stream().mapToLong(DashboardDtos.BatchLifecycleItem::batchCount).sum())
				.isPositive()
				.isLessThan(DataSeeder.LOAD_TARGET_BATCHES);

		// 3. Geography
		DashboardDtos.GeographyDto geo = adminDashboardService.getGeography(from, today, null);
		assertThat(geo.demandByProvince()).isNotEmpty();
		assertThat(geo.demandByProvince().stream().mapToLong(DashboardDtos.ProvinceDemandItem::totalOrders).sum())
				.isEqualTo(DataSeeder.LOAD_TARGET_ORDERS);
		assertThat(geo.demandByProvince().stream().mapToLong(DashboardDtos.ProvinceDemandItem::netRevenueVnd).sum())
				.isEqualTo(summary.kpi001NetRevenueVnd());
		assertThat(geo.supplyByFarmProvince()).isNotEmpty();
		assertThat(geo.supplyByFarmProvince().stream().mapToLong(DashboardDtos.ProvinceSupplyItem::onHandQty).sum())
				.isEqualTo(summary.kpi004OnHandQty());
		assertThat(geo.supplyByFarmProvince().stream().mapToLong(DashboardDtos.ProvinceSupplyItem::freeQty).sum())
				.isEqualTo(summary.kpi004FreeQty());

		// 4. Funnel
		DashboardDtos.FunnelDto funnel = adminDashboardService.getFunnel(from, today, null);
		assertThat(funnel.behavioralDataAvailable()).isFalse();
		assertThat(funnel.stages()).hasSize(4);
		assertThat(funnel.stages().get(0).count()).isEqualTo(DataSeeder.LOAD_TARGET_ORDERS);
		assertThat(funnel.stages().get(0).count()).isGreaterThanOrEqualTo(funnel.stages().get(1).count());
		assertThat(funnel.stages().get(1).count()).isGreaterThanOrEqualTo(funnel.stages().get(2).count());
		assertThat(funnel.stages().get(2).count()).isGreaterThanOrEqualTo(funnel.stages().get(3).count());
		assertThat(funnel.stages().get(3).count()).isEqualTo(summary.kpi002CompletedOrders());
		assertThat(funnel.saleTypeBreakdown().stream().mapToLong(DashboardDtos.SaleTypeBreakdownItem::netRevenueVnd).sum())
				.isEqualTo(summary.kpi001NetRevenueVnd());

		// 5. Blog analytics
		DashboardDtos.BlogAnalyticsDto blog = adminDashboardService.getBlogAnalytics(from, today);
		assertThat(blog.moduleAvailable()).isTrue();
		assertThat(blog.totalPosts()).isGreaterThanOrEqualTo(0L);

		// 6. Monitoring
		DashboardDtos.MonitoringDto monitoring = adminDashboardService.getMonitoring(from, today, null, null, 20);
		assertThat(monitoring.extendedSecurityAuditReady()).isTrue();
		assertThat(monitoring.totalAuditEvents()).isGreaterThanOrEqualTo(3L);
		assertThat(monitoring.criticalCount()).isGreaterThanOrEqualTo(1L);
		assertThat(monitoring.warnCount()).isGreaterThanOrEqualTo(1L);
		assertThat(monitoring.reconciliationQueueCount()).isGreaterThanOrEqualTo(1L);
		assertThat(monitoring.recalledBatchCount()).isGreaterThanOrEqualTo(1L);

		DashboardDtos.MonitoringDto criticalOnly = adminDashboardService.getMonitoring(
				from, today, "SECURITY", AuditSeverity.CRITICAL, 10);
		assertThat(criticalOnly.recentLogs()).isNotEmpty();
		assertThat(criticalOnly.recentLogs()).allSatisfy(log -> {
			assertThat(log.module()).isEqualToIgnoringCase("SECURITY");
			assertThat(log.severity()).isEqualTo(AuditSeverity.CRITICAL.name());
		});
	}

	@Test
	void sixMonthExtendedDashboardEndpointsMeetP95UnderTwoSeconds() throws Exception {
		LocalDate today = LocalDate.now(clock);
		LocalDate from = today.minusDays(179);

		// Warmup
		mockMvc.perform(get("/api/admin/dashboard/summary")
				.param("from", from.toString()).param("to", today.toString())
				.with(user(adminPrincipal))).andExpect(status().isOk());
		mockMvc.perform(get("/api/admin/dashboard/lifecycle")
				.param("from", from.toString()).param("to", today.toString())
				.with(user(adminPrincipal))).andExpect(status().isOk());

		List<Long> timings = new ArrayList<>();
		for (int i = 0; i < 3; i++) {
			timings.add(measureMs(() -> mockMvc.perform(get("/api/admin/dashboard/summary")
					.param("from", from.toString()).param("to", today.toString())
					.with(user(adminPrincipal))).andExpect(status().isOk())));
			timings.add(measureMs(() -> mockMvc.perform(get("/api/admin/dashboard/charts")
					.param("from", from.toString()).param("to", today.toString()).param("granularity", "MONTH")
					.with(user(adminPrincipal))).andExpect(status().isOk())));
			timings.add(measureMs(() -> mockMvc.perform(get("/api/admin/dashboard/alerts")
					.with(user(adminPrincipal))).andExpect(status().isOk())));
			timings.add(measureMs(() -> mockMvc.perform(get("/api/admin/dashboard/filters")
					.with(user(adminPrincipal))).andExpect(status().isOk())));
			timings.add(measureMs(() -> mockMvc.perform(get("/api/admin/dashboard/lifecycle")
					.param("from", from.toString()).param("to", today.toString())
					.with(user(adminPrincipal))).andExpect(status().isOk())));
			timings.add(measureMs(() -> mockMvc.perform(get("/api/admin/dashboard/geography")
					.param("from", from.toString()).param("to", today.toString())
					.with(user(adminPrincipal))).andExpect(status().isOk())));
			timings.add(measureMs(() -> mockMvc.perform(get("/api/admin/dashboard/funnel")
					.param("from", from.toString()).param("to", today.toString())
					.with(user(adminPrincipal))).andExpect(status().isOk())));
			timings.add(measureMs(() -> mockMvc.perform(get("/api/admin/dashboard/blog")
					.param("from", from.toString()).param("to", today.toString())
					.with(user(adminPrincipal))).andExpect(status().isOk())));
			timings.add(measureMs(() -> mockMvc.perform(get("/api/admin/dashboard/monitoring")
					.param("from", from.toString()).param("to", today.toString())
					.with(user(adminPrincipal))).andExpect(status().isOk())));
		}

		long p50 = percentile(timings, 50);
		long p95 = percentile(timings, 95);
		long max = Collections.max(timings);
		System.out.printf("[BI-01 NFR] All 9 Dashboard APIs (27 req, 6m 70SP/180Lot/400Ord): p50=%dms p95=%dms max=%dms (limit <2000ms)%n",
				p50, p95, max);

		assertThat(p95).as("BI-01 6-month Dashboard API p95 must be < 2000ms").isLessThan(2000L);
	}

	@Test
	void monitoringRedactsSensitiveDataAtReadTime() {
		LocalDate today = LocalDate.now(clock);
		LocalDateTime now = LocalDateTime.now(clock);
		AuditLog raw = auditLogRepository.saveAndFlush(AuditLog.builder()
				.actorEmail(DataSeeder.ADMIN_EMAIL)
				.module("SECURITY_SANITIZE_TEST")
				.action("RAW_DEBUG")
				.targetRef("token=RawToken999")
				.severity(AuditSeverity.CRITICAL)
				.details("password=RawLeak123")
				.createdAt(now)
				.build());
		try {
			DashboardDtos.MonitoringDto monitoring = adminDashboardService.getMonitoring(
					today.minusDays(1), today, "SECURITY_SANITIZE_TEST", null, 10);
			assertThat(monitoring.extendedSecurityAuditReady()).isTrue();
			assertThat(monitoring.recentLogs()).hasSize(1);
			DashboardDtos.AuditLogItem item = monitoring.recentLogs().get(0);
			assertThat(item.targetRef()).contains("[REDACTED]").doesNotContain("RawToken999");
			assertThat(item.details()).contains("[REDACTED]").doesNotContain("RawLeak123");
		} finally {
			auditLogRepository.deleteById(raw.getId());
		}
	}

	@FunctionalInterface
	private interface CheckedRunnable {
		void run() throws Exception;
	}

	private static long measureMs(CheckedRunnable task) throws Exception {
		long start = System.nanoTime();
		task.run();
		return (System.nanoTime() - start) / 1_000_000L;
	}

	private static long percentile(List<Long> values, int p) {
		List<Long> sorted = new ArrayList<>(values);
		Collections.sort(sorted);
		int index = (int) Math.ceil((p / 100.0) * sorted.size()) - 1;
		index = Math.max(0, Math.min(sorted.size() - 1, index));
		return sorted.get(index);
	}
}
