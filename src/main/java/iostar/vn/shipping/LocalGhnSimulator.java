package iostar.vn.shipping;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
@ConditionalOnProperty(prefix = "agritrace.ghn", name = "mode", havingValue = "simulator", matchIfMissing = true)
@RequiredArgsConstructor
public class LocalGhnSimulator implements ShippingGateway {

	private static final int PROVINCE_HCM = 202;
	private static final int PROVINCE_HANOI = 201;
	private static final int PROVINCE_DANANG = 203;
	private static final int PROVINCE_BINH_DUONG = 205;
	private static final int PROVINCE_DONG_NAI = 207;
	private static final int PROVINCE_LAM_DONG = 208;
	private static final int PROVINCE_CAN_THO = 220;

	private static final int WEIGHT_FREE_LIMIT_GRAMS = 3_000;
	private static final long WEIGHT_SURCHARGE_PER_KG_VND = 5_000L;

	private static final Set<Integer> INNER_HCM_DISTRICT_IDS = Set.of(
			1442, 1443, 1444, 1446, 1447, 1448, 1449, 1450,
			1451, 1452, 1453, 1454, 1455, 1456, 1457, 1458,
			1461, 1462, 1463, 1464, 1465, 1466, 1467, 3695
	);

	private static final Set<Integer> OUTER_HCM_DISTRICT_IDS = Set.of(
			1533, 1534, 1535, 1536, 1537
	);

	private static final Set<Integer> SOUTH_AND_HIGHLANDS_PROVINCE_IDS = Set.of(
			PROVINCE_BINH_DUONG, PROVINCE_DONG_NAI, PROVINCE_LAM_DONG, PROVINCE_CAN_THO
	);

	private static final List<LocationOption> PROVINCES = List.of(
			new LocationOption(String.valueOf(PROVINCE_HCM), "TP. Hồ Chí Minh", null),
			new LocationOption(String.valueOf(PROVINCE_HANOI), "Hà Nội", null),
			new LocationOption(String.valueOf(PROVINCE_DANANG), "Đà Nẵng", null),
			new LocationOption(String.valueOf(PROVINCE_LAM_DONG), "Lâm Đồng", null),
			new LocationOption(String.valueOf(PROVINCE_CAN_THO), "Cần Thơ", null),
			new LocationOption(String.valueOf(PROVINCE_DONG_NAI), "Đồng Nai", null),
			new LocationOption(String.valueOf(PROVINCE_BINH_DUONG), "Bình Dương", null)
	);

	private static final Map<Integer, List<LocationOption>> DISTRICTS_BY_PROVINCE = buildDistricts();
	private static final Map<Integer, Integer> PROVINCE_BY_DISTRICT = buildProvinceIndex();
	private static final Map<Integer, List<LocationOption>> WARDS_BY_DISTRICT = buildWards();

	private final Clock clock;

	@Override
	public List<LocationOption> listProvinces() {
		return PROVINCES;
	}

	@Override
	public List<LocationOption> listDistricts(int provinceId) {
		return DISTRICTS_BY_PROVINCE.getOrDefault(provinceId, List.of());
	}

	@Override
	public List<LocationOption> listWards(int districtId) {
		return WARDS_BY_DISTRICT.getOrDefault(districtId, List.of());
	}

	@Override
	public GhnRateQuote quoteStandardGhn(int districtId, String wardCode, int totalWeightGrams) {
		LocalDate today = LocalDate.now(clock);
		long baseFee;
		int leadDays;
		String serviceName;

		if (INNER_HCM_DISTRICT_IDS.contains(districtId)) {
			baseFee = 22_000L;
			leadDays = 1;
			serviceName = "GHN Nội thành TP.HCM (Giả lập)";
		} else if (OUTER_HCM_DISTRICT_IDS.contains(districtId)) {
			baseFee = 28_000L;
			leadDays = 1;
			serviceName = "GHN Ngoại thành TP.HCM (Giả lập)";
		} else {
			Integer provinceId = PROVINCE_BY_DISTRICT.get(districtId);
			if (provinceId != null && provinceId == PROVINCE_HCM) {
				baseFee = 28_000L;
				leadDays = 1;
				serviceName = "GHN Ngoại thành TP.HCM (Giả lập)";
			} else if (provinceId != null && SOUTH_AND_HIGHLANDS_PROVINCE_IDS.contains(provinceId)) {
				baseFee = 32_000L;
				leadDays = 2;
				serviceName = "GHN Miền Nam & Tây Nguyên (Giả lập)";
			} else {
				baseFee = 42_000L;
				leadDays = 3;
				serviceName = "GHN Liên vùng Miền Trung & Miền Bắc (Giả lập)";
			}
		}

		long surcharge = 0L;
		if (totalWeightGrams > WEIGHT_FREE_LIMIT_GRAMS) {
			int extraKgStarted = (totalWeightGrams - WEIGHT_FREE_LIMIT_GRAMS + 999) / 1_000;
			surcharge = extraKgStarted * WEIGHT_SURCHARGE_PER_KG_VND;
		}

		return new GhnRateQuote(baseFee + surcharge, today.plusDays(leadDays), serviceName);
	}

