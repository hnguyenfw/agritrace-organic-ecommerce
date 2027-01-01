package iostar.vn;

import iostar.vn.auth.CustomUserDetails;
import iostar.vn.auth.User;
import iostar.vn.auth.UserRepository;
import iostar.vn.cart.SaleType;
import iostar.vn.catalog.CategoryRepository;
import iostar.vn.catalog.ProductRepository;
import iostar.vn.catalog.ProductSku;
import iostar.vn.catalog.ProductSkuRepository;
import iostar.vn.dashboard.AdminDashboardService;
import iostar.vn.dashboard.DashboardDtos;
import iostar.vn.farm.FarmRepository;
import iostar.vn.flashsale.FlashSaleCampaignRepository;
import iostar.vn.inventory.AdjustmentReason;
import iostar.vn.inventory.InventoryService;
import iostar.vn.inventory.ProductBatch;
import iostar.vn.inventory.ProductBatchRepository;
import iostar.vn.order.CheckoutDtos;
import iostar.vn.order.FefoOrderService;
import iostar.vn.order.OrderRepository;
import iostar.vn.order.OrderStatus;
import iostar.vn.order.PaymentMethod;
import iostar.vn.order.PaymentStatus;
import iostar.vn.payment.PaymentTransaction;
import iostar.vn.payment.PaymentTransactionRepository;
import iostar.vn.payment.PaymentTransactionStatus;
import iostar.vn.seed.DataSeeder;
import iostar.vn.shipping.DeliveryMode;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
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
@TestPropertySource(properties = {
		"agritrace.seed.enabled=true",
		"agritrace.seed.load-enabled=false",
		"spring.datasource.url=jdbc:h2:mem:agritrace_e2e;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;TIME ZONE=+07:00"
})
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class EndToEndMvpAcceptanceTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private DataSeeder dataSeeder;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private CategoryRepository categoryRepository;

	@Autowired
	private FarmRepository farmRepository;

	@Autowired
	private ProductRepository productRepository;

	@Autowired
	private ProductSkuRepository productSkuRepository;

	@Autowired
	private ProductBatchRepository productBatchRepository;

	@Autowired
	private FlashSaleCampaignRepository flashSaleCampaignRepository;

	@Autowired
	private OrderRepository orderRepository;

	@Autowired
	private PaymentTransactionRepository paymentTransactionRepository;

	@Autowired
	private FefoOrderService fefoOrderService;

	@Autowired
	private InventoryService inventoryService;

	@Autowired
	private AdminDashboardService adminDashboardService;

	@Autowired
	private Clock clock;

	@Test
	@Order(1)
	void defaultSeedPopulatesExpectedCuratedCountsAndIsIdempotent() {
		assertThat(userRepository.count()).isEqualTo(2);
		assertThat(categoryRepository.count()).isEqualTo(5);
		assertThat(farmRepository.count()).isEqualTo(6);
		assertThat(productRepository.count()).isEqualTo(20);
		assertThat(productSkuRepository.count()).isEqualTo(36);
		assertThat(productBatchRepository.count()).isEqualTo(45);
		assertThat(flashSaleCampaignRepository.count()).isEqualTo(4);
		assertThat(orderRepository.count()).isEqualTo(14);
		assertThat(paymentTransactionRepository.findByTxnRef(DataSeeder.RECON_DEMO_TXN_REF))
				.isPresent()
				.get()
				.extracting(PaymentTransaction::getStatus)
				.isEqualTo(PaymentTransactionStatus.NEEDS_RECONCILIATION);

		// Re-running seedIfEmpty must be strictly idempotent
		dataSeeder.seedIfEmpty();
		assertThat(userRepository.count()).isEqualTo(2);
		assertThat(productRepository.count()).isEqualTo(20);
		assertThat(productBatchRepository.count()).isEqualTo(45);
		assertThat(orderRepository.count()).isEqualTo(14);
	}

	@Test
	@Order(2)
	void demoLoginsAuthenticateWithRoleBasedRedirectsAndIsolation() throws Exception {
		// Admin login
		mockMvc.perform(post("/dang-nhap")
						.with(csrf())
						.param("email", DataSeeder.ADMIN_EMAIL)
						.param("password", DataSeeder.ADMIN_PASSWORD))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/admin/dashboard"));

		// Customer login
		mockMvc.perform(post("/dang-nhap")
						.with(csrf())
						.param("email", DataSeeder.USER_EMAIL)
						.param("password", DataSeeder.USER_PASSWORD))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"));

		// Role boundary check
		CustomUserDetails customerPrincipal = CustomUserDetails.from(
				userRepository.findByEmailIgnoreCase(DataSeeder.USER_EMAIL).orElseThrow());
		CustomUserDetails adminPrincipal = CustomUserDetails.from(
				userRepository.findByEmailIgnoreCase(DataSeeder.ADMIN_EMAIL).orElseThrow());

		mockMvc.perform(get("/admin/dashboard").with(user(customerPrincipal)))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/admin/dashboard").with(user(adminPrincipal)))
				.andExpect(status().isOk());
	}

	@Test
	@Order(3)
	void t21SeededPassportFiltersCertificationsShowsLogVersionsAndHandlesSpecialStates() throws Exception {
		// Hero T21 passport: valid cert included; expired, wrong-scope, revoked excluded; v1 -> v2 visible
		MvcResult heroRes = mockMvc.perform(get("/truy-xuat/" + DataSeeder.HERO_QR_TOKEN))
				.andExpect(status().isOk())
				.andReturn();
		String heroHtml = heroRes.getResponse().getContentAsString();

		assertThat(heroHtml)
				.contains(ProductBatch.DEFAULT_DATA_SOURCE_LABEL)
				.contains("VG-DL-2026-001")
				.doesNotContain("GG-DL-2024-EXP")
				.doesNotContain("ORG-DL-WRONG-SCOPE")
				.doesNotContain("ISO-DL-REVOKED")
				.contains("300ml/gốc")
				.contains("250ml/gốc")
				.contains("Đính chính lưu lượng tưới nhỏ giọt")
				.contains("Mua lại sản phẩm này");

		// INACTIVE product keeps QR accessible with alternate CTA, while product detail returns 404
		MvcResult inactiveRes = mockMvc.perform(get("/truy-xuat/" + DataSeeder.INACTIVE_QR_TOKEN))
				.andExpect(status().isOk())
				.andReturn();
		assertThat(inactiveRes.getResponse().getContentAsString())
				.contains("Xem sản phẩm tương tự");
		mockMvc.perform(get("/san-pham/" + DataSeeder.INACTIVE_PRODUCT_SLUG))
				.andExpect(status().isNotFound());

		// Zero-stock ACTIVE product shows "Tạm hết hàng" on catalog
		MvcResult catalogRes = mockMvc.perform(get("/san-pham").param("q", "Bắp cải tím"))
				.andExpect(status().isOk())
				.andReturn();
		assertThat(catalogRes.getResponse().getContentAsString())
				.contains("Bắp cải tím Đà Lạt")
				.contains("Tạm hết hàng");

		// Recalled batch shows prominent red warning banner
		MvcResult recalledRes = mockMvc.perform(get("/truy-xuat/" + DataSeeder.RECALLED_QR_TOKEN))
				.andExpect(status().isOk())
				.andReturn();
		assertThat(recalledRes.getResponse().getContentAsString())
				.contains("CẢNH BÁO THU HỒI");
	}

	@Test
	@Order(4)
	void t22DemoQueryDrSweepAndReconciliationQueueWorkEndToEnd() throws Exception {
		CustomUserDetails adminPrincipal = CustomUserDetails.from(
				userRepository.findByEmailIgnoreCase(DataSeeder.ADMIN_EMAIL).orElseThrow());

		// Reconciliation page lists seeded NEEDS_RECONCILIATION transaction immediately
		MvcResult reconPage = mockMvc.perform(get("/admin/doi-soat").with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andReturn();
		assertThat(reconPage.getResponse().getContentAsString())
				.contains(DataSeeder.RECON_DEMO_TXN_REF)
				.contains(DataSeeder.PENDING_QUERYDR_TXN_REF);

		// Run QueryDR sweep via admin endpoint
		mockMvc.perform(post("/admin/doi-soat/querydr-sweep")
						.with(csrf())
						.with(user(adminPrincipal)))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/admin/doi-soat"));

		PaymentTransaction settled = paymentTransactionRepository
				.findByTxnRef(DataSeeder.PENDING_QUERYDR_TXN_REF)
				.orElseThrow();
		assertThat(settled.getStatus()).isEqualTo(PaymentTransactionStatus.PAID);
		assertThat(settled.getQuerydrAttempts()).isEqualTo(1);

		iostar.vn.order.Order settledOrder = orderRepository.findById(settled.getOrder().getId()).orElseThrow();
		assertThat(settledOrder.getOrderStatus()).isEqualTo(OrderStatus.CONFIRMED);
		assertThat(settledOrder.getPaymentStatus()).isEqualTo(PaymentStatus.PAID);
	}

	@Test
	@Order(5)
	void t23IdempotentCheckoutReplayReturnsSameOrderWithoutDoubleDeduction() {
		User customer = userRepository.findByEmailIgnoreCase(DataSeeder.USER_EMAIL).orElseThrow();
		ProductSku sku = productSkuRepository.findBySkuCode("TD-150G").orElseThrow();
		ProductBatch batchBefore = productBatchRepository.findByBatchCode("AT-TD-2026-01").orElseThrow();
		int reservedBefore = batchBefore.getReservedQty();

		String idempotencyKey = "E2E-T23-" + UUID.randomUUID();
		CheckoutDtos.CheckoutRequest req = new CheckoutDtos.CheckoutRequest(
				idempotencyKey,
				List.of(new CheckoutDtos.CheckoutLineRequest(sku.getId(), SaleType.REGULAR, null, 2, sku.getPriceVnd())),
				"Nguyễn Minh Anh",
				"0912345678",
				202,
				"TP. Hồ Chí Minh",
				1442,
				"Quận 1",
				"20101",
				"Phường Bến Nghé",
				"123 Lê Lợi",
				DeliveryMode.WAREHOUSE_PICKUP,
				PaymentMethod.COD,
				"Kiểm thử idempotent replay T23"
		);

		CheckoutDtos.CheckoutResult first = fefoOrderService.placeOrder(customer.getId(), req);
		CheckoutDtos.CheckoutResult replay = fefoOrderService.placeOrder(customer.getId(), req);

		assertThat(first.idempotentReplay()).isFalse();
		assertThat(replay.idempotentReplay()).isTrue();
		assertThat(replay.order().getOrderCode()).isEqualTo(first.order().getOrderCode());

		ProductBatch batchAfter = productBatchRepository.findByBatchCode("AT-TD-2026-01").orElseThrow();
		assertThat(batchAfter.getReservedQty()).isEqualTo(reservedBefore + 2);
	}

	@Test
	@Order(6)
	void t24InventoryAdjustmentUpdatesKpi006LossQty() {
		User admin = userRepository.findByEmailIgnoreCase(DataSeeder.ADMIN_EMAIL).orElseThrow();
		LocalDate today = LocalDate.now(clock);
		LocalDate from = today.minusDays(29);

		DashboardDtos.SummaryDto before = adminDashboardService.getSummary(from, today, null);
		assertThat(before.kpi006LossQty()).isGreaterThanOrEqualTo(11L); // 4 damaged + 5 expired + 2 delivery failed

		ProductBatch batch = productBatchRepository.findByBatchCode("AT-GL-2026-01").orElseThrow();
		inventoryService.adjustStock(
				new InventoryService.StockAdjustCommand(
						batch.getId(),
						AdjustmentReason.DAMAGED,
						-2,
						"Kiểm thử E2E T24 — rách bao bì khi bốc xếp",
						null
				),
				admin.getId(),
				admin.getEmail()
		);

		DashboardDtos.SummaryDto after = adminDashboardService.getSummary(from, today, null);
		assertThat(after.kpi006LossQty()).isEqualTo(before.kpi006LossQty() + 2L);
	}

	@Test
	@Order(7)
	void loadSeedGenerates70Products180Batches400OrdersAndMeetsNfrLatencyTargets() throws Exception {
		// Idempotent top-up
		dataSeeder.seedLoadDatasetIfNeeded();
		dataSeeder.seedLoadDatasetIfNeeded();

		assertThat(productRepository.count()).isEqualTo(DataSeeder.LOAD_TARGET_PRODUCTS);
		assertThat(productBatchRepository.count()).isEqualTo(DataSeeder.LOAD_TARGET_BATCHES);
		assertThat(orderRepository.count()).isEqualTo(DataSeeder.LOAD_TARGET_ORDERS);

		CustomUserDetails adminPrincipal = CustomUserDetails.from(
				userRepository.findByEmailIgnoreCase(DataSeeder.ADMIN_EMAIL).orElseThrow());
		LocalDate today = LocalDate.now(clock);
		LocalDate sixMonthsAgo = today.minusDays(179);

		// Tiny JVM/Hibernate warmup (2 requests per group)
		long coldCatalogMs = measureMs(() -> mockMvc.perform(get("/san-pham").param("q", "Đà Lạt"))
				.andExpect(status().isOk()));
		mockMvc.perform(get("/truy-xuat/" + DataSeeder.HERO_QR_TOKEN)).andExpect(status().isOk());

		long coldDashMs = measureMs(() -> mockMvc.perform(get("/api/admin/dashboard/summary")
						.param("from", sixMonthsAgo.toString())
						.param("to", today.toString())
						.with(user(adminPrincipal)))
				.andExpect(status().isOk()));
		mockMvc.perform(get("/api/admin/dashboard/charts")
						.param("from", sixMonthsAgo.toString())
						.param("to", today.toString())
						.param("granularity", "MONTH")
						.with(user(adminPrincipal)))
				.andExpect(status().isOk());

		// 20 catalog search + QR passport requests -> p95 < 1000ms
		List<Long> storefrontTimings = new ArrayList<>(20);
		String[] searchTerms = { "Đà Lạt", "ST25", "Xoài", "Trà", "Tiêu", "Thanh long", "Cầu Đất", "Đắk Lắk", "Dâu", "Gạo" };
		String[] qrTokens = {
				DataSeeder.HERO_QR_TOKEN,
				DataSeeder.INACTIVE_QR_TOKEN,
				DataSeeder.RECALLED_QR_TOKEN,
				"QR-LOAD-0050",
				"QR-LOAD-0080",
				"QR-LOAD-0100",
				"QR-LOAD-0120",
				"QR-LOAD-0150",
				"QR-ST25-2K-01",
				"QR-TRAOOLONG-200-01"
		};
		for (int i = 0; i < 10; i++) {
			final String term = searchTerms[i];
			final String token = qrTokens[i];
			storefrontTimings.add(measureMs(() -> mockMvc.perform(get("/san-pham").param("q", term))
					.andExpect(status().isOk())));
			storefrontTimings.add(measureMs(() -> mockMvc.perform(get("/truy-xuat/" + token))
					.andExpect(status().isOk())));
		}

		// 10 6-month Dashboard summary + charts requests -> p95 < 2000ms
		List<Long> dashboardTimings = new ArrayList<>(10);
		for (int i = 0; i < 5; i++) {
			dashboardTimings.add(measureMs(() -> mockMvc.perform(get("/api/admin/dashboard/summary")
							.param("from", sixMonthsAgo.toString())
							.param("to", today.toString())
							.with(user(adminPrincipal)))
					.andExpect(status().isOk())));
			dashboardTimings.add(measureMs(() -> mockMvc.perform(get("/api/admin/dashboard/charts")
							.param("from", sixMonthsAgo.toString())
							.param("to", today.toString())
							.param("granularity", "MONTH")
							.with(user(adminPrincipal)))
					.andExpect(status().isOk())));
		}

		long sfP50 = percentile(storefrontTimings, 50);
		long sfP95 = percentile(storefrontTimings, 95);
		long sfMax = Collections.max(storefrontTimings);

		long dashP50 = percentile(dashboardTimings, 50);
		long dashP95 = percentile(dashboardTimings, 95);
		long dashMax = Collections.max(dashboardTimings);

		System.out.printf(
				"[NFR] Storefront (20 req, 70SP/180Lot): cold=%dms p50=%dms p95=%dms max=%dms (limit <1000ms)%n",
				coldCatalogMs, sfP50, sfP95, sfMax);
		System.out.printf(
				"[NFR] Dashboard 6m (10 req, 400Ord): cold=%dms p50=%dms p95=%dms max=%dms (limit <2000ms)%n",
				coldDashMs, dashP50, dashP95, dashMax);

		assertThat(sfP95).as("Catalog search + QR passport p95 must be < 1000ms").isLessThan(1000L);
		assertThat(dashP95).as("6-month Dashboard summary + charts p95 must be < 2000ms").isLessThan(2000L);
	}

	@FunctionalInterface
	private interface CheckedRunnable {
		void run() throws Exception;
	}

	private static long measureMs(CheckedRunnable task) throws Exception {
		long start = System.nanoTime();
		task.run();
		return (System.nanoTime() - start) / 1_000_000L;
	}

	private static long percentile(List<Long> values, int p) {
		List<Long> sorted = new ArrayList<>(values);
		Collections.sort(sorted);
		int index = (int) Math.ceil((p / 100.0) * sorted.size()) - 1;
		index = Math.max(0, Math.min(sorted.size() - 1, index));
		return sorted.get(index);
	}
}
