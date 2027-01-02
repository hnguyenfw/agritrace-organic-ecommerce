package iostar.vn.analytics;

import iostar.vn.auth.CustomUserDetails;
import iostar.vn.auth.Role;
import iostar.vn.auth.User;
import iostar.vn.auth.UserRepository;
import iostar.vn.blog.BlogCategory;
import iostar.vn.blog.BlogCategoryRepository;
import iostar.vn.blog.BlogPost;
import iostar.vn.blog.BlogPostRepository;
import iostar.vn.blog.BlogPostStatus;
import iostar.vn.blog.BlogPostType;
import iostar.vn.catalog.Category;
import iostar.vn.catalog.CategoryRepository;
import iostar.vn.catalog.DeliveryGroup;
import iostar.vn.catalog.Product;
import iostar.vn.catalog.ProductRepository;
import iostar.vn.catalog.ProductSku;
import iostar.vn.catalog.ProductSkuRepository;
import iostar.vn.catalog.ProductStatus;
import iostar.vn.dashboard.AdminDashboardService;
import iostar.vn.dashboard.DashboardDtos;
import iostar.vn.farm.Farm;
import iostar.vn.farm.FarmRepository;
import iostar.vn.inventory.BatchStatus;
import iostar.vn.inventory.ProductBatch;
import iostar.vn.inventory.ProductBatchRepository;
import iostar.vn.order.Order;
import iostar.vn.order.OrderLifecycleService;
import iostar.vn.order.OrderRepository;
import iostar.vn.order.OrderStatus;
import iostar.vn.order.PaymentMethod;
import iostar.vn.order.PaymentStatus;
import iostar.vn.order.ShipmentStatus;
import iostar.vn.seed.AnalyticsDataSeeder;
import iostar.vn.seed.DataSeeder;
import iostar.vn.shipping.DeliveryMode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
		"spring.datasource.url=jdbc:h2:mem:agritrace_analytics_test;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;TIME ZONE=+07:00"
})
@Transactional
class MarketingTrackingAnalyticsTests {

	@Autowired
	private MockMvc mockMvc;
	@Autowired
	private ObjectMapper objectMapper;
	@Autowired
	private AnalyticsEventRepository analyticsEventRepository;
	@Autowired
	private AnalyticsTrackingService analyticsTrackingService;
	@Autowired
	private AnalyticsDataSeeder analyticsDataSeeder;
	@Autowired
	private DataSeeder dataSeeder;
	@Autowired
	private AdminDashboardService adminDashboardService;
	@Autowired
	private OrderLifecycleService orderLifecycleService;
	@Autowired
	private OrderRepository orderRepository;
	@Autowired
	private UserRepository userRepository;
	@Autowired
	private CategoryRepository categoryRepository;
	@Autowired
	private ProductRepository productRepository;
	@Autowired
	private ProductSkuRepository skuRepository;
	@Autowired
	private FarmRepository farmRepository;
	@Autowired
	private ProductBatchRepository batchRepository;
	@Autowired
	private BlogCategoryRepository blogCategoryRepository;
	@Autowired
	private BlogPostRepository blogPostRepository;
	@Autowired
	private Clock clock;

