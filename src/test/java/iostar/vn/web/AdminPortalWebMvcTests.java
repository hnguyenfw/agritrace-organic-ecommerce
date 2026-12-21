package iostar.vn.web;

import iostar.vn.auth.AuthService;
import iostar.vn.auth.CustomUserDetails;
import iostar.vn.auth.Role;
import iostar.vn.auth.User;
import iostar.vn.auth.UserRepository;
import iostar.vn.catalog.CatalogService;
import iostar.vn.catalog.Category;
import iostar.vn.catalog.DeliveryGroup;
import iostar.vn.catalog.Product;
import iostar.vn.catalog.ProductSku;
import iostar.vn.catalog.ProductStatus;
import iostar.vn.farm.Farm;
import iostar.vn.farm.FarmService;
import iostar.vn.flashsale.FlashSaleCampaignRepository;
import iostar.vn.inventory.BatchStatus;
import iostar.vn.inventory.InventoryService;
import iostar.vn.inventory.ProductBatch;
import iostar.vn.inventory.ProductBatchRepository;
import iostar.vn.order.CheckoutDtos;
import iostar.vn.order.FefoOrderService;
import iostar.vn.order.Order;
import iostar.vn.order.PaymentMethod;
import iostar.vn.settings.SystemSettingsService;
import iostar.vn.shipping.DeliveryMode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminPortalWebMvcTests {

	private static final List<String> MVP_ADMIN_ROUTES = List.of(
			"/admin/dashboard",
			"/admin/danh-muc",
			"/admin/san-pham",
			"/admin/nong-trai",
			"/admin/lo-hang",
			"/admin/flash-sale",
			"/admin/don-hang",
			"/admin/doi-soat",
			"/admin/cau-hinh",
			"/admin/nguoi-dung"
	);

	private static final List<String> FORBIDDEN_DEAD_LINKS = List.of(
			"/admin/voucher",
			"/admin/blog",
			"/admin/khieu-nai",
			"/admin/danh-gia",
			"/admin/nhat-ky-bao-mat"
	);

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private AuthService authService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private CatalogService catalogService;

	@Autowired
	private FarmService farmService;

	@Autowired
	private InventoryService inventoryService;

	@Autowired
	private ProductBatchRepository productBatchRepository;

	@Autowired
	private FlashSaleCampaignRepository flashSaleCampaignRepository;

	@Autowired
	private FefoOrderService fefoOrderService;

	@Autowired
	private SystemSettingsService systemSettingsService;

	@Autowired
	private Clock clock;

	private CustomUserDetails adminPrincipal;
	private CustomUserDetails userPrincipal;
	private Farm seededFarm;
	private ProductSku seededSku;
	private ProductBatch nearExpiryBatch;
	private Order seededOrder;

	@BeforeEach
	void setUp() {
		systemSettingsService.ensureDefaults();
		String suffix = UUID.randomUUID().toString().substring(0, 6).toUpperCase();

		User adminUser = authService.createAdminUser(
				"Admin Test " + suffix,
				"admin-" + suffix.toLowerCase() + "@agritrace.vn",
				"Admin@123",
				null,
				"TEST"
		);
		User normalUser = authService.register(
				"User Test " + suffix,
				"user-" + suffix.toLowerCase() + "@agritrace.vn",
				"User@123",
				"User@123"
		);
		assertThat(adminUser.getRole()).isEqualTo(Role.ROLE_ADMIN);
		assertThat(normalUser.getRole()).isEqualTo(Role.ROLE_USER);

		adminPrincipal = CustomUserDetails.from(adminUser);
		userPrincipal = CustomUserDetails.from(normalUser);

		Category category = catalogService.saveCategory(
				new CatalogService.CategoryCommand(null, "Rau củ " + suffix, null, "Rau sạch", null, 1, true),
				adminUser.getId(), adminUser.getEmail()
		);
		Product product = catalogService.saveProductWithImages(
				new CatalogService.ProductCommand(
						null, category.getId(), "Dâu tây " + suffix, null,
						"Dâu Đà Lạt", "Mô tả chi tiết", "Đà Lạt", "Nông trại Xanh",
						"VietGAP", DeliveryGroup.FRESH, ProductStatus.ACTIVE, true
				),
				List.of(), adminUser.getId(), adminUser.getEmail()
		);
		seededSku = catalogService.saveSku(
				new CatalogService.SkuCommand(
						null, product.getId(), "SKU-" + suffix, "Hộp 500g", "Hộp",
						120_000L, 150_000L, 500, true
				),
				adminUser.getId(), adminUser.getEmail()
		);
		seededFarm = farmService.saveFarm(
				new FarmService.FarmCommand(
						null, "FRM-" + suffix, "Nông trại " + suffix, "Lâm Đồng",
						"Đà Lạt", "3 ha", "An", "0900000000", "farm@agritrace.vn", "Mô tả", true
				),
				adminUser.getId(), adminUser.getEmail()
		);

		LocalDate today = LocalDate.now(clock);
		inventoryService.createBatch(
				new InventoryService.CreateBatchCommand(
						"SAFE-" + suffix, seededFarm.getId(), seededSku.getId(),
						today.minusDays(1), today.plusDays(10), 20, null, "Lô an toàn"
				),
				adminUser.getId(), adminUser.getEmail()
		);
		nearExpiryBatch = inventoryService.createBatch(
				new InventoryService.CreateBatchCommand(
						"NEAR-" + suffix, seededFarm.getId(), seededSku.getId(),
						today.minusDays(2), today.plusDays(1), 10, null, "Lô cận hạn"
				),
				adminUser.getId(), adminUser.getEmail()
		);
		assertThat(nearExpiryBatch.getStatus()).isEqualTo(BatchStatus.NEAR_EXPIRY);

		seededOrder = fefoOrderService.placeOrder(
				normalUser.getId(),
				new CheckoutDtos.CheckoutRequest(
						"idem-" + suffix,
						List.of(new CheckoutDtos.CheckoutLineRequest(
								seededSku.getId(), iostar.vn.cart.SaleType.REGULAR, null, 2, seededSku.getPriceVnd())),
						"Nguyễn Văn Test",
						"0901234567",
						202,
						"TP. Hồ Chí Minh",
						1442,
						"Quận 1",
						"20101",
						"Phường Bến Nghé",
						"123 Lê Lợi",
						DeliveryMode.WAREHOUSE_PICKUP,
						PaymentMethod.COD,
						"Giao giờ hành chính"
				)
		).order();
	}

	@Test
	void roleUserGets403OnAllAdminRoutesAndDashboardApis() throws Exception {
		for (String route : MVP_ADMIN_ROUTES) {
			mockMvc.perform(get(route).with(user(userPrincipal)))
					.andExpect(status().isForbidden());
		}
		mockMvc.perform(get("/admin/don-hang/" + seededOrder.getId()).with(user(userPrincipal)))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/admin/dashboard/summary").with(user(userPrincipal)))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/admin/dashboard/charts").with(user(userPrincipal)))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/admin/dashboard/alerts").with(user(userPrincipal)))
				.andExpect(status().isForbidden());
	}

	@Test
	void roleAdminGets200OnAll10ModulesWithUnifiedBrandAndZeroDeadLinks() throws Exception {
		for (String route : MVP_ADMIN_ROUTES) {
			MvcResult result = mockMvc.perform(get(route).with(user(adminPrincipal)))
					.andExpect(status().isOk())
					.andReturn();
			String html = result.getResponse().getContentAsString();

			assertThat(html).contains("AgriTrace");
			assertThat(html).doesNotContain("NôngTrực QR");
			for (String forbidden : FORBIDDEN_DEAD_LINKS) {
				assertThat(html)
						.as("Route %s must not link to deferred route %s", route, forbidden)
						.doesNotContain(forbidden);
			}
		}
	}

	@Test
	void dashboardContainsSixKpiCardsChartCanvasSlotsAndApisReturn200() throws Exception {
		String html = mockMvc.perform(get("/admin/dashboard").with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString();

		for (int i = 1; i <= 6; i++) {
			assertThat(html).contains("KPI-00" + i);
		}
		assertThat(html).contains("id=\"dashboard-combo-chart\"");
		assertThat(html).contains("id=\"dashboard-batch-status-chart\"");
		assertThat(html).contains("id=\"alert-near-expiry\"");
		assertThat(html).contains("id=\"alert-expired\"");
		assertThat(html).contains("id=\"alert-vnpay-reconcile\"");
		assertThat(html).contains("id=\"alert-refund-pending\"");

		mockMvc.perform(get("/api/admin/dashboard/summary").with(user(adminPrincipal)))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/admin/dashboard/charts").with(user(adminPrincipal)))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/admin/dashboard/alerts").with(user(adminPrincipal)))
				.andExpect(status().isOk());
	}

	@Test
	void batchTabsRenderAndDataSourceLabelIsLockedWithoutFreeTextOverride() throws Exception {
		for (String tab : List.of("batches", "timeline", "qr", "adjustments")) {
			String html = mockMvc.perform(get("/admin/lo-hang")
							.param("tab", tab)
							.param("batchId", String.valueOf(nearExpiryBatch.getId()))
							.with(user(adminPrincipal)))
					.andExpect(status().isOk())
					.andReturn()
					.getResponse()
					.getContentAsString();

			assertThat(html).doesNotContain("name=\"dataSourceLabel\"");
			assertThat(html).doesNotContain("NôngTrực QR");
			if ("qr".equals(tab)) {
				assertThat(html).contains("/qr/" + nearExpiryBatch.getQrToken() + ".png");
			}
		}

		LocalDate today = LocalDate.now(clock);
		String customCode = "LOCKED-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
		mockMvc.perform(post("/admin/lo-hang")
						.with(user(adminPrincipal))
						.with(csrf())
						.param("batchCode", customCode)
						.param("farmId", String.valueOf(seededFarm.getId()))
						.param("skuId", String.valueOf(seededSku.getId()))
						.param("harvestDate", today.toString())
						.param("expiryDate", today.plusDays(8).toString())
						.param("receivedQty", "5")
						.param("dataSourceLabel", "SPOOFED LABEL"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/admin/lo-hang?tab=batches"));

		ProductBatch saved = productBatchRepository.findByBatchCode(customCode).orElseThrow();
		assertThat(saved.getDataSourceLabel()).isEqualTo(ProductBatch.DEFAULT_DATA_SOURCE_LABEL);
	}

	@Test
	void flashSaleD5PresetOrderDetailAndReconciliationWork() throws Exception {
		mockMvc.perform(post("/admin/flash-sale/d5-preset")
						.with(user(adminPrincipal))
						.with(csrf())
						.param("batchId", String.valueOf(nearExpiryBatch.getId())))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/admin/flash-sale"));

		assertThat(flashSaleCampaignRepository.existsByBatchIdAndActiveTrue(nearExpiryBatch.getId())).isTrue();

		String orderHtml = mockMvc.perform(get("/admin/don-hang/" + seededOrder.getId()).with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString();
		assertThat(orderHtml).contains("1. Trạng thái đơn hàng");
		assertThat(orderHtml).contains("2. Trạng thái thanh toán");
		assertThat(orderHtml).contains("3. Trạng thái vận chuyển");
		assertThat(orderHtml).contains("Phiếu soạn hàng FEFO");

		String reconHtml = mockMvc.perform(get("/admin/doi-soat").with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString();
		assertThat(reconHtml).contains("Chạy quét QueryDR ngay");
		assertThat(reconHtml).contains("id=\"refund-modal\"");
	}
}
