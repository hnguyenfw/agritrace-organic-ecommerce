package iostar.vn.shipping;

import iostar.vn.common.BusinessException;
import iostar.vn.config.HybridProperties;
import iostar.vn.farm.Farm;
import iostar.vn.farm.FarmRepository;
import iostar.vn.settings.SystemSettingsService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class Int03ShippingAndMapIntegrationTests {

	@Autowired
	private ShippingService shippingService;
	@Autowired
	private GoogleMapsDistanceService distanceService;
	@Autowired
	private SystemSettingsService systemSettingsService;
	@Autowired
	private FarmRepository farmRepository;
	@Autowired
	private MockMvc mockMvc;
	@Autowired
	private ObjectMapper objectMapper;
	@Autowired
	private Clock clock;

	@Test
	void freshZoneAndMixedOrderRulesStrictlyFollowD4AndBr175() {
		long threshold = systemSettingsService.getLong("D4_FRESH_FREE_SHIP_THRESHOLD_VND");

		// 1. Inner HCM (Quận 1 = 1442): FRESH allowed, base fee below threshold, free at threshold
		ShippingQuote paidFresh = shippingService.quote(1442, "20101", 1000, threshold - 10_000, true, DeliveryMode.FRESH_SAME_DAY);
		assertThat(paidFresh.feeVnd()).isEqualTo(ShippingService.FRESH_INNER_HCM_BASE_FEE_VND);
		assertThat(paidFresh.freeShipApplied()).isFalse();
		assertThat(paidFresh.expectedDeliveryUtc7()).isNotNull();

		ShippingQuote freeFresh = shippingService.quote(1442, "20101", 1000, threshold, true, DeliveryMode.FRESH_SAME_DAY);
		assertThat(freeFresh.feeVnd()).isZero();
		assertThat(freeFresh.freeShipApplied()).isTrue();

		// 2. Outer HCM (Bình Chánh = 1533): FRESH rejected
		assertThatThrownBy(() -> shippingService.quote(1533, "90101", 1000, 500_000, true, DeliveryMode.FRESH_SAME_DAY))
				.isInstanceOf(BusinessException.class)
				.extracting("code")
				.isEqualTo("FRESH_DELIVERY_OUT_OF_ZONE");

		// 3. Mixed order (containsFresh = true) requesting STANDARD_GHN: rejected (no auto-split)
		assertThatThrownBy(() -> shippingService.quote(1442, "20101", 1500, 300_000, true, DeliveryMode.STANDARD_GHN))
				.isInstanceOf(BusinessException.class)
				.extracting("code")
				.isEqualTo("FRESH_REQUIRES_FAST_OR_PICKUP");

		// 4. STANDARD nationwide (Hà Nội = 1482) without FRESH: succeeds with valid fee & ETA
		ShippingQuote stdNationwide = shippingService.quote(1482, "1A0101", 2000, 250_000, false, DeliveryMode.STANDARD_GHN);
		assertThat(stdNationwide.feeVnd()).isGreaterThan(0L);
		assertThat(stdNationwide.expectedDeliveryUtc7()).isNotNull();

		// 5. Warehouse pickup: always 0đ
		ShippingQuote pickup = shippingService.quote(1533, "", 2000, 100_000, true, DeliveryMode.WAREHOUSE_PICKUP);
		assertThat(pickup.feeVnd()).isZero();
	}

	@Test
	void distanceServiceUsesD4AsSoleSourceOfTruthNot15KmRadius() {
		// Outer-HCM district (1533 Bình Chánh) pinned only ~2 km from warehouse -> STILL outside FRESH zone (D4)
		GoogleMapsDistanceService.DistanceQuote outerNear = distanceService.estimate(
				202, "TP. Hồ Chí Minh", 1533, "Huyện Bình Chánh", null, null, 10.7650, 106.6900);
		assertThat(outerNear.distanceKm()).isLessThan(15.0);
		assertThat(outerNear.withinFreshZone()).isFalse();

		// Inner-HCM D4 district (1463 TP. Thủ Đức) pinned ~20 km from warehouse -> STILL inside FRESH zone (D4)
		GoogleMapsDistanceService.DistanceQuote innerFar = distanceService.estimate(
				202, "TP. Hồ Chí Minh", 1463, "TP. Thủ Đức", null, null, 10.9100, 106.8400);
		assertThat(innerFar.distanceKm()).isGreaterThan(15.0);
		assertThat(innerFar.withinFreshZone()).isTrue();
	}

	@Test
	void realGhnClientParsesSandboxV2MasterDataAndFeeQuote() {
		HybridProperties props = new HybridProperties();
		props.getGhn().setMode("sandbox");
		props.getGhn().setBaseUrl("https://dev-online-gateway.ghn.vn/shiip/public-api");
		props.getGhn().setToken("test-ghn-token");
		props.getGhn().setShopId("123456");

		RestClient.Builder builder = RestClient.builder();
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
		RealGhnClient client = new RealGhnClient(props, builder.build(), objectMapper, clock);

		server.expect(requestTo("https://dev-online-gateway.ghn.vn/shiip/public-api/master-data/province"))
				.andExpect(header("Token", "test-ghn-token"))
				.andRespond(withSuccess(
						"{\"code\":200,\"data\":[{\"ProvinceID\":202,\"ProvinceName\":\"Hồ Chí Minh\"}]}",
						MediaType.APPLICATION_JSON));

		server.expect(requestTo("https://dev-online-gateway.ghn.vn/shiip/public-api/v2/shipping-order/fee"))
				.andExpect(header("Token", "test-ghn-token"))
				.andExpect(header("ShopId", "123456"))
				.andRespond(withSuccess(
						"{\"code\":200,\"data\":{\"total\":34500}}",
						MediaType.APPLICATION_JSON));

		server.expect(requestTo("https://dev-online-gateway.ghn.vn/shiip/public-api/v2/shipping-order/leadtime"))
				.andExpect(header("Token", "test-ghn-token"))
				.andExpect(header("ShopId", "123456"))
				.andRespond(withSuccess(
						"{\"code\":200,\"data\":{\"leadtime\":1800000000}}",
						MediaType.APPLICATION_JSON));

		List<LocationOption> provinces = client.listProvinces();
		assertThat(provinces).hasSize(1);
		assertThat(provinces.get(0).code()).isEqualTo("202");
		assertThat(provinces.get(0).name()).isEqualTo("Hồ Chí Minh");

		ShippingGateway.GhnRateQuote quote = client.quoteStandardGhn(1442, "20101", 1200);
		assertThat(quote.feeVnd()).isEqualTo(34_500L);
		assertThat(quote.expectedDate()).isNotNull();
		server.verify();
	}

	@Test
	void shippingEndpointsAndFarmsSupplyMapRenderCleanly() throws Exception {
		mockMvc.perform(get("/api/shipping/provinces"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data").isArray());

		mockMvc.perform(post("/api/shipping/distance")
						.with(csrf())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"provinceId\":202,\"provinceName\":\"TP. Hồ Chí Minh\",\"districtId\":1442}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.withinFreshZone").value(true));

		LocalDateTime now = LocalDateTime.now(clock).withNano(0);
		String sfx = UUID.randomUUID().toString().substring(0, 6);
		farmRepository.saveAndFlush(Farm.builder()
				.code("FRM-INT03-" + sfx)
				.name("Nông trại Đà Lạt " + sfx)
				.province("Lâm Đồng")
				.address("Xuân Trường, Đà Lạt, Lâm Đồng")
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());

		String farmsHtml = mockMvc.perform(get("/nong-trai"))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString();
		assertThat(farmsHtml).contains("id=\"farms-supply-map\"");
		assertThat(farmsHtml).contains("Bản đồ vùng cung ứng nông trại");
		assertThat(farmsHtml).contains("data-farm-name=\"Nông trại Đà Lạt " + sfx + "\"");
	}
}
