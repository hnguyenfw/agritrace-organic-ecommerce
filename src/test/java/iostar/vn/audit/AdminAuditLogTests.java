package iostar.vn.audit;

import iostar.vn.auth.AuthService;
import iostar.vn.auth.CustomUserDetails;
import iostar.vn.auth.User;
import iostar.vn.common.AuditLog;
import iostar.vn.common.AuditLogRepository;
import iostar.vn.common.AuditService;
import iostar.vn.common.AuditSeverity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AdminAuditLogTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private AuthService authService;

	@Autowired
	private AuditService auditService;

	@Autowired
	private AuditLogRepository auditLogRepository;

	@Autowired
	private Clock clock;

	private CustomUserDetails adminPrincipal;
	private CustomUserDetails customerPrincipal;
	private LocalDate today;

	@BeforeEach
	void setUp() {
		auditLogRepository.deleteAll();
		String suffix = UUID.randomUUID().toString().substring(0, 6);
		User admin = authService.createAdminUser(
				"Admin Audit", "admin-audit-" + suffix + "@agritrace.vn", "Admin@123", null, "SYSTEM");
		User customer = authService.register(
				"Customer Audit", "cust-audit-" + suffix + "@agritrace.vn", "User@123", "User@123");
		adminPrincipal = CustomUserDetails.from(admin);
		customerPrincipal = CustomUserDetails.from(customer);
		today = LocalDate.now(clock);
		auditLogRepository.deleteAll();
	}

	@Test
	void customerAndGuestAreRejectedAndAccessDeniedIsAudited() throws Exception {
		// Guest -> 401 on API
		mockMvc.perform(get("/api/admin/audit-logs"))
				.andExpect(status().isUnauthorized());

		// Customer -> 403 on all audit endpoints
		mockMvc.perform(get("/api/admin/audit-logs").with(user(customerPrincipal)))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/admin/audit-logs/summary").with(user(customerPrincipal)))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/admin/audit-logs/filters").with(user(customerPrincipal)))
				.andExpect(status().isForbidden());

		assertThat(auditLogRepository.findByModuleOrderByCreatedAtDesc("AUTH"))
				.anySatisfy(log -> {
					assertThat(log.getAction()).isEqualTo("ACCESS_DENIED");
					assertThat(log.getSeverity()).isEqualTo(AuditSeverity.WARNING);
					assertThat(log.getActorEmail()).isEqualTo(customerPrincipal.getEmail());
				});
	}

	@Test
	void auditLogsAreAppendOnlyWithNoModifyOrDeleteEndpoints() throws Exception {
		AuditLog saved = auditService.record(
				adminPrincipal.getId(), adminPrincipal.getEmail(),
				"SETTINGS", "UPDATE_SETTINGS", "D1_VNPAY_EXPIRE_MINUTES",
				AuditSeverity.INFO, "Updated D1 from 15 to 20"
		);

		mockMvc.perform(put("/api/admin/audit-logs/" + saved.getId())
						.with(csrf()).with(user(adminPrincipal)))
				.andExpect(status().isMethodNotAllowed());
		mockMvc.perform(delete("/api/admin/audit-logs/" + saved.getId())
						.with(csrf()).with(user(adminPrincipal)))
				.andExpect(status().isMethodNotAllowed());
		mockMvc.perform(post("/api/admin/audit-logs")
						.with(csrf()).with(user(adminPrincipal)))
				.andExpect(status().isMethodNotAllowed());

		assertThat(auditLogRepository.findById(saved.getId())).isPresent();
	}

	@Test
	void secretsAndTokensAreRedactedInDatabaseAndApiResponses() throws Exception {
		AuditLog saved = auditService.record(
				adminPrincipal.getId(),
				adminPrincipal.getEmail(),
				"AUTH",
				"PASSWORD_RESET_DEBUG",
				"token=superSecretResetToken999",
				AuditSeverity.WARNING,
				"password=PlainPassword123, api_key=sk-live-98765, Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.payload.sig, vnp_SecureHash=abcdef123456"
		);

		assertThat(saved.getTargetRef()).doesNotContain("superSecretResetToken999").contains("[REDACTED]");
		assertThat(saved.getDetails())
				.doesNotContain("PlainPassword123")
				.doesNotContain("sk-live-98765")
				.doesNotContain("eyJhbGciOiJIUzI1NiJ9")
				.doesNotContain("abcdef123456")
				.contains("[REDACTED]");

		mockMvc.perform(get("/api/admin/audit-logs/" + saved.getId()).with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.details").value(org.hamcrest.Matchers.not(
						org.hamcrest.Matchers.containsString("PlainPassword123"))))
				.andExpect(jsonPath("$.data.details").value(org.hamcrest.Matchers.containsString("[REDACTED]")));
	}

	@Test
	void failedLoginRecordsAuthFailureAuditWithoutLeakingPassword() throws Exception {
		mockMvc.perform(post("/dang-nhap")
						.with(csrf())
						.param("email", customerPrincipal.getEmail())
						.param("password", "WrongSecretPass999!"))
				.andExpect(status().is3xxRedirection());

		assertThat(auditLogRepository.findByModuleOrderByCreatedAtDesc("AUTH"))
				.anySatisfy(log -> {
					assertThat(log.getAction()).isEqualTo("LOGIN_FAIL");
					assertThat(log.getSeverity()).isEqualTo(AuditSeverity.WARNING);
					assertThat(log.getActorEmail()).isEqualTo(customerPrincipal.getEmail());
					assertThat(log.getDetails()).doesNotContain("WrongSecretPass999!");
				});
	}

	@Test
	void paginationFiltersAndPaymentFailedVsReconciliationSummaryWorkAccurately() throws Exception {
		LocalDateTime now = LocalDateTime.now(clock);

		// 1. Auth failure
		auditService.record(null, "attacker@example.com", "AUTH", "LOGIN_FAIL",
				"attacker@example.com", AuditSeverity.WARNING, "Sai mật khẩu");
		// 2. Settings change
		auditService.record(adminPrincipal.getId(), adminPrincipal.getEmail(), "SETTINGS", "UPDATE_SETTINGS",
				"D2_FRESH_NEAR_EXPIRY_DAYS", AuditSeverity.INFO, "Đổi ngưỡng cận hạn FRESH");
		// 3. Inventory adjustment
		auditService.record(adminPrincipal.getId(), adminPrincipal.getEmail(), "INVENTORY", "STOCK_ADJUSTMENT",
				"ADJ-001", AuditSeverity.WARNING, "Điều chỉnh DAMAGED -2 gói");
		// 4. Payment FAILED (normal failure)
		auditService.record(null, "VNPAY_IPN", "PAYMENT", "VNPAY_IPN_FAILED",
				"VNP-FAIL-001", AuditSeverity.WARNING, "Khách hủy giao dịch trên cổng VNPay");
		// 5. Payment RECONCILIATION (critical mismatch)
		auditService.record(null, "VNPAY_IPN", "PAYMENT", "VNPAY_IPN_AMOUNT_MISMATCH",
				"VNP-RECON-001", AuditSeverity.CRITICAL, "Lệch số tiền callback VNPay");
		// 6. Older log outside today's window
		auditLogRepository.save(AuditLog.builder()
				.actorEmail(adminPrincipal.getEmail())
				.module("INVENTORY")
				.action("IMPORT_BATCH")
				.targetRef("LOT-OLD-001")
				.severity(AuditSeverity.INFO)
				.details("Lô nhập từ 10 ngày trước")
				.createdAt(now.minusDays(10))
				.build());

		// Paginated list (page 0, size 2) for today only -> 5 total items
		mockMvc.perform(get("/api/admin/audit-logs")
						.param("from", today.toString())
						.param("to", today.toString())
						.param("page", "0")
						.param("size", "2")
						.with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(5))
				.andExpect(jsonPath("$.data.totalPages").value(3))
				.andExpect(jsonPath("$.data.items.length()").value(2))
				.andExpect(jsonPath("$.data.hasNext").value(true));

		// Filter paymentCategory = PAYMENT_FAILED -> only VNP-FAIL-001
		mockMvc.perform(get("/api/admin/audit-logs")
						.param("paymentCategory", "PAYMENT_FAILED")
						.with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.items[0].action").value("VNPAY_IPN_FAILED"))
				.andExpect(jsonPath("$.data.items[0].paymentCategory").value("PAYMENT_FAILED"));

		// Filter paymentCategory = PAYMENT_RECONCILIATION -> only VNP-RECON-001
		mockMvc.perform(get("/api/admin/audit-logs")
						.param("paymentCategory", "PAYMENT_RECONCILIATION")
						.with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.items[0].action").value("VNPAY_IPN_AMOUNT_MISMATCH"))
				.andExpect(jsonPath("$.data.items[0].paymentCategory").value("PAYMENT_RECONCILIATION"));

		// Filter by actor + severity
		mockMvc.perform(get("/api/admin/audit-logs")
						.param("actor", "attacker@example.com")
						.param("severity", "WARNING")
						.with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.items[0].action").value("LOGIN_FAIL"));

		// Summary distinguishes paymentFailed vs paymentReconciliation
		mockMvc.perform(get("/api/admin/audit-logs/summary")
						.param("from", today.toString())
						.param("to", today.toString())
						.with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalEvents").value(5))
				.andExpect(jsonPath("$.data.authFailureCount").value(1))
				.andExpect(jsonPath("$.data.settingsChangeCount").value(1))
				.andExpect(jsonPath("$.data.inventoryEventCount").value(1))
				.andExpect(jsonPath("$.data.paymentFailedCount").value(1))
				.andExpect(jsonPath("$.data.paymentReconciliationCount").value(1))
				.andExpect(jsonPath("$.data.criticalCount").value(1));

		// Filters endpoint
		mockMvc.perform(get("/api/admin/audit-logs/filters").with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.modules").isArray())
				.andExpect(jsonPath("$.data.paymentCategories.length()").value(2));

		// Invalid date range -> 400
		mockMvc.perform(get("/api/admin/audit-logs")
						.param("from", today.toString())
						.param("to", today.minusDays(1).toString())
						.with(user(adminPrincipal)))
				.andExpect(status().isBadRequest());
	}

	@Test
	void lockUserAndVnpayQueryDrReconcileAreCountedAndFiltered() throws Exception {
		auditService.record(adminPrincipal.getId(), adminPrincipal.getEmail(), "AUTH", "LOCK_USER",
				"user:" + customerPrincipal.getId(), AuditSeverity.WARNING, "Khóa tài khoản vi phạm");
		auditService.record(null, "SYSTEM_JOB", "PAYMENT", "VNPAY_QUERYDR_RECONCILE",
				"txn:VNP-QDR-001", AuditSeverity.CRITICAL, "Đối soát QueryDR lỗi mạng lần 2");

		mockMvc.perform(get("/api/admin/audit-logs")
						.param("paymentCategory", "PAYMENT_RECONCILIATION")
						.with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.items[0].action").value("VNPAY_QUERYDR_RECONCILE"))
				.andExpect(jsonPath("$.data.items[0].paymentCategory").value("PAYMENT_RECONCILIATION"));

		mockMvc.perform(get("/api/admin/audit-logs/summary")
						.param("from", today.toString())
						.param("to", today.toString())
						.with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.authFailureCount").value(1))
				.andExpect(jsonPath("$.data.paymentReconciliationCount").value(1));
	}
}