	@Test
	void endToEndUtmFunnelTracksAllFiveEventsPreservesAttributionAndAppearsInMarketingApi() throws Exception {
		String sfx = UUID.randomUUID().toString().substring(0, 6);
		LocalDateTime now = LocalDateTime.now(clock).withNano(0);
		LocalDate today = now.toLocalDate();

		User admin = userRepository.save(User.builder()
				.email("mkt-admin-" + sfx + "@agritrace.vn").passwordHash("hashed")
				.fullName("Admin MKT").role(Role.ROLE_ADMIN).locked(false).sessionVersion(1)
				.createdAt(now).updatedAt(now).build());
		User customer = userRepository.save(User.builder()
				.email("mkt-user-" + sfx + "@agritrace.vn").passwordHash("hashed")
				.fullName("Khách MKT").phone("0901234567").role(Role.ROLE_USER).locked(false).sessionVersion(1)
				.createdAt(now).updatedAt(now).build());

		Category cat = categoryRepository.save(Category.builder()
				.name("Trà sạch " + sfx).slug("tra-mkt-" + sfx).active(true).sortOrder(1)
				.createdAt(now).updatedAt(now).build());
		Product product = productRepository.save(Product.builder()
				.category(cat).name("Trà Ô Long " + sfx).slug("tra-oolong-mkt-" + sfx)
				.origin("Cầu Đất, Lâm Đồng").deliveryGroup(DeliveryGroup.STANDARD)
				.status(ProductStatus.ACTIVE).createdAt(now).updatedAt(now).build());
		ProductSku sku = skuRepository.save(ProductSku.builder()
				.product(product).skuCode("TRA-MKT-" + sfx).variantName("Hộp 200g").unit("Hộp")
				.priceVnd(150_000L).weightGrams(200).active(true).createdAt(now).updatedAt(now).build());
		Farm farm = farmRepository.save(Farm.builder()
				.code("FRM-MKT-" + sfx).name("Đồi chè " + sfx).province("Lâm Đồng")
				.active(true).createdAt(now).updatedAt(now).build());
		batchRepository.save(ProductBatch.builder()
				.batchCode("B-MKT-" + sfx).qrToken("QR-MKT-" + sfx).farm(farm).sku(sku)
				.harvestDate(today.minusDays(2)).expiryDate(today.plusDays(120))
				.receivedQty(30).onHandQty(30).status(BatchStatus.SAFE)
				.createdAt(now).updatedAt(now).build());

		CustomUserDetails customerPrincipal = CustomUserDetails.from(customer);
		CustomUserDetails adminPrincipal = CustomUserDetails.from(admin);
		MockHttpSession session = new MockHttpSession();

		// 1. Visitor lands with UTM link (PAGE_VIEW)
		mockMvc.perform(get("/")
						.param("utm_source", "facebook")
						.param("utm_medium", "cpc")
						.param("utm_campaign", "tet-2027")
						.header("User-Agent", "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) Mobile")
						.session(session))
				.andExpect(status().isOk());

		// 2. Navigates to product detail WITHOUT UTM params (Last Non-Direct keeps facebook/cpc/tet-2027)
		mockMvc.perform(get("/san-pham/" + product.getSlug()).session(session))
				.andExpect(status().isOk());

		// 3. Authenticated user adds to cart (ADD_TO_CART)
		mockMvc.perform(post("/api/cart/items")
						.session(session)
						.with(user(customerPrincipal))
						.with(csrf())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"skuId\":" + sku.getId() + ",\"saleType\":\"REGULAR\",\"qty\":2}"))
				.andExpect(status().isOk());

		// 4. Opens checkout (BEGIN_CHECKOUT) and places order #1
		mockMvc.perform(get("/thanh-toan")
						.header("User-Agent", "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) Mobile")
						.session(session)
						.with(user(customerPrincipal)))
				.andExpect(status().isOk());

		String placeOrderJson1 = """
				{
				  "idempotencyKey": "idem-mkt-1-%s",
				  "recipientName": "Khách MKT",
				  "recipientPhone": "0901234567",
				  "provinceId": 202,
				  "provinceName": "TP. Hồ Chí Minh",
				  "districtId": 1442,
				  "districtName": "Quận 1",
				  "wardCode": "20101",
				  "wardName": "Phường Bến Nghé",
				  "addressLine": "12 Lê Lợi",
				  "deliveryMode": "STANDARD_GHN",
				  "paymentMethod": "COD",
				  "lines": [{"skuId": %d, "saleType": "REGULAR", "quantity": 2, "unitPriceSnapshotVnd": 150000}]
				}
				""".formatted(sfx, sku.getId());

		String orderResp1 = mockMvc.perform(post("/api/checkout/orders")
						.session(session)
						.with(user(customerPrincipal))
						.with(csrf())
						.contentType(MediaType.APPLICATION_JSON)
						.content(placeOrderJson1))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		String orderCode1 = objectMapper.readTree(orderResp1).path("data").path("orderCode").asText();
		Order order1 = orderRepository.findByOrderCode(orderCode1).orElseThrow();

		// Place a second order in the SAME session without overwriting order #1's BEGIN_CHECKOUT link
		String placeOrderJson2 = placeOrderJson1.replace("idem-mkt-1-" + sfx, "idem-mkt-2-" + sfx);
		String orderResp2 = mockMvc.perform(post("/api/checkout/orders")
						.session(session)
						.with(user(customerPrincipal))
						.with(csrf())
						.contentType(MediaType.APPLICATION_JSON)
						.content(placeOrderJson2))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		String orderCode2 = objectMapper.readTree(orderResp2).path("data").path("orderCode").asText();
		Order order2 = orderRepository.findByOrderCode(orderCode2).orElseThrow();

