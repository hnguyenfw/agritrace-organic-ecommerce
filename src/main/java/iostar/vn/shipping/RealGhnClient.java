package iostar.vn.shipping;

import iostar.vn.common.BusinessException;
import iostar.vn.config.HybridProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
@ConditionalOnProperty(prefix = "agritrace.ghn", name = "mode", havingValue = "sandbox")
public class RealGhnClient implements ShippingGateway {

	private static final int DEFAULT_FROM_DISTRICT_ID = 1442;
	private static final int GHN_SERVICE_TYPE_STANDARD = 2;

	private final HybridProperties hybridProperties;
	private final RestClient restClient;
	private final ObjectMapper objectMapper;
	private final Clock clock;

	@Autowired
	public RealGhnClient(
			HybridProperties hybridProperties,
			ObjectMapper objectMapper,
			Clock clock
	) {
		this(hybridProperties, RestClient.builder().build(), objectMapper, clock);
	}

	RealGhnClient(
			HybridProperties hybridProperties,
			RestClient restClient,
			ObjectMapper objectMapper,
			Clock clock
	) {
		this.hybridProperties = hybridProperties;
		this.restClient = restClient;
		this.objectMapper = objectMapper;
		this.clock = clock;
	}

	@Override
	public List<LocationOption> listProvinces() {
		String url = baseUrl() + "/master-data/province";
		String responseBody = executeGet(url);
		JsonNode data = parseDataNode(responseBody);
		List<LocationOption> result = new ArrayList<>();
		if (data.isArray()) {
			for (JsonNode item : data) {
				int id = item.path("ProvinceID").asInt(0);
				String name = item.path("ProvinceName").asString("");
				if (id > 0 && !name.isBlank()) {
					result.add(new LocationOption(String.valueOf(id), name, null));
				}
			}
		}
		return result;
	}

	@Override
	public List<LocationOption> listDistricts(int provinceId) {
		String url = baseUrl() + "/master-data/district?province_id=" + provinceId;
		String responseBody = executeGet(url);
		JsonNode data = parseDataNode(responseBody);
		List<LocationOption> result = new ArrayList<>();
		if (data.isArray()) {
			for (JsonNode item : data) {
				int id = item.path("DistrictID").asInt(0);
				String name = item.path("DistrictName").asString("");
				if (id > 0 && !name.isBlank()) {
					result.add(new LocationOption(String.valueOf(id), name, provinceId));
				}
			}
		}
		return result;
	}

	@Override
	public List<LocationOption> listWards(int districtId) {
		String url = baseUrl() + "/master-data/ward?district_id=" + districtId;
		String responseBody = executeGet(url);
		JsonNode data = parseDataNode(responseBody);
		List<LocationOption> result = new ArrayList<>();
		if (data.isArray()) {
			for (JsonNode item : data) {
				String code = item.path("WardCode").asString("");
				String name = item.path("WardName").asString("");
				if (!code.isBlank() && !name.isBlank()) {
					result.add(new LocationOption(code, name, districtId));
				}
			}
		}
		return result;
	}

	@Override
	public GhnRateQuote quoteStandardGhn(int districtId, String wardCode, int totalWeightGrams) {
		requireShopId();
		int safeWeight = Math.max(100, totalWeightGrams);

		Map<String, Object> feePayload = new LinkedHashMap<>();
		feePayload.put("service_type_id", GHN_SERVICE_TYPE_STANDARD);
		feePayload.put("from_district_id", DEFAULT_FROM_DISTRICT_ID);
		feePayload.put("to_district_id", districtId);
		feePayload.put("to_ward_code", wardCode != null ? wardCode : "");
		feePayload.put("weight", safeWeight);

		String feeResponse = executePost(baseUrl() + "/v2/shipping-order/fee", feePayload);
		JsonNode feeData = parseDataNode(feeResponse);
		long feeVnd = feeData.path("total").asLong(-1L);
		if (feeVnd < 0L) {
			throw new BusinessException("GHN_API_ERROR", HttpStatus.BAD_GATEWAY,
					"GHN không trả về mức phí vận chuyển hợp lệ");
		}

		LocalDate expectedDate = fetchExpectedDate(districtId, wardCode);
		return new GhnRateQuote(feeVnd, expectedDate, "Giao Hàng Nhanh (GHN Sandbox)");
	}

