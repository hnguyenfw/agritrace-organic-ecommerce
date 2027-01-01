package iostar.vn.shipping;

import iostar.vn.settings.SystemSettingsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Estimates delivery distance & travel duration from the central TP.HCM warehouse
 * using Google Maps Distance Matrix API when configured, with deterministic
 * Haversine + urban road-factor fallback for local/simulator environments.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class GoogleMapsDistanceService {

	private static final double EARTH_RADIUS_KM = 6371.0;
	private static final double ROAD_TORTUOSITY_FACTOR = 1.25;

	private static final Map<Integer, double[]> DISTRICT_COORDS = Map.ofEntries(
			// Inner TP.HCM (24 districts)
			Map.entry(1442, new double[]{10.7756, 106.7019}), // Quận 1
			Map.entry(1443, new double[]{10.7880, 106.7318}), // TP. Thủ Đức (Q2)
			Map.entry(1444, new double[]{10.7844, 106.6844}), // Quận 3
			Map.entry(1446, new double[]{10.7578, 106.7013}), // Quận 4
			Map.entry(1447, new double[]{10.7540, 106.6634}), // Quận 5
			Map.entry(1448, new double[]{10.7481, 106.6352}), // Quận 6
			Map.entry(1449, new double[]{10.7340, 106.7218}), // Quận 7
			Map.entry(1450, new double[]{10.7241, 106.6286}), // Quận 8
			Map.entry(1451, new double[]{10.8428, 106.8287}), // TP. Thủ Đức (Q9)
			Map.entry(1452, new double[]{10.7746, 106.6679}), // Quận 10
			Map.entry(1453, new double[]{10.7629, 106.6501}), // Quận 11
			Map.entry(1454, new double[]{10.8671, 106.6413}), // Quận 12
			Map.entry(1455, new double[]{10.8106, 106.7091}), // Bình Thạnh
			Map.entry(1456, new double[]{10.8387, 106.6653}), // Gò Vấp
			Map.entry(1457, new double[]{10.7992, 106.6803}), // Phú Nhuận
			Map.entry(1458, new double[]{10.8015, 106.6526}), // Tân Bình
			Map.entry(1461, new double[]{10.7918, 106.6280}), // Tân Phú
			Map.entry(1462, new double[]{10.7652, 106.6038}), // Bình Tân
			Map.entry(1463, new double[]{10.8506, 106.7719}), // TP. Thủ Đức
			Map.entry(1464, new double[]{10.7626, 106.6820}), // Q1/Q5 border
			Map.entry(1465, new double[]{10.7890, 106.6950}), // Tân Định
			Map.entry(1466, new double[]{10.7450, 106.6780}), // Chánh Hưng
			Map.entry(1467, new double[]{10.8220, 106.6920}), // Bình Lợi Trung
			Map.entry(3695, new double[]{10.8500, 106.7600}), // TP. Thủ Đức
			// Outer TP.HCM
			Map.entry(1533, new double[]{10.6874, 106.6067}), // Bình Chánh
			Map.entry(1534, new double[]{10.6500, 106.7400}), // Nhà Bè
			Map.entry(1535, new double[]{10.8794, 106.5957}), // Hóc Môn
			Map.entry(1536, new double[]{10.9733, 106.4932}), // Củ Chi
			Map.entry(1537, new double[]{10.5083, 106.8635})  // Cần Giờ
	);

	private static final Map<Integer, double[]> PROVINCE_COORDS = Map.of(
			202, new double[]{10.7769, 106.7009}, // TP. Hồ Chí Minh
			201, new double[]{21.0285, 105.8542}, // Hà Nội
			203, new double[]{16.0544, 108.2022}, // Đà Nẵng
			205, new double[]{11.1604, 106.6524}, // Bình Dương
			207, new double[]{10.9574, 106.8427}, // Đồng Nai
			208, new double[]{11.9404, 108.4583}, // Lâm Đồng
			220, new double[]{10.0452, 105.7469}  // Cần Thơ
	);

	private static final Map<String, double[]> PROVINCE_NAME_COORDS = Map.ofEntries(
			Map.entry("ho chi minh", new double[]{10.7769, 106.7009}),
			Map.entry("ha noi", new double[]{21.0285, 105.8542}),
			Map.entry("da nang", new double[]{16.0544, 108.2022}),
			Map.entry("hai phong", new double[]{20.8449, 106.6881}),
			Map.entry("can tho", new double[]{10.0452, 105.7469}),
			Map.entry("binh duong", new double[]{11.1604, 106.6524}),
			Map.entry("dong nai", new double[]{10.9574, 106.8427}),
			Map.entry("lam dong", new double[]{11.9404, 108.4583}),
			Map.entry("da lat", new double[]{11.9404, 108.4583}),
			Map.entry("ba ria vung tau", new double[]{10.4114, 107.1362}),
			Map.entry("binh thuan", new double[]{10.9289, 108.1021}),
			Map.entry("dong thap", new double[]{10.4938, 105.6882}),
			Map.entry("soc trang", new double[]{9.6025, 105.9739}),
			Map.entry("kien giang", new double[]{10.0125, 105.0809}),
			Map.entry("phu quoc", new double[]{10.2899, 103.9840}),
			Map.entry("dak lak", new double[]{12.6667, 108.0500}),
			Map.entry("thai nguyen", new double[]{21.5672, 105.8252}),
			Map.entry("long an", new double[]{10.5330, 106.4050}),
			Map.entry("tien giang", new double[]{10.3600, 106.3600}),
			Map.entry("ben tre", new double[]{10.2433, 106.3756}),
			Map.entry("an giang", new double[]{10.5216, 105.1259}),
			Map.entry("khanh hoa", new double[]{12.2388, 109.1967}),
			Map.entry("thua thien hue", new double[]{16.4637, 107.5909}),
			Map.entry("quang nam", new double[]{15.5394, 108.0191}),
			Map.entry("nghe an", new double[]{18.6796, 105.6813}),
			Map.entry("bac ninh", new double[]{21.1861, 106.0763}),
			Map.entry("gia lai", new double[]{13.9833, 108.0000})
	);

	private final SystemSettingsService systemSettingsService;
	private final ShippingGateway shippingGateway;

	@Value("${agritrace.google-maps.mode:simulator}")
	private String mode;

	@Value("${agritrace.google-maps.api-key:}")
	private String apiKey;

	@Value("${agritrace.google-maps.warehouse-lat:10.7769}")
	private double warehouseLat;

	@Value("${agritrace.google-maps.warehouse-lng:106.7009}")
	private double warehouseLng;

	@Value("${agritrace.google-maps.fresh-radius-km:15.0}")
	private double freshRadiusKm;

	public record DistanceQuote(
			double distanceKm,
			int durationMinutes,
			boolean withinFreshZone,
			double freshRadiusKm,
			double originLat,
			double originLng,
			double destLat,
			double destLng,
			String source,
			String warehouseName,
			String destinationLabel
	) {
	}

	public record AddressSuggestion(
			String displayName,
			String shortAddress,
			double lat,
			double lng,
			Integer provinceId,
			String provinceName,
			Integer districtId,
			String districtName,
			String wardCode,
			String wardName
	) {
	}

	public boolean hasPublicJsKey() {
		return "google".equalsIgnoreCase(mode) && apiKey != null && !apiKey.isBlank();
	}

	public String getPublicJsKey() {
		return hasPublicJsKey() ? apiKey : "";
	}

	public DistanceQuote estimate(
			Integer provinceId,
			String provinceName,
			Integer districtId,
			String districtName,
			String wardName,
			String addressLine
	) {
		return estimate(provinceId, provinceName, districtId, districtName, wardName, addressLine, null, null);
	}

	public DistanceQuote estimate(
			Integer provinceId,
			String provinceName,
			Integer districtId,
			String districtName,
			String wardName,
			String addressLine,
			Double pinnedLat,
			Double pinnedLng
	) {
		String warehouseName = systemSettingsService.getString("D4_WAREHOUSE_NAME");
		double[] dest = (pinnedLat != null && pinnedLng != null)
				? new double[]{pinnedLat, pinnedLng}
				: resolveDestinationCoords(provinceId, provinceName, districtId);
		double destLat = dest[0];
		double destLng = dest[1];

		String destLabel = buildDestinationLabel(addressLine, wardName, districtName, provinceName);
		// D4 allowed inner-HCM district list is the sole source of truth for FRESH zone
		boolean withinFresh = districtId != null
				&& districtId > 0
				&& systemSettingsService.getAllowedFreshDistrictIds().contains(districtId);

		if ("google".equalsIgnoreCase(mode) && apiKey != null && !apiKey.isBlank()) {
			String destinationParam = (pinnedLat != null && pinnedLng != null)
					? (destLat + "," + destLng)
					: (!destLabel.isBlank() ? destLabel + ", Vietnam" : "");
			if (!destinationParam.isBlank()) {
				DistanceQuote live = callGoogleDistanceMatrix(
						destinationParam, destLabel, destLat, destLng, warehouseName, withinFresh);
				if (live != null) {
					return live;
				}
			}
		}

		double straightKm = haversineKm(warehouseLat, warehouseLng, destLat, destLng);
		double roadKm = Math.round(straightKm * ROAD_TORTUOSITY_FACTOR * 10.0) / 10.0;
		if (roadKm < 0.5 && (pinnedLat != null || (districtId != null && districtId > 0))) {
			roadKm = 0.8;
		}
		double avgSpeedKmh = roadKm <= 25.0 ? 28.0 : 48.0;
		int durationMinutes = Math.max(8, (int) Math.round((roadKm / avgSpeedKmh) * 60.0));

		return new DistanceQuote(
				roadKm,
				durationMinutes,
				withinFresh,
				freshRadiusKm,
				warehouseLat,
				warehouseLng,
				destLat,
				destLng,
				pinnedLat != null ? "map_pin" : "simulator",
				warehouseName,
				destLabel
		);
	}

	@SuppressWarnings("unchecked")
	public List<AddressSuggestion> searchAddress(String query) {
		if (query == null || query.trim().length() < 3) {
			return List.of();
		}
		String trimmed = query.trim();
		if (hasPublicJsKey()) {
			try {
				String url = UriComponentsBuilder
						.fromUriString("https://maps.googleapis.com/maps/api/geocode/json")
						.queryParam("address", trimmed + ", Vietnam")
						.queryParam("language", "vi")
						.queryParam("region", "vn")
						.queryParam("key", apiKey)
						.build()
						.toUriString();
				Map<String, Object> body = RestClient.create().get().uri(url).retrieve().body(Map.class);
				if (body != null && "OK".equals(body.get("status"))) {
					List<Map<String, Object>> results = (List<Map<String, Object>>) body.get("results");
					if (results != null) {
						return results.stream().limit(5).map(r -> {
							String formatted = String.valueOf(r.getOrDefault("formatted_address", trimmed));
							Map<String, Object> geom = (Map<String, Object>) r.get("geometry");
							Map<String, Object> loc = geom != null ? (Map<String, Object>) geom.get("location") : Map.of();
							double lat = loc.get("lat") instanceof Number n ? n.doubleValue() : warehouseLat;
							double lng = loc.get("lng") instanceof Number n ? n.doubleValue() : warehouseLng;
							String shortAddr = formatCleanAddress(formatted);
							return buildSuggestion(formatted, shortAddr, lat, lng);
						}).toList();
					}
				}
			} catch (Exception ex) {
				log.warn("Google Geocoding search failed, falling back to OSM: {}", ex.getMessage());
			}
		}

		try {
			String url = UriComponentsBuilder
					.fromUriString("https://nominatim.openstreetmap.org/search")
					.queryParam("q", trimmed)
					.queryParam("format", "jsonv2")
					.queryParam("addressdetails", 1)
					.queryParam("countrycodes", "vn")
					.queryParam("accept-language", "vi")
					.queryParam("limit", 5)
					.build()
					.toUriString();
			List<Map<String, Object>> rows = RestClient.create()
					.get()
					.uri(url)
					.header("User-Agent", "AgriTrace-Ecommerce/1.0")
					.retrieve()
					.body(List.class);
			if (rows == null) {
				return List.of();
			}
			return rows.stream().map(r -> {
				String display = String.valueOf(r.getOrDefault("display_name", trimmed));
				String shortAddr = formatCleanAddress(display);
				double lat = Double.parseDouble(String.valueOf(r.get("lat")));
				double lng = Double.parseDouble(String.valueOf(r.get("lon")));
				return buildSuggestion(display, shortAddr, lat, lng);
			}).toList();
		} catch (Exception ex) {
			log.warn("OSM Nominatim search failed: {}", ex.getMessage());
			return List.of();
		}
	}

	@SuppressWarnings("unchecked")
	public AddressSuggestion reverseGeocode(double lat, double lng) {
		if (hasPublicJsKey()) {
			try {
				String url = UriComponentsBuilder
						.fromUriString("https://maps.googleapis.com/maps/api/geocode/json")
						.queryParam("latlng", lat + "," + lng)
						.queryParam("language", "vi")
						.queryParam("key", apiKey)
						.build()
						.toUriString();
				Map<String, Object> body = RestClient.create().get().uri(url).retrieve().body(Map.class);
				if (body != null && "OK".equals(body.get("status"))) {
					List<Map<String, Object>> results = (List<Map<String, Object>>) body.get("results");
					if (results != null && !results.isEmpty()) {
						String formatted = String.valueOf(results.get(0).getOrDefault("formatted_address", ""));
						String shortAddr = formatCleanAddress(formatted);
						return buildSuggestion(formatted, shortAddr, lat, lng);
					}
				}
			} catch (Exception ex) {
				log.warn("Google reverse geocode failed, falling back to OSM: {}", ex.getMessage());
			}
		}

		try {
			String url = UriComponentsBuilder
					.fromUriString("https://nominatim.openstreetmap.org/reverse")
					.queryParam("lat", lat)
					.queryParam("lon", lng)
					.queryParam("format", "jsonv2")
					.queryParam("accept-language", "vi")
					.build()
					.toUriString();
			Map<String, Object> body = RestClient.create()
					.get()
					.uri(url)
					.header("User-Agent", "AgriTrace-Ecommerce/1.0")
					.retrieve()
					.body(Map.class);
			if (body != null && body.get("display_name") != null) {
				String display = String.valueOf(body.get("display_name"));
				String shortAddr = formatCleanAddress(display);
				return buildSuggestion(display, shortAddr, lat, lng);
			}
		} catch (Exception ex) {
			log.warn("OSM reverse geocode failed: {}", ex.getMessage());
		}

		String fallback = String.format(Locale.US, "%.5f, %.5f", lat, lng);
		return buildSuggestion(fallback, fallback, lat, lng);
	}

	private static String formatCleanAddress(String raw) {
		if (raw == null || raw.isBlank()) {
			return "";
		}
		String[] parts = raw.split(",");
		StringBuilder sb = new StringBuilder();
		for (String part : parts) {
			String p = part.trim();
			if (p.isEmpty()) {
				continue;
			}
			if (p.equalsIgnoreCase("Việt Nam") || p.equalsIgnoreCase("Vietnam") || p.matches("\\d{5,6}")) {
				continue;
			}
			if (!sb.isEmpty()) {
				sb.append(", ");
			}
			sb.append(p);
		}
		return sb.toString();
	}

	private AddressSuggestion buildSuggestion(String displayName, String shortAddress, double lat, double lng) {
		String normText = normalizeForMatch(displayName);
		List<LocationOption> provinces = shippingGateway.listProvinces();

		LocationOption matchedProvince = null;
		for (LocationOption p : provinces) {
			String np = normalizeForMatch(p.name())
					.replace("tp ", "")
					.replace("thanh pho ", "")
					.trim();
			if (!np.isEmpty() && normText.contains(np)) {
				matchedProvince = p;
				break;
			}
		}
		if (matchedProvince == null) {
			int nearestProvId = findNearestKey(PROVINCE_COORDS, lat, lng, 202);
			matchedProvince = provinces.stream()
					.filter(p -> String.valueOf(nearestProvId).equals(p.code()))
					.findFirst()
					.orElse(provinces.isEmpty() ? new LocationOption("202", "TP. Hồ Chí Minh", null) : provinces.get(0));
		}

		int provinceId = Integer.parseInt(matchedProvince.code());
		List<LocationOption> districts = shippingGateway.listDistricts(provinceId);
		LocationOption matchedDistrict = null;
		for (LocationOption d : districts) {
			String clean = normalizeForMatch(d.name().replaceAll("\\(.*?\\)", "")).trim();
			boolean isNumberedDistrict = clean.matches("quan \\d+");
			String nd = isNumberedDistrict
					? clean
					: clean.replaceFirst("^(quan|huyen|tp)\\s+", "").trim();
			if (!nd.isEmpty() && normText.matches(".*\\b" + java.util.regex.Pattern.quote(nd) + "\\b.*")) {
				matchedDistrict = d;
				break;
			}
		}
		if (matchedDistrict == null && !districts.isEmpty()) {
			if (provinceId == 202) {
				int nearestDistId = findNearestKey(DISTRICT_COORDS, lat, lng, 1442);
				matchedDistrict = districts.stream()
						.filter(d -> String.valueOf(nearestDistId).equals(d.code()))
						.findFirst()
						.orElse(districts.get(0));
			} else {
				matchedDistrict = districts.get(0);
			}
		}

		Integer districtId = matchedDistrict != null ? Integer.parseInt(matchedDistrict.code()) : null;
		String districtName = matchedDistrict != null ? matchedDistrict.name() : null;

		LocationOption matchedWard = null;
		if (districtId != null) {
			List<LocationOption> wards = shippingGateway.listWards(districtId);
			for (LocationOption w : wards) {
				String nw = normalizeForMatch(w.name())
						.replace("phuong ", "")
						.replace("xa ", "")
						.replace("thi tran ", "")
						.trim();
				if (!nw.isEmpty() && normText.contains(nw)) {
					matchedWard = w;
					break;
				}
			}
			if (matchedWard == null && !wards.isEmpty()) {
				matchedWard = wards.get(0);
			}
		}

		return new AddressSuggestion(
				displayName,
				shortAddress,
				lat,
				lng,
				provinceId,
				matchedProvince.name(),
				districtId,
				districtName,
				matchedWard != null ? matchedWard.code() : null,
				matchedWard != null ? matchedWard.name() : null
		);
	}

	private static int findNearestKey(Map<Integer, double[]> coordsMap, double lat, double lng, int defaultKey) {
		int bestKey = defaultKey;
		double bestDist = Double.MAX_VALUE;
		for (Map.Entry<Integer, double[]> entry : coordsMap.entrySet()) {
			double d = haversineKm(lat, lng, entry.getValue()[0], entry.getValue()[1]);
			if (d < bestDist) {
				bestDist = d;
				bestKey = entry.getKey();
			}
		}
		return bestKey;
	}

	private static String normalizeForMatch(String input) {
		if (input == null) {
			return "";
		}
		String decomposed = Normalizer.normalize(input, Normalizer.Form.NFD);
		return decomposed.replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
				.replace('đ', 'd')
				.replace('Đ', 'D')
				.toLowerCase(Locale.ROOT)
				.replaceAll("[^a-z0-9\\s]", " ")
				.replaceAll("\\s+", " ")
				.trim();
	}

	@SuppressWarnings("unchecked")
	private DistanceQuote callGoogleDistanceMatrix(
			String destinationParam,
			String destinationLabel,
			double fallbackLat,
			double fallbackLng,
			String warehouseName,
			boolean withinFresh
	) {
		try {
			String url = UriComponentsBuilder
					.fromUriString("https://maps.googleapis.com/maps/api/distancematrix/json")
					.queryParam("origins", warehouseLat + "," + warehouseLng)
					.queryParam("destinations", destinationParam)
					.queryParam("mode", "driving")
					.queryParam("language", "vi")
					.queryParam("key", apiKey)
					.build()
					.toUriString();

			Map<String, Object> body = RestClient.create()
					.get()
					.uri(url)
					.retrieve()
					.body(Map.class);
			if (body == null || !"OK".equals(body.get("status"))) {
				return null;
			}
			List<Map<String, Object>> rows = (List<Map<String, Object>>) body.get("rows");
			if (rows == null || rows.isEmpty()) {
				return null;
			}
			List<Map<String, Object>> elements = (List<Map<String, Object>>) rows.get(0).get("elements");
			if (elements == null || elements.isEmpty()) {
				return null;
			}
			Map<String, Object> el = elements.get(0);
			if (!"OK".equals(el.get("status"))) {
				return null;
			}
			Map<String, Object> distMap = (Map<String, Object>) el.get("distance");
			Map<String, Object> durMap = (Map<String, Object>) el.get("duration");
			double meters = ((Number) distMap.get("value")).doubleValue();
			double seconds = ((Number) durMap.get("value")).doubleValue();

			double km = Math.round((meters / 1000.0) * 10.0) / 10.0;
			int mins = Math.max(5, (int) Math.round(seconds / 60.0));
			return new DistanceQuote(
					km,
					mins,
					withinFresh,
					freshRadiusKm,
					warehouseLat,
					warehouseLng,
					fallbackLat,
					fallbackLng,
					"google_maps_api",
					warehouseName,
					destinationLabel
			);
		} catch (Exception ex) {
			log.warn("Google Maps Distance Matrix fallback triggered: {}", ex.getMessage());
			return null;
		}
	}

	private double[] resolveDestinationCoords(Integer provinceId, String provinceName, Integer districtId) {
		if (districtId != null && DISTRICT_COORDS.containsKey(districtId)) {
			return DISTRICT_COORDS.get(districtId);
		}
		if (provinceId != null && PROVINCE_COORDS.containsKey(provinceId)) {
			return PROVINCE_COORDS.get(provinceId);
		}
		if (provinceName != null && !provinceName.isBlank()) {
			String norm = normalizeForMatch(provinceName);
			for (Map.Entry<String, double[]> entry : PROVINCE_NAME_COORDS.entrySet()) {
				if (norm.contains(entry.getKey())) {
					return entry.getValue();
				}
			}
		}
		return new double[]{warehouseLat, warehouseLng};
	}

	private static String buildDestinationLabel(
			String addressLine,
			String wardName,
			String districtName,
			String provinceName
	) {
		StringBuilder sb = new StringBuilder();
		appendPart(sb, addressLine);
		appendPart(sb, wardName);
		appendPart(sb, districtName);
		appendPart(sb, provinceName);
		return sb.toString();
	}

	private static void appendPart(StringBuilder sb, String part) {
		if (part != null && !part.isBlank()) {
			if (!sb.isEmpty()) {
				sb.append(", ");
			}
			sb.append(part.trim());
		}
	}

	private static double haversineKm(double lat1, double lon1, double lat2, double lon2) {
		double dLat = Math.toRadians(lat2 - lat1);
		double dLon = Math.toRadians(lon2 - lon1);
		double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
				+ Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
				* Math.sin(dLon / 2) * Math.sin(dLon / 2);
		double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
		return EARTH_RADIUS_KM * c;
	}
}