		assertThat(analyticsEventRepository.findFirstByEventTypeAndOrderIdOrderByCreatedAtDescIdDesc(
				AnalyticsEventType.BEGIN_CHECKOUT, order1.getId())).isPresent();
		assertThat(analyticsEventRepository.findFirstByEventTypeAndOrderIdOrderByCreatedAtDescIdDesc(
				AnalyticsEventType.BEGIN_CHECKOUT, order2.getId())).isPresent();

		// 5. Admin completes order #1 -> triggers Backend PURCHASE event (not duplicated on second call)
		orderLifecycleService.approveCodOrder(order1.getId(), admin.getId(), admin.getEmail());
		orderLifecycleService.startPacking(order1.getId(), admin.getId(), admin.getEmail());
		orderLifecycleService.confirmHandover(order1.getId(), false, null, admin.getId(), admin.getEmail());
		orderLifecycleService.markDelivered(order1.getId(), admin.getId(), admin.getEmail());
		Order completed = orderLifecycleService.confirmCodCollected(order1.getId(), admin.getId(), admin.getEmail());
		assertThat(completed.getOrderStatus()).isEqualTo(OrderStatus.COMPLETED);

		// Idempotency guard: calling again must not duplicate PURCHASE
		analyticsTrackingService.recordPurchaseIfCompleted(completed);
		List<AnalyticsEvent> purchases = analyticsEventRepository.findAll().stream()
				.filter(e -> e.getEventType() == AnalyticsEventType.PURCHASE && order1.getId().equals(e.getOrderId()))
				.toList();
		assertThat(purchases).hasSize(1);
		assertThat(purchases.get(0).getUtmSource()).isEqualTo("facebook");
		assertThat(purchases.get(0).getUtmMedium()).isEqualTo("cpc");
		assertThat(purchases.get(0).getUtmCampaign()).isEqualTo("tet-2027");
		assertThat(purchases.get(0).getDeviceType()).isEqualTo("MOBILE");
		assertThat(purchases.get(0).isSimulated()).isFalse();

		// 6. Verify Marketing Dashboard API (REAL scope, utmSource=facebook)
		String apiJson = mockMvc.perform(get("/api/admin/dashboard/marketing")
						.param("from", today.minusDays(1).toString())
						.param("to", today.toString())
						.param("utmSource", "facebook")
						.param("dataScope", "REAL")
						.with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.dataScope").value("REAL"))
				.andExpect(jsonPath("$.data.completedOrders").value(1))
				.andExpect(jsonPath("$.data.netRevenueVnd").value(300_000L))
				.andReturn().getResponse().getContentAsString();

		JsonNode data = objectMapper.readTree(apiJson).path("data");
		JsonNode stages = data.path("funnelStages");
		assertThat(stages.size()).isEqualTo(5);
		for (int i = 0; i < 5; i++) {
			assertThat(stages.get(i).path("count").asLong()).isEqualTo(1L);
		}
		assertThat(data.path("trafficSources").get(0).path("utmSource").asText()).isEqualTo("facebook");
		assertThat(data.path("trafficSources").get(0).path("netRevenueVnd").asLong()).isEqualTo(300_000L);
	}

	@Test
	void simulatedSeederIsIdempotentAndProducesMonotonicFunnelMatchingCompletedRevenue() {
		dataSeeder.seedIfEmpty();
		analyticsDataSeeder.seedIfEmpty();
		long firstCount = analyticsEventRepository.count();
		assertThat(firstCount).isGreaterThan(0L);

		// Calling seeder again must be strictly idempotent
		analyticsDataSeeder.seedIfEmpty();
		assertThat(analyticsEventRepository.count()).isEqualTo(firstCount);

		LocalDate today = LocalDate.now(clock);
		DashboardDtos.MarketingAnalyticsDto sim = adminDashboardService.getMarketingAnalytics(
				today.minusDays(179), today, null, "SIMULATED");

		assertThat(sim.funnelStages()).hasSize(5);
		long prev = Long.MAX_VALUE;
		for (DashboardDtos.FunnelStageItem stage : sim.funnelStages()) {
			assertThat(stage.count()).isLessThanOrEqualTo(prev);
			prev = stage.count();
		}
		assertThat(sim.completedOrders()).isGreaterThan(0L);
		assertThat(sim.netRevenueVnd()).isGreaterThan(0L);
		assertThat(sim.trafficSources()).isNotEmpty();

		long sourceRevenueSum = sim.trafficSources().stream()
				.mapToLong(DashboardDtos.TrafficSourceItem::netRevenueVnd)
				.sum();
		assertThat(sourceRevenueSum).isEqualTo(sim.netRevenueVnd());

		// REAL scope must be empty when only simulated events exist
		DashboardDtos.MarketingAnalyticsDto realOnly = adminDashboardService.getMarketingAnalytics(
				today.minusDays(179), today, null, "REAL");
		assertThat(realOnly.totalEvents()).isZero();
		assertThat(realOnly.completedOrders()).isZero();
	}

