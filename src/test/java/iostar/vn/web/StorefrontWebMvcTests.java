package iostar.vn.web;

import iostar.vn.auth.AuthService;
import iostar.vn.auth.CustomUserDetails;
import iostar.vn.auth.PasswordResetTokenRepository;
import iostar.vn.auth.User;
import iostar.vn.auth.UserRepository;
import iostar.vn.catalog.CatalogService;
import iostar.vn.catalog.Category;
import iostar.vn.catalog.CategoryRepository;
import iostar.vn.catalog.DeliveryGroup;
import iostar.vn.catalog.Product;
import iostar.vn.catalog.ProductRepository;
import iostar.vn.catalog.ProductSku;
import iostar.vn.catalog.ProductSkuRepository;
import iostar.vn.catalog.ProductStatus;
import iostar.vn.farm.CertificationScopeType;
import iostar.vn.farm.CertificationType;
import iostar.vn.farm.Farm;
import iostar.vn.farm.FarmCertificationRepository;
import iostar.vn.farm.FarmRepository;
import iostar.vn.farm.FarmService;
import iostar.vn.flashsale.FlashSaleCampaignRepository;
import iostar.vn.inventory.CultivationLog;
import iostar.vn.inventory.CultivationLogRepository;
import iostar.vn.inventory.CultivationStage;
import iostar.vn.inventory.InventoryAdjustmentRepository;
import iostar.vn.inventory.InventoryService;
import iostar.vn.inventory.ProductBatch;
import iostar.vn.inventory.ProductBatchRepository;
import iostar.vn.order.CheckoutDtos;
import iostar.vn.order.FefoOrderService;
import iostar.vn.order.Order;
import iostar.vn.order.OrderRepository;
import iostar.vn.order.PaymentMethod;
import iostar.vn.payment.PaymentTransactionRepository;
import iostar.vn.payment.VnpayService;
import iostar.vn.shipping.DeliveryMode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class StorefrontWebMvcTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private CatalogService catalogService;

	@Autowired
	private FarmService farmService;

	@Autowired
	private InventoryService inventoryService;

	@Autowired
	private AuthService authService;

	@Autowired
	private FefoOrderService fefoOrderService;

	@Autowired
	private VnpayService vnpayService;

	@Autowired
	private Clock clock;

	@Autowired
	private PaymentTransactionRepository paymentTransactionRepository;
	@Autowired
	private OrderRepository orderRepository;
	@Autowired
	private FlashSaleCampaignRepository flashSaleCampaignRepository;
	@Autowired
	private CultivationLogRepository cultivationLogRepository;
	@Autowired
	private InventoryAdjustmentRepository inventoryAdjustmentRepository;
	@Autowired
	private ProductBatchRepository productBatchRepository;
	@Autowired
	private FarmCertificationRepository farmCertificationRepository;
	@Autowired
	private FarmRepository farmRepository;
	@Autowired
	private ProductSkuRepository productSkuRepository;
	@Autowired
	private ProductRepository productRepository;
	@Autowired
	private CategoryRepository categoryRepository;
	@Autowired
	private PasswordResetTokenRepository passwordResetTokenRepository;
	@Autowired
	private UserRepository userRepository;

	private Category activeCategory;
	private Product activeProduct;
	private Product inactiveProduct;
	private ProductSku activeSku;
	private ProductBatch safeBatch;
	private ProductBatch recalledBatch;
	private ProductBatch inactiveProdBatch;
	private User testCustomer;

	@BeforeEach
	void setUp() {
		paymentTransactionRepository.deleteAll();
		orderRepository.deleteAll();
		flashSaleCampaignRepository.deleteAll();
		cultivationLogRepository.deleteAll();
		inventoryAdjustmentRepository.deleteAll();
		productBatchRepository.deleteAll();
		farmCertificationRepository.deleteAll();
		farmRepository.deleteAll();
		productSkuRepository.deleteAll();
		productRepository.deleteAll();
		categoryRepository.deleteAll();
		passwordResetTokenRepository.deleteAll();
		userRepository.deleteAll();

		LocalDate today = LocalDate.now(clock);

		activeCategory = catalogService.saveCategory(
				new CatalogService.CategoryCommand(null, "Trái cây tươi", "trai-cay-tuoi",
						"Trái cây tuyển chọn", "/images/products/agri_mango_caolanh_1797776544924.jpg", 1, true),
				null, "SYSTEM");

		activeProduct = catalogService.saveProductWithImages(
				new CatalogService.ProductCommand(null, activeCategory.getId(), "Xoài cát Cao Lãnh", "xoai-cat-cao-lanh",
						"Xoài chín cây thơm ngọt", "Mô tả chi tiết xoài cát", "Đồng Tháp",
						DeliveryGroup.STANDARD, ProductStatus.ACTIVE, true),
				List.of(), null, "SYSTEM");
		activeProduct.setPrimaryImageUrl("/images/products/agri_mango_caolanh_1797776544924.jpg");
		activeProduct = productRepository.save(activeProduct);

		activeSku = catalogService.saveSku(
				new CatalogService.SkuCommand(null, activeProduct.getId(), "XOAI-1KG", "Túi 1kg", "túi",
						95_000L, 115_000L, 1000, true),
				null, "SYSTEM");

		inactiveProduct = catalogService.saveProductWithImages(
				new CatalogService.ProductCommand(null, activeCategory.getId(), "Trà cổ thụ tạm ngưng", "tra-co-thu-tam-ngung",
						"Ngừng bán", "Mô tả", "Thái Nguyên",
						DeliveryGroup.STANDARD, ProductStatus.INACTIVE, false),
				List.of(), null, "SYSTEM");
		ProductSku inactiveSku = catalogService.saveSku(
				new CatalogService.SkuCommand(null, inactiveProduct.getId(), "TRA-200G", "Hộp 200g", "hộp",
						180_000L, null, 200, true),
				null, "SYSTEM");

		Farm farm = farmService.saveFarm(
				new FarmService.FarmCommand(null, "FARM-DL", "Nông trại Cao Lãnh", "Đồng Tháp",
						"Xã Tịnh Thới, TP. Cao Lãnh", "12 ha", "Anh Ba", "0901234567", "farm@agritrace.vn",
						"Nông trại xoài đạt chuẩn VietGAP", true),
				null, "SYSTEM");

		farmService.saveCertification(
				new FarmService.CertificationCommand(null, farm.getId(), CertificationType.VIETGAP, "VG-2026-001",
						"Bộ NN&PTNT", today.minusDays(60), today.plusDays(180),
						CertificationScopeType.ALL_FARM, Set.of(), Set.of(),
						"/images/products/agri_mango_caolanh_1797776544924.jpg", null),
				null, "SYSTEM");

		safeBatch = inventoryService.createBatch(
				new InventoryService.CreateBatchCommand("AT-TEST-SAFE-01", farm.getId(), activeSku.getId(),
						today.minusDays(5), today.plusDays(30), 50, null, null),
				null, "SYSTEM");

		CultivationLog logV1 = inventoryService.appendCultivationLog(
				new InventoryService.AppendLogCommand(safeBatch.getId(), CultivationStage.HARVESTING,
						today.minusDays(5), "Thu hoạch xoài đợt 1 (bản gốc)", null),
				null, null, "SYSTEM");
		inventoryService.correctCultivationLog(
				logV1.getId(),
				new InventoryService.AppendLogCommand(safeBatch.getId(), CultivationStage.HARVESTING,
						today.minusDays(5), "Thu hoạch xoài đợt 1 (đã đính chính trọng lượng)", "Nhập nhầm số cân"),
				null, null, "SYSTEM");

		recalledBatch = inventoryService.createBatch(
				new InventoryService.CreateBatchCommand("AT-TEST-REC-01", farm.getId(), activeSku.getId(),
						today.minusDays(10), today.plusDays(15), 20, null, null),
				null, "SYSTEM");
		inventoryService.markBatchRecalled(recalledBatch.getId(), "Phát hiện dư lượng thử nghiệm", null, "SYSTEM");

		inactiveProdBatch = inventoryService.createBatch(
				new InventoryService.CreateBatchCommand("AT-TEST-INACT-01", farm.getId(), inactiveSku.getId(),
						today.minusDays(3), today.plusDays(60), 10, null, null),
				null, "SYSTEM");

		testCustomer = authService.register("Khách Test", "customer-web@agritrace.vn", "Secret123!", "Secret123!");
	}

	@Test
	void allPublicStorefrontRoutesReturn200WithAgriTraceBrandAndZeroDeadLinks() throws Exception {
		List<String> routes = List.of(
				"/",
				"/san-pham",
				"/danh-muc/trai-cay-tuoi",
				"/san-pham/xoai-cat-cao-lanh",
				"/flash-sale",
				"/truy-xuat",
				"/truy-xuat/" + safeBatch.getQrToken(),
				"/nong-trai",
				"/blog",
				"/gio-hang",
				"/dang-nhap",
				"/dang-ky",
				"/quen-mat-khau",
				"/dat-lai-mat-khau?token=demo"
		);

		for (String route : routes) {
			MvcResult res = mockMvc.perform(get(route))
					.andExpect(status().isOk())
					.andReturn();
			String html = res.getResponse().getContentAsString();
			assertThat(html).as("Route %s contains AgriTrace", route).contains("AgriTrace");
			assertThat(html).as("Route %s must not contain old brand", route).doesNotContain("NôngTrực QR");
			assertThat(html).as("Route %s links to live /blog", route).contains("href=\"/blog\"");
			assertThat(html).as("Route %s must not link /goc-xanh", route).doesNotContain("href=\"/goc-xanh\"");
		}
	}

	@Test
	void qrPngEndpointAndPassportMarkupVerifyT21Requirements() throws Exception {
		// QR PNG generated non-empty
		MvcResult qrRes = mockMvc.perform(get("/qr/" + safeBatch.getQrToken() + ".png"))
				.andExpect(status().isOk())
				.andExpect(content().contentType(MediaType.IMAGE_PNG))
				.andReturn();
		assertThat(qrRes.getResponse().getContentAsByteArray()).isNotEmpty();

		// Active product passport shows provenance label, cert badge, history toggle, and repurchase CTA
		String activePassportHtml = mockMvc.perform(get("/truy-xuat/" + safeBatch.getQrToken()))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		assertThat(activePassportHtml)
				.contains("Thông tin do AgriTrace ghi nhận")
				.contains("Đã đính kèm bản sao chứng nhận")
				.contains("Xem lịch sử phiên bản (2)")
				.contains("Mua lại sản phẩm này")
				.contains("/san-pham/xoai-cat-cao-lanh");

		// Recalled batch shows red warning banner
		String recalledHtml = mockMvc.perform(get("/truy-xuat/" + recalledBatch.getQrToken()))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		assertThat(recalledHtml)
				.contains("trace-warning-banner")
				.contains("CẢNH BÁO THU HỒI")
				.contains("Phát hiện dư lượng thử nghiệm");

		// Task 3 deferred note: inactive product returns 404 on PDP, 200 on QR passport with alternate CTA
		mockMvc.perform(get("/san-pham/tra-co-thu-tam-ngung"))
				.andExpect(status().isNotFound());

		String inactivePassportHtml = mockMvc.perform(get("/truy-xuat/" + inactiveProdBatch.getQrToken()))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		assertThat(inactivePassportHtml)
				.contains("Xem sản phẩm tương tự")
				.doesNotContain("Mua lại sản phẩm này");
	}

	@Test
	void allSixCopiedStaticAssetsExistNonEmptyAndCssJsServed() throws Exception {
		Path staticRoot = Path.of("src/main/resources/static");
		List<String> requiredAssets = List.of(
				"favicon.png",
				"images/products/agri_dragonfruit_binhthuan_1797776546396.jpg",
				"images/products/agri_mango_caolanh_1797776544924.jpg",
				"images/products/agri_rice_st25_1797776546878.jpg",
				"images/products/agri_strawberry_dalat_1797776545435.jpg",
				"images/products/agri_tea_thainguyen_1797776548214.jpg"
		);
		for (String rel : requiredAssets) {
			Path file = staticRoot.resolve(rel);
			assertThat(Files.exists(file)).as("Missing asset: %s", rel).isTrue();
			assertThat(Files.size(file)).as("Empty asset: %s", rel).isGreaterThan(0L);
		}

		mockMvc.perform(get("/css/storefront.css")).andExpect(status().isOk());
		mockMvc.perform(get("/css/v2/tokens.css")).andExpect(status().isOk());
		mockMvc.perform(get("/css/v2/components.css")).andExpect(status().isOk());
		mockMvc.perform(get("/css/v2/layout.css")).andExpect(status().isOk());
		mockMvc.perform(get("/css/v2/home.css")).andExpect(status().isOk());
		mockMvc.perform(get("/js/storefront.js")).andExpect(status().isOk());
		mockMvc.perform(get("/favicon.png")).andExpect(status().isOk());
	}

	@Test
	void guestCartMergeRejectsMoreThan50ItemsAndForgotPasswordShowsDemoResetLink() throws Exception {
		StringBuilder bigArray = new StringBuilder("[");
		for (int i = 0; i < 51; i++) {
			if (i > 0) bigArray.append(',');
			bigArray.append("{\"skuId\":").append(activeSku.getId())
					.append(",\"saleType\":\"REGULAR\",\"qty\":1,\"unitPriceSnapshotVnd\":95000}");
		}
		bigArray.append(']');

		mockMvc.perform(post("/api/cart/sync/merge")
						.with(user(CustomUserDetails.from(testCustomer)))
						.with(csrf())
						.contentType(MediaType.APPLICATION_JSON)
						.content(bigArray.toString()))
				.andExpect(status().isBadRequest());

		String forgotHtml = mockMvc.perform(post("/quen-mat-khau")
						.with(csrf())
						.param("email", "customer-web@agritrace.vn"))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		assertThat(forgotHtml)
				.contains("demo-box")
				.contains("/dat-lai-mat-khau?token=");
	}

	@Test
	void vnpaySimulatorRendersQrSectionWithoutScenarioButtons() throws Exception {
		CheckoutDtos.CheckoutResult result = fefoOrderService.placeOrder(
				testCustomer.getId(),
				new CheckoutDtos.CheckoutRequest(
						UUID.randomUUID().toString(),
						List.of(new CheckoutDtos.CheckoutLineRequest(
								activeSku.getId(), iostar.vn.cart.SaleType.REGULAR, null, 1, 95_000L)),
						"Khách Test", "0901234567", null, null, null, null, null, null, null,
						DeliveryMode.WAREHOUSE_PICKUP, PaymentMethod.VNPAY, "Test sim"
				));
		Order order = result.order();
		String payUrl = vnpayService.createPaymentUrl(order, "127.0.0.1");
		String query = payUrl.substring(payUrl.indexOf('?'));

		String html = mockMvc.perform(get("/sandbox/vnpay/pay" + query))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();

		assertThat(html)
				.contains("/sandbox/vnpay/qr.png")
				.contains("/sandbox/vnpay/mobile-confirm")
				.contains("Quét mã QR để thanh toán tự động")
				.doesNotContain("sim-grid")
				.doesNotContain("1. Thanh toán thành công (IPN + Return)")
				.doesNotContain("2. Thành công nhưng trễ IPN")
				.doesNotContain("3. Khách hủy / thanh toán thất bại")
				.doesNotContain("4. Bỏ dở không thanh toán")
				.doesNotContain("5. Giả lập lỗi mạng / lệch số tiền QueryDR");
	}

	@Test
	void reviewFixesAliasesEncodingAndAvailabilityGuard() throws Exception {
		// Alias /thanh-toan/vnpay-return is permitAll (not shadowed by /thanh-toan/** authenticated)
		mockMvc.perform(get("/thanh-toan/vnpay-return"))
				.andExpect(status().isOk());

		// /truy-xuat?code=... URL-encodes the path segment
		MvcResult redir = mockMvc.perform(get("/truy-xuat").param("code", "AT TEST/01"))
				.andExpect(status().is3xxRedirection())
				.andReturn();
		assertThat(redir.getResponse().getRedirectedUrl()).isEqualTo("/truy-xuat/AT%20TEST%2F01");

		// /api/products/{id}/availability returns 200 for ACTIVE and 404 JSON for INACTIVE
		mockMvc.perform(get("/api/products/" + activeProduct.getId() + "/availability"))
				.andExpect(status().isOk())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));

		mockMvc.perform(get("/api/products/" + inactiveProduct.getId() + "/availability"))
				.andExpect(status().isNotFound())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
	}
}
