package iostar.vn.settings;

import iostar.vn.common.AuditService;
import iostar.vn.common.AuditSeverity;
import iostar.vn.common.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class SystemSettingsService {

	private record SettingDef(String key, String defaultValue, String groupCode, String description) {
	}

	private static final List<String> GROUP_ORDER = List.of("D1", "D2", "D3", "D4", "D5", "D6", "LIMIT");

	private static final List<SettingDef> DEFAULT_DEFINITIONS = List.of(
			new SettingDef("D1_VNPAY_EXPIRE_MINUTES", "15", "D1", "Thời gian hết hạn phiên thanh toán VNPay (phút)"),
			new SettingDef("D1_QUERYDR_FIRST_MINUTE", "16", "D1", "Thời điểm gọi QueryDR lần 1 sau khi tạo giao dịch (phút)"),
			new SettingDef("D1_QUERYDR_RETRY_MINUTE", "25", "D1", "Thời điểm gọi QueryDR lần 2 khi lần 1 gặp lỗi mạng (phút)"),

			new SettingDef("D2_FRESH_NEAR_EXPIRY_DAYS", "2", "D2", "Ngưỡng cận hạn cho nhóm hàng tươi sống FRESH (ngày)"),
			new SettingDef("D2_STANDARD_NEAR_EXPIRY_DAYS", "7", "D2", "Ngưỡng cận hạn cho nhóm hàng tiêu chuẩn STANDARD (ngày)"),

			new SettingDef("D3_TIMEZONE", "Asia/Ho_Chi_Minh", "D3", "Múi giờ chuẩn toàn hệ thống"),
			new SettingDef("D3_EXPIRY_TIME", "23:59:59", "D3", "Giờ hết hạn chuẩn cuối ngày của mỗi lô hàng"),

			new SettingDef("D4_WAREHOUSE_PROVINCE_ID", "202", "D4", "Mã tỉnh/thành phố kho trung tâm GHN (202 = TP. Hồ Chí Minh)"),
			new SettingDef("D4_WAREHOUSE_NAME", "Kho trung tâm TP. Hồ Chí Minh", "D4", "Tên hiển thị kho trung tâm"),
			new SettingDef(
					"D4_FRESH_ALLOWED_DISTRICT_IDS",
					"1442,1443,1444,1446,1447,1448,1449,1450,1451,1452,1453,1454,1455,1456,1457,1458,1461,1462,1463,1464,1465,1466,1467,3695",
					"D4",
					"Danh sách 24 quận/huyện nội thành TP.HCM hỗ trợ giao nhanh hàng tươi sống"
			),
			new SettingDef("D4_FRESH_FREE_SHIP_THRESHOLD_VND", "399000", "D4", "Ngưỡng miễn phí giao nhanh nội thành (VNĐ)"),
			new SettingDef("D4_FRESH_CUTOFF_HOUR", "18", "D4", "Giờ cắt đơn giao trong ngày (UTC+7)"),

			new SettingDef("D5_TEMPLATE_START_TIME", "16:00", "D5", "Giờ bắt đầu mặc định mẫu Flash Sale cận hạn"),
			new SettingDef("D5_TEMPLATE_END_TIME", "20:00", "D5", "Giờ kết thúc mặc định mẫu Flash Sale cận hạn"),
			new SettingDef("D5_TEMPLATE_DISCOUNT_PERCENT", "30", "D5", "Phần trăm giảm giá mặc định mẫu Flash Sale (%)"),
			new SettingDef("D5_TEMPLATE_MAX_QTY_PER_USER", "2", "D5", "Giới hạn số lượng tối đa mỗi khách hàng cho Flash Sale"),

			new SettingDef("D6_FRESH_BUFFER_MINUTES", "240", "D6", "Đệm an toàn BR-175 cho hàng tươi sống FRESH (phút)"),
			new SettingDef("D6_STANDARD_BUFFER_MINUTES", "1440", "D6", "Đệm an toàn BR-175 cho hàng tiêu chuẩn STANDARD (phút)"),
			new SettingDef("D6_FRESH_LEAD_MINUTES", "120", "D6", "Thời gian dự kiến giao nhanh nội thành trước giờ cắt đơn (phút)"),

			new SettingDef("LIMIT_MAX_PENDING_COD", "2", "LIMIT", "Số đơn COD PENDING tối đa trên mỗi tài khoản"),
			new SettingDef("LIMIT_MAX_PENDING_VNPAY", "2", "LIMIT", "Số đơn VNPay PENDING tối đa trên mỗi tài khoản")
	);

	private static final Map<String, SettingDef> DEFINITIONS_BY_KEY = buildDefinitionMap();

	private static final Set<String> POSITIVE_INT_KEYS = Set.of(
			"D1_VNPAY_EXPIRE_MINUTES",
			"D1_QUERYDR_FIRST_MINUTE",
			"D1_QUERYDR_RETRY_MINUTE",
			"D4_WAREHOUSE_PROVINCE_ID",
			"D5_TEMPLATE_MAX_QTY_PER_USER",
			"LIMIT_MAX_PENDING_COD",
			"LIMIT_MAX_PENDING_VNPAY"
	);

	private static final Set<String> NON_NEGATIVE_INT_KEYS = Set.of(
			"D2_FRESH_NEAR_EXPIRY_DAYS",
			"D2_STANDARD_NEAR_EXPIRY_DAYS",
			"D6_FRESH_BUFFER_MINUTES",
			"D6_STANDARD_BUFFER_MINUTES",
			"D6_FRESH_LEAD_MINUTES"
	);

	private final SystemSettingRepository systemSettingRepository;
	private final AuditService auditService;
	private final Clock clock;

	private static Map<String, SettingDef> buildDefinitionMap() {
		Map<String, SettingDef> map = new LinkedHashMap<>();
		for (SettingDef def : DEFAULT_DEFINITIONS) {
			map.put(def.key(), def);
		}
		return map;
	}

	@Transactional
	public void ensureDefaults() {
		LocalDateTime now = LocalDateTime.now(clock);
		List<SystemSetting> toCreate = new ArrayList<>();
		for (SettingDef def : DEFAULT_DEFINITIONS) {
			if (!systemSettingRepository.existsById(def.key())) {
				toCreate.add(SystemSetting.builder()
						.settingKey(def.key())
						.settingValue(def.defaultValue())
						.groupCode(def.groupCode())
						.description(def.description())
						.updatedBy("SYSTEM")
						.updatedAt(now)
						.build());
			}
		}
		if (!toCreate.isEmpty()) {
			systemSettingRepository.saveAll(toCreate);
		}
	}

	@Transactional(readOnly = true)
	public String getString(String key) {
		return systemSettingRepository.findById(key)
				.map(SystemSetting::getSettingValue)
				.orElseGet(() -> {
					SettingDef def = DEFINITIONS_BY_KEY.get(key);
					if (def == null) {
						throw new BusinessException("SETTING_NOT_FOUND", HttpStatus.NOT_FOUND,
								"Không tìm thấy tham số hệ thống: " + key);
					}
					return def.defaultValue();
				});
	}

	@Transactional(readOnly = true)
	public int getInt(String key) {
		String raw = getString(key);
		try {
			return Integer.parseInt(raw.trim());
		} catch (NumberFormatException ex) {
			throw new BusinessException("SETTING_INVALID_INT", HttpStatus.INTERNAL_SERVER_ERROR,
					"Giá trị số nguyên không hợp lệ cho tham số: " + key);
		}
	}

	@Transactional(readOnly = true)
	public long getLong(String key) {
		String raw = getString(key);
		try {
			return Long.parseLong(raw.trim());
		} catch (NumberFormatException ex) {
			throw new BusinessException("SETTING_INVALID_LONG", HttpStatus.INTERNAL_SERVER_ERROR,
					"Giá trị số nguyên dài không hợp lệ cho tham số: " + key);
		}
	}

	@Transactional(readOnly = true)
	public Map<String, List<SystemSetting>> getAllGrouped() {
		Map<String, List<SystemSetting>> grouped = new LinkedHashMap<>();
		for (String group : GROUP_ORDER) {
			grouped.put(group, new ArrayList<>());
		}
		List<SystemSetting> all = systemSettingRepository.findAllByOrderByGroupCodeAscSettingKeyAsc();
		Map<String, SystemSetting> byKey = new LinkedHashMap<>();
		for (SystemSetting setting : all) {
			byKey.put(setting.getSettingKey(), setting);
		}
		for (SettingDef def : DEFAULT_DEFINITIONS) {
			SystemSetting setting = byKey.get(def.key());
			if (setting != null) {
				grouped.computeIfAbsent(setting.getGroupCode(), k -> new ArrayList<>()).add(setting);
			}
		}
		for (SystemSetting setting : all) {
			if (!DEFINITIONS_BY_KEY.containsKey(setting.getSettingKey())) {
				grouped.computeIfAbsent(setting.getGroupCode(), k -> new ArrayList<>()).add(setting);
			}
		}
		return grouped;
	}

	@Transactional(readOnly = true)
	public Set<Integer> getAllowedFreshDistrictIds() {
		String csv = getString("D4_FRESH_ALLOWED_DISTRICT_IDS");
		Set<Integer> ids = new LinkedHashSet<>();
		if (csv == null || csv.isBlank()) {
			return ids;
		}
		Arrays.stream(csv.split(","))
				.map(String::trim)
				.filter(s -> !s.isEmpty())
				.map(Integer::parseInt)
				.forEach(ids::add);
		return ids;
	}

	@Transactional
	public void updateSettings(Map<String, String> updates, Long actorUserId, String actorEmail) {
		if (updates == null || updates.isEmpty()) {
			return;
		}
		ensureDefaults();

		// Validate all entries before mutating database state
		Map<String, String> normalized = new LinkedHashMap<>();
		for (Map.Entry<String, String> entry : updates.entrySet()) {
			String key = entry.getKey();
			if (!DEFINITIONS_BY_KEY.containsKey(key)) {
				throw new BusinessException("SETTING_UNKNOWN", HttpStatus.BAD_REQUEST,
						"Tham số hệ thống không hợp lệ: " + key);
			}
			String value = entry.getValue() != null ? entry.getValue().trim() : "";
			validateSettingValue(key, value);
			normalized.put(key, value);
		}

		LocalDateTime now = LocalDateTime.now(clock);
		String actorLabel = (actorEmail != null && !actorEmail.isBlank()) ? actorEmail : "SYSTEM";
		List<String> changes = new ArrayList<>();

		for (Map.Entry<String, String> entry : normalized.entrySet()) {
			SystemSetting setting = systemSettingRepository.findById(entry.getKey())
					.orElseThrow(() -> new BusinessException("SETTING_NOT_FOUND", HttpStatus.NOT_FOUND,
							"Không tìm thấy tham số hệ thống: " + entry.getKey()));
			String oldValue = setting.getSettingValue();
			String newValue = entry.getValue();
			if (!oldValue.equals(newValue)) {
				setting.setSettingValue(newValue);
				setting.setUpdatedBy(actorLabel);
				setting.setUpdatedAt(now);
				systemSettingRepository.save(setting);
				changes.add(entry.getKey() + ": " + oldValue + " -> " + newValue);
			}
		}

		if (!changes.isEmpty()) {
			auditService.record(
					actorUserId,
					actorEmail,
					"SETTINGS",
					"UPDATE_SETTINGS",
					"system_settings",
					AuditSeverity.INFO,
					String.join("; ", changes)
			);
		}
	}

	private void validateSettingValue(String key, String value) {
		if (value.isEmpty()) {
			throw new BusinessException("SETTING_EMPTY", HttpStatus.BAD_REQUEST,
					"Giá trị tham số không được để trống: " + key);
		}
		if (POSITIVE_INT_KEYS.contains(key)) {
			int parsed = parseIntStrict(key, value);
			if (parsed <= 0) {
				throw new BusinessException("SETTING_INVALID_VALUE", HttpStatus.BAD_REQUEST,
						"Tham số " + key + " phải là số nguyên dương (> 0)");
			}
			return;
		}
		if (NON_NEGATIVE_INT_KEYS.contains(key)) {
			int parsed = parseIntStrict(key, value);
			if (parsed < 0) {
				throw new BusinessException("SETTING_INVALID_VALUE", HttpStatus.BAD_REQUEST,
						"Tham số " + key + " không được âm (>= 0)");
			}
			return;
		}
		switch (key) {
			case "D4_FRESH_FREE_SHIP_THRESHOLD_VND" -> {
				long parsed = parseLongStrict(key, value);
				if (parsed < 0) {
					throw new BusinessException("SETTING_INVALID_VALUE", HttpStatus.BAD_REQUEST,
							"Ngưỡng miễn phí vận chuyển không được âm");
				}
			}
			case "D4_FRESH_CUTOFF_HOUR" -> {
				int hour = parseIntStrict(key, value);
				if (hour < 0 || hour > 23) {
					throw new BusinessException("SETTING_INVALID_VALUE", HttpStatus.BAD_REQUEST,
							"Giờ cắt đơn phải trong khoảng 0 đến 23");
				}
			}
			case "D5_TEMPLATE_DISCOUNT_PERCENT" -> {
				int percent = parseIntStrict(key, value);
				if (percent < 1 || percent > 90) {
					throw new BusinessException("SETTING_INVALID_VALUE", HttpStatus.BAD_REQUEST,
							"Phần trăm giảm giá phải trong khoảng 1 đến 90");
				}
			}
			case "D3_TIMEZONE" -> {
				try {
					ZoneId.of(value);
				} catch (Exception ex) {
					throw new BusinessException("SETTING_INVALID_VALUE", HttpStatus.BAD_REQUEST,
							"Múi giờ không hợp lệ: " + value);
				}
			}
			case "D3_EXPIRY_TIME", "D5_TEMPLATE_START_TIME", "D5_TEMPLATE_END_TIME" -> {
				try {
					LocalTime.parse(value);
				} catch (DateTimeParseException ex) {
					throw new BusinessException("SETTING_INVALID_VALUE", HttpStatus.BAD_REQUEST,
							"Định dạng thời gian không hợp lệ cho " + key + ": " + value);
				}
			}
			case "D4_FRESH_ALLOWED_DISTRICT_IDS" -> {
				String[] tokens = value.split(",");
				int count = 0;
				for (String token : tokens) {
					String trimmed = token.trim();
					if (trimmed.isEmpty()) {
						continue;
					}
					int districtId = parseIntStrict(key, trimmed);
					if (districtId <= 0) {
						throw new BusinessException("SETTING_INVALID_VALUE", HttpStatus.BAD_REQUEST,
								"Mã quận/huyện phải là số nguyên dương: " + trimmed);
					}
					count++;
				}
				if (count == 0) {
					throw new BusinessException("SETTING_INVALID_VALUE", HttpStatus.BAD_REQUEST,
							"Danh sách quận/huyện nội thành không được để trống");
				}
			}
			default -> {
				// String settings like D4_WAREHOUSE_NAME validated non-empty above
			}
		}
	}

	private int parseIntStrict(String key, String value) {
		try {
			return Integer.parseInt(value);
		} catch (NumberFormatException ex) {
			throw new BusinessException("SETTING_INVALID_VALUE", HttpStatus.BAD_REQUEST,
					"Tham số " + key + " phải là số nguyên hợp lệ");
		}
	}

	private long parseLongStrict(String key, String value) {
		try {
			return Long.parseLong(value);
		} catch (NumberFormatException ex) {
			throw new BusinessException("SETTING_INVALID_VALUE", HttpStatus.BAD_REQUEST,
					"Tham số " + key + " phải là số hợp lệ");
		}
	}
}