	@Test
	void blogAnalyticsNeverUsesHashCodeFallbackAndEnforcesPrePurchaseLastTouch() {
		LocalDateTime now = LocalDateTime.now(clock);
		LocalDate today = now.toLocalDate();

		User author = userRepository.save(User.builder()
				.fullName("Blog Author")
				.email("blog-author-" + UUID.randomUUID() + "@agritrace.vn")
				.passwordHash("hash")
				.role(Role.ROLE_ADMIN)
				.locked(false)
				.sessionVersion(1)
				.createdAt(now)
				.updatedAt(now)
				.build());
		User buyer = userRepository.save(User.builder()
				.fullName("Blog Buyer")
				.email("blog-buyer-" + UUID.randomUUID() + "@agritrace.vn")
				.passwordHash("hash")
				.role(Role.ROLE_USER)
				.locked(false)
				.sessionVersion(1)
				.createdAt(now)
				.updatedAt(now)
				.build());

		BlogCategory cat = blogCategoryRepository.save(BlogCategory.builder()
				.name("Công thức test")
				.slug("cong-thuc-test-" + UUID.randomUUID().toString().substring(0, 6))
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());

		BlogPost postA = savePublishedPost(cat, author, "post-a-" + UUID.randomUUID().toString().substring(0, 6), "Bài A", now);
		BlogPost postB = savePublishedPost(cat, author, "post-b-" + UUID.randomUUID().toString().substring(0, 6), "Bài B", now);
		BlogPost postC = savePublishedPost(cat, author, "post-c-" + UUID.randomUUID().toString().substring(0, 6), "Bài C", now);

		// Order 1: utm_source=blog, viewed only /blog hub (no specific post) -> channel-level only, 0 post attribution
		Order ordChannelOnly = saveCompletedOrder(buyer, "ORD-BLOG-CH-" + UUID.randomUUID().toString().substring(0, 6), 150_000L, now.minusMinutes(20));
		analyticsEventRepository.saveAll(List.of(
				AnalyticsEvent.builder().eventType(AnalyticsEventType.PAGE_VIEW).sessionId("sid-blog-hub").pagePath("/blog")
						.utmSource("blog").utmMedium("referral").deviceType("DESKTOP").simulated(false).createdAt(now.minusMinutes(30)).build(),
				AnalyticsEvent.builder().eventType(AnalyticsEventType.PAGE_VIEW).sessionId("sid-blog-hub").pagePath("/blog/cong-thuc")
						.utmSource("blog").utmMedium("referral").deviceType("DESKTOP").simulated(false).createdAt(now.minusMinutes(25)).build(),
				AnalyticsEvent.builder().eventType(AnalyticsEventType.PURCHASE).sessionId("sid-blog-hub").orderId(ordChannelOnly.getId())
						.pagePath("/tai-khoan/don-hang").utmSource("blog").utmMedium("referral").deviceType("DESKTOP").simulated(false).createdAt(now.minusMinutes(20)).build()
		));

		// Order 2: viewed postA (-30m) -> postB (-20m) -> PURCHASE (-10m) -> postC (-1m, AFTER purchase!)
		// Must attribute to postB ONLY (last-touch BEFORE purchase), NOT postA and NOT postC
		Order ordPrePurchase = saveCompletedOrder(buyer, "ORD-BLOG-LT-" + UUID.randomUUID().toString().substring(0, 6), 250_000L, now.minusMinutes(10));
		analyticsEventRepository.saveAll(List.of(
				AnalyticsEvent.builder().eventType(AnalyticsEventType.PAGE_VIEW).sessionId("sid-last-touch").pagePath("/blog/" + postA.getSlug())
						.utmSource("google").utmMedium("organic").deviceType("MOBILE").simulated(false).createdAt(now.minusMinutes(30)).build(),
				AnalyticsEvent.builder().eventType(AnalyticsEventType.PAGE_VIEW).sessionId("sid-last-touch").pagePath("/blog/" + postB.getSlug())
						.utmSource("google").utmMedium("organic").deviceType("MOBILE").simulated(false).createdAt(now.minusMinutes(20)).build(),
				AnalyticsEvent.builder().eventType(AnalyticsEventType.PURCHASE).sessionId("sid-last-touch").orderId(ordPrePurchase.getId())
						.pagePath("/tai-khoan/don-hang").utmSource("google").utmMedium("organic").deviceType("MOBILE").simulated(false).createdAt(now.minusMinutes(10)).build(),
				AnalyticsEvent.builder().eventType(AnalyticsEventType.PAGE_VIEW).sessionId("sid-last-touch").pagePath("/blog/" + postC.getSlug())
						.utmSource("google").utmMedium("organic").deviceType("MOBILE").simulated(false).createdAt(now.minusMinutes(1)).build()
		));

		DashboardDtos.BlogAnalyticsDto blogDto = adminDashboardService.getBlogAnalytics(today.minusDays(1), today);

		// Only 3 valid post page views (postA, postB, postC); /blog and /blog/cong-thuc must NOT be counted as post views
		assertThat(blogDto.totalViews()).isEqualTo(3L);
		// Channel total includes both ordChannelOnly (utm_source=blog) and ordPrePurchase (assisted by postB)
		assertThat(blogDto.attributedOrders()).isEqualTo(2L);
		assertThat(blogDto.attributedRevenueVnd()).isEqualTo(400_000L);

		DashboardDtos.BlogTopPostItem itemA = blogDto.topPosts().stream().filter(p -> p.postId().equals(postA.getId())).findFirst().orElseThrow();
		DashboardDtos.BlogTopPostItem itemB = blogDto.topPosts().stream().filter(p -> p.postId().equals(postB.getId())).findFirst().orElseThrow();
		DashboardDtos.BlogTopPostItem itemC = blogDto.topPosts().stream().filter(p -> p.postId().equals(postC.getId())).findFirst().orElseThrow();

		assertThat(itemA.views()).isEqualTo(1L);
		assertThat(itemA.attributedOrders()).isZero();
		assertThat(itemA.attributedRevenueVnd()).isZero();

		assertThat(itemB.views()).isEqualTo(1L);
		assertThat(itemB.attributedOrders()).isEqualTo(1L);
		assertThat(itemB.attributedRevenueVnd()).isEqualTo(250_000L);

		assertThat(itemC.views()).isEqualTo(1L);
		assertThat(itemC.attributedOrders()).isZero();
		assertThat(itemC.attributedRevenueVnd()).isZero();
	}

