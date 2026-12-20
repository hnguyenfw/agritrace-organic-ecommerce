package iostar.vn.settings;

import iostar.vn.common.AuditLog;
import iostar.vn.common.AuditLogRepository;
import iostar.vn.common.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class SystemSettingsServiceTests {

	@Autowired
	private SystemSettingsService systemSettingsService;

	@Autowired
	private SystemSettingRepository systemSettingRepository;

	@Autowired
	private AuditLogRepository auditLogRepository;

	@BeforeEach
	void setUp() {
		auditLogRepository.deleteAll();
		systemSettingRepository.deleteAll();
	}

	@Test
	void ensureDefaultsSeedsAll21KeysAndUpdateWritesAuditLog() {
		systemSettingsService.ensureDefaults();

		Map<String, String> expectedDefaults = Map.ofEntries(
				Map.entry("D1_VNPAY_EXPIRE_MINUTES", "15"),
				Map.entry("D1_QUERYDR_FIRST_MINUTE", "16"),
				Map.entry("D1_QUERYDR_RETRY_MINUTE", "25"),
				Map.entry("D2_FRESH_NEAR_EXPIRY_DAYS", "2"),
				Map.entry("D2_STANDARD_NEAR_EXPIRY_DAYS", "7"),
				Map.entry("D3_TIMEZONE", "Asia/Ho_Chi_Minh"),
				Map.entry("D3_EXPIRY_TIME", "23:59:59"),
				Map.entry("D4_WAREHOUSE_PROVINCE_ID", "202"),
				Map.entry("D4_WAREHOUSE_NAME", "Kho trung tâm TP. Hồ Chí Minh"),
				Map.entry("D4_FRESH_ALLOWED_DISTRICT_IDS",
						"1442,1443,1444,1446,1447,1448,1449,1450,1451,1452,1453,1454,1455,1456,1457,1458,1461,1462,1463,1464,1465,1466,1467,3695"),
				Map.entry("D4_FRESH_FREE_SHIP_THRESHOLD_VND", "399000"),
				Map.entry("D4_FRESH_CUTOFF_HOUR", "18"),
				Map.entry("D5_TEMPLATE_START_TIME", "16:00"),
				Map.entry("D5_TEMPLATE_END_TIME", "20:00"),
				Map.entry("D5_TEMPLATE_DISCOUNT_PERCENT", "30"),
				Map.entry("D5_TEMPLATE_MAX_QTY_PER_USER", "2"),
				Map.entry("D6_FRESH_BUFFER_MINUTES", "240"),
				Map.entry("D6_STANDARD_BUFFER_MINUTES", "1440"),
				Map.entry("D6_FRESH_LEAD_MINUTES", "120"),
				Map.entry("LIMIT_MAX_PENDING_COD", "2"),
				Map.entry("LIMIT_MAX_PENDING_VNPAY", "2")
		);

		assertThat(systemSettingRepository.count()).isEqualTo(21);
		expectedDefaults.forEach((key, expectedValue) ->
				assertThat(systemSettingsService.getString(key))
						.as("Setting key %s", key)
						.isEqualTo(expectedValue)
		);
		assertThat(systemSettingsService.getAllowedFreshDistrictIds()).hasSize(24).contains(1442, 3695);
		assertThat(systemSettingsService.getAllGrouped().keySet())
				.containsExactly("D1", "D2", "D3", "D4", "D5", "D6", "LIMIT");

		// Calling ensureDefaults again is idempotent
		systemSettingsService.ensureDefaults();
		assertThat(systemSettingRepository.count()).isEqualTo(21);

		// Reject negative D1_VNPAY_EXPIRE_MINUTES
		assertThatThrownBy(() -> systemSettingsService.updateSettings(
				Map.of("D1_VNPAY_EXPIRE_MINUTES", "-5"), 99L, "admin@agritrace.vn"))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
		assertThat(systemSettingsService.getInt("D1_VNPAY_EXPIRE_MINUTES")).isEqualTo(15);
		assertThat(auditLogRepository.count()).isZero();

		// Persist valid updates and write 1 AuditLog entry with module "SETTINGS"
		systemSettingsService.updateSettings(
				Map.of(
						"D1_VNPAY_EXPIRE_MINUTES", "20",
						"D1_QUERYDR_FIRST_MINUTE", "21",
						"D1_QUERYDR_RETRY_MINUTE", "30",
						"D4_FRESH_FREE_SHIP_THRESHOLD_VND", "450000"
				),
				99L,
				"admin@agritrace.vn"
		);

		assertThat(systemSettingsService.getInt("D1_VNPAY_EXPIRE_MINUTES")).isEqualTo(20);
		assertThat(systemSettingsService.getLong("D4_FRESH_FREE_SHIP_THRESHOLD_VND")).isEqualTo(450000L);

		List<AuditLog> logs = auditLogRepository.findAll();
		assertThat(logs).hasSize(1);
		AuditLog log = logs.get(0);
		assertThat(log.getModule()).isEqualTo("SETTINGS");
		assertThat(log.getActorUserId()).isEqualTo(99L);
		assertThat(log.getActorEmail()).isEqualTo("admin@agritrace.vn");
		assertThat(log.getDetails()).contains("D1_VNPAY_EXPIRE_MINUTES").contains("20");
	}
}