	private static Map<Integer, List<LocationOption>> buildDistricts() {
		Map<Integer, List<LocationOption>> map = new LinkedHashMap<>();

		// TP. Hồ Chí Minh: 24 inner-city districts matching D4_FRESH_ALLOWED_DISTRICT_IDS + 5 outer districts
		map.put(PROVINCE_HCM, List.of(
				new LocationOption("1442", "Quận 1", PROVINCE_HCM),
				new LocationOption("1443", "Quận 2 (TP. Thủ Đức)", PROVINCE_HCM),
				new LocationOption("1444", "Quận 3", PROVINCE_HCM),
				new LocationOption("1446", "Quận 4", PROVINCE_HCM),
				new LocationOption("1447", "Quận 5", PROVINCE_HCM),
				new LocationOption("1448", "Quận 6", PROVINCE_HCM),
				new LocationOption("1449", "Quận 7", PROVINCE_HCM),
				new LocationOption("1450", "Quận 8", PROVINCE_HCM),
				new LocationOption("1451", "Quận 9 (TP. Thủ Đức)", PROVINCE_HCM),
				new LocationOption("1452", "Quận 10", PROVINCE_HCM),
				new LocationOption("1453", "Quận 11", PROVINCE_HCM),
				new LocationOption("1454", "Quận 12", PROVINCE_HCM),
				new LocationOption("1455", "Quận Tân Bình", PROVINCE_HCM),
				new LocationOption("1456", "Quận Tân Phú", PROVINCE_HCM),
				new LocationOption("1457", "Quận Phú Nhuận", PROVINCE_HCM),
				new LocationOption("1458", "Quận Bình Thạnh", PROVINCE_HCM),
				new LocationOption("1461", "Quận Gò Vấp", PROVINCE_HCM),
				new LocationOption("1462", "Quận Bình Tân", PROVINCE_HCM),
				new LocationOption("1463", "Quận Thủ Đức (TP. Thủ Đức)", PROVINCE_HCM),
				new LocationOption("1464", "Khu đô thị Thủ Thiêm (Nội thành)", PROVINCE_HCM),
				new LocationOption("1465", "Khu đô thị Phú Mỹ Hưng (Nội thành)", PROVINCE_HCM),
				new LocationOption("1466", "Khu vực An Phú (Nội thành)", PROVINCE_HCM),
				new LocationOption("1467", "Khu vực Tân Thuận (Nội thành)", PROVINCE_HCM),
				new LocationOption("3695", "TP. Thủ Đức (Trung tâm)", PROVINCE_HCM),
				// 5 outer HCM districts (FRESH disallowed)
				new LocationOption("1533", "Huyện Bình Chánh", PROVINCE_HCM),
				new LocationOption("1534", "Huyện Củ Chi", PROVINCE_HCM),
				new LocationOption("1535", "Huyện Hóc Môn", PROVINCE_HCM),
				new LocationOption("1536", "Huyện Cần Giờ", PROVINCE_HCM),
				new LocationOption("1537", "Huyện Nhà Bè", PROVINCE_HCM)
		));

		map.put(PROVINCE_HANOI, List.of(
				new LocationOption("1482", "Quận Ba Đình", PROVINCE_HANOI),
				new LocationOption("1484", "Quận Cầu Giấy", PROVINCE_HANOI),
				new LocationOption("1485", "Quận Đống Đa", PROVINCE_HANOI),
				new LocationOption("1486", "Quận Hoàn Kiếm", PROVINCE_HANOI)
		));

		map.put(PROVINCE_DANANG, List.of(
				new LocationOption("1526", "Quận Hải Châu", PROVINCE_DANANG),
				new LocationOption("1527", "Quận Thanh Khê", PROVINCE_DANANG),
				new LocationOption("1528", "Quận Sơn Trà", PROVINCE_DANANG)
		));

		map.put(PROVINCE_LAM_DONG, List.of(
				new LocationOption("1550", "TP. Đà Lạt", PROVINCE_LAM_DONG),
				new LocationOption("1551", "TP. Bảo Lộc", PROVINCE_LAM_DONG)
		));

		map.put(PROVINCE_CAN_THO, List.of(
				new LocationOption("1572", "Quận Ninh Kiều", PROVINCE_CAN_THO),
				new LocationOption("1573", "Quận Bình Thủy", PROVINCE_CAN_THO)
		));

		map.put(PROVINCE_DONG_NAI, List.of(
				new LocationOption("1538", "TP. Biên Hòa", PROVINCE_DONG_NAI),
				new LocationOption("1539", "TP. Long Khánh", PROVINCE_DONG_NAI)
		));

		map.put(PROVINCE_BINH_DUONG, List.of(
				new LocationOption("1540", "TP. Thủ Dầu Một", PROVINCE_BINH_DUONG),
				new LocationOption("1541", "TP. Dĩ An", PROVINCE_BINH_DUONG),
				new LocationOption("1542", "TP. Thuận An", PROVINCE_BINH_DUONG)
		));

		return Map.copyOf(map);
	}