	private BlogPost savePublishedPost(BlogCategory cat, User author, String slug, String title, LocalDateTime now) {
		return blogPostRepository.save(BlogPost.builder()
				.category(cat)
				.author(author)
				.postType(BlogPostType.ARTICLE)
				.status(BlogPostStatus.PUBLISHED)
				.title(title)
				.slug(slug)
				.excerpt("Tóm tắt " + title)
				.content("<p>Nội dung " + title + "</p>")
				.publishedAt(now.minusDays(1))
				.createdAt(now.minusDays(1))
				.updatedAt(now.minusDays(1))
				.build());
	}

	private Order saveCompletedOrder(User buyer, String code, long subtotalVnd, LocalDateTime completedAt) {
		return orderRepository.save(Order.builder()
				.orderCode(code)
				.user(buyer)
				.idempotencyKey("IDEM-" + code)
				.cartHash("HASH-" + code)
				.orderStatus(OrderStatus.COMPLETED)
				.paymentMethod(PaymentMethod.COD)
				.paymentStatus(PaymentStatus.PAID)
				.deliveryMode(DeliveryMode.FRESH_SAME_DAY)
				.shipmentStatus(ShipmentStatus.DELIVERED)
				.recipientName(buyer.getFullName())
				.recipientPhone("0909123456")
				.provinceId(202)
				.provinceName("TP. Hồ Chí Minh")
				.districtId(1454)
				.districtName("Quận 1")
				.wardCode("21201")
				.wardName("Phường Bến Nghé")
				.addressLine("12 Nguyễn Huệ")
				.containsFresh(true)
				.totalWeightGrams(500)
				.subtotalVnd(subtotalVnd)
				.shippingFeeVnd(0L)
				.totalAmountVnd(subtotalVnd)
				.carrierLabel("AgriTrace Express")
				.completedAt(completedAt)
				.stockDeducted(true)
				.stockReleased(false)
				.createdAt(completedAt.minusMinutes(15))
				.updatedAt(completedAt)
				.build());
	}
}