	private LocalDate fetchExpectedDate(int districtId, String wardCode) {
		try {
			Map<String, Object> leadtimePayload = new LinkedHashMap<>();
			leadtimePayload.put("from_district_id", DEFAULT_FROM_DISTRICT_ID);
			leadtimePayload.put("to_district_id", districtId);
			leadtimePayload.put("to_ward_code", wardCode != null ? wardCode : "");
			leadtimePayload.put("service_id", 0);

			String leadtimeResponse = executePost(baseUrl() + "/v2/shipping-order/leadtime", leadtimePayload);
			JsonNode data = parseDataNode(leadtimeResponse);
			long epochSeconds = data.path("leadtime").asLong(0L);
			if (epochSeconds > 0L) {
				return Instant.ofEpochSecond(epochSeconds).atZone(clock.getZone()).toLocalDate();
			}
		} catch (BusinessException ignored) {
			// Fallback to conservative 2-day estimate when leadtime API is unavailable in sandbox
		}
		return LocalDate.now(clock).plusDays(2);
	}

	private String executeGet(String url) {
		String token = requireToken();
		try {
			String body = restClient.get()
					.uri(url)
					.header("Token", token)
					.accept(MediaType.APPLICATION_JSON)
					.retrieve()
					.body(String.class);
			if (body == null || body.isBlank()) {
				throw new BusinessException("GHN_API_ERROR", HttpStatus.BAD_GATEWAY,
						"GHN trả về phản hồi rỗng");
			}
			return body;
		} catch (RestClientException ex) {
			throw new BusinessException("GHN_API_ERROR", HttpStatus.BAD_GATEWAY,
					"Không thể kết nối API GHN");
		}
	}

	private String executePost(String url, Map<String, Object> payload) {
		String token = requireToken();
		String shopId = requireShopId();
		try {
			String jsonPayload = objectMapper.writeValueAsString(payload);
			String body = restClient.post()
					.uri(url)
					.header("Token", token)
					.header("ShopId", shopId)
					.contentType(MediaType.APPLICATION_JSON)
					.accept(MediaType.APPLICATION_JSON)
					.body(jsonPayload)
					.retrieve()
					.body(String.class);
			if (body == null || body.isBlank()) {
				throw new BusinessException("GHN_API_ERROR", HttpStatus.BAD_GATEWAY,
						"GHN trả về phản hồi rỗng");
			}
			return body;
		} catch (RestClientException ex) {
			throw new BusinessException("GHN_API_ERROR", HttpStatus.BAD_GATEWAY,
					"Không thể tính cước vận chuyển GHN");
		}
	}

	private JsonNode parseDataNode(String responseBody) {
		JsonNode root = objectMapper.readTree(responseBody);
		int code = root.path("code").asInt(200);
		if (code != 200) {
			String message = root.path("message").asString("Lỗi từ GHN API");
			throw new BusinessException("GHN_API_ERROR", HttpStatus.BAD_GATEWAY,
					"GHN API lỗi (" + code + "): " + message);
		}
		return root.path("data");
	}

	private String baseUrl() {
		String raw = hybridProperties.getGhn().getBaseUrl();
		if (raw == null || raw.isBlank()) {
			return "https://dev-online-gateway.ghn.vn/shiip/public-api";
		}
		String trimmed = raw.trim();
		return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
	}

	private String requireToken() {
		String token = hybridProperties.getGhn().getToken();
		if (token == null || token.isBlank()) {
			throw new BusinessException("GHN_MISCONFIGURED", HttpStatus.INTERNAL_SERVER_ERROR,
					"Thiếu cấu hình agritrace.ghn.token");
		}
		return token.trim();
	}

	private String requireShopId() {
		String shopId = hybridProperties.getGhn().getShopId();
		if (shopId == null || shopId.isBlank()) {
			throw new BusinessException("GHN_MISCONFIGURED", HttpStatus.INTERNAL_SERVER_ERROR,
					"Thiếu cấu hình agritrace.ghn.shop-id");
		}
		return shopId.trim();
	}
}