	private static Map<Integer, Integer> buildProvinceIndex() {
		Map<Integer, Integer> index = new LinkedHashMap<>();
		for (Map.Entry<Integer, List<LocationOption>> entry : DISTRICTS_BY_PROVINCE.entrySet()) {
			for (LocationOption district : entry.getValue()) {
				index.put(Integer.parseInt(district.code()), entry.getKey());
			}
		}
		return Map.copyOf(index);
	}

	private static Map<Integer, List<LocationOption>> buildWards() {
		Map<Integer, List<LocationOption>> map = new LinkedHashMap<>();

		// Key named wards for major districts
		map.put(1442, List.of(
				new LocationOption("20101", "Phường Bến Nghé", 1442),
				new LocationOption("20102", "Phường Bến Thành", 1442),
				new LocationOption("20103", "Phường Đa Kao", 1442)
		));
		map.put(1443, List.of(
				new LocationOption("20201", "Phường Thảo Điền", 1443),
				new LocationOption("20202", "Phường An Khánh", 1443)
		));
		map.put(1444, List.of(
				new LocationOption("20301", "Phường Võ Thị Sáu", 1444),
				new LocationOption("20302", "Phường 1", 1444)
		));
		map.put(1449, List.of(
				new LocationOption("20701", "Phường Tân Phong", 1449),
				new LocationOption("20702", "Phường Tân Phú", 1449)
		));
		map.put(1458, List.of(
				new LocationOption("21801", "Phường 19", 1458),
				new LocationOption("21802", "Phường 25", 1458)
		));
		map.put(3695, List.of(
				new LocationOption("90737", "Phường Linh Trung", 3695),
				new LocationOption("90738", "Phường Hiệp Bình Chánh", 3695)
		));
		map.put(1533, List.of(
				new LocationOption("90101", "Thị trấn Tân Túc", 1533),
				new LocationOption("90102", "Xã Bình Hưng", 1533)
		));
		map.put(1534, List.of(
				new LocationOption("90201", "Thị trấn Củ Chi", 1534),
				new LocationOption("90202", "Xã Tân An Hội", 1534)
		));
		map.put(1535, List.of(
				new LocationOption("90301", "Thị trấn Hóc Môn", 1535),
				new LocationOption("90302", "Xã Bà Điểm", 1535)
		));
		map.put(1536, List.of(
				new LocationOption("90401", "Thị trấn Cần Thạnh", 1536),
				new LocationOption("90402", "Xã Bình Khánh", 1536)
		));
		map.put(1537, List.of(
				new LocationOption("90501", "Thị trấn Nhà Bè", 1537),
				new LocationOption("90502", "Xã Phước Kiển", 1537)
		));
		map.put(1482, List.of(
				new LocationOption("10101", "Phường Điện Biên", 1482),
				new LocationOption("10102", "Phường Đội Cấn", 1482)
		));
		map.put(1526, List.of(
				new LocationOption("40101", "Phường Hải Châu I", 1526),
				new LocationOption("40102", "Phường Thạch Thang", 1526)
		));
		map.put(1550, List.of(
				new LocationOption("420101", "Phường 1", 1550),
				new LocationOption("420102", "Phường 8", 1550)
		));

		// Populate default wards for every remaining seeded district
		for (List<LocationOption> districts : DISTRICTS_BY_PROVINCE.values()) {
			for (LocationOption d : districts) {
				int districtId = Integer.parseInt(d.code());
				map.computeIfAbsent(districtId, id -> List.of(
						new LocationOption(id + "01", "Phường Trung tâm", id),
						new LocationOption(id + "02", "Phường 1", id)
				));
			}
		}

		return Map.copyOf(map);
	}
}
