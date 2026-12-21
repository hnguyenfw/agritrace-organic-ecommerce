package iostar.vn.dashboard;

import iostar.vn.auth.AuthService;
import iostar.vn.auth.CustomUserDetails;
import iostar.vn.auth.User;
import iostar.vn.auth.UserRepository;
import iostar.vn.cart.SaleType;
import iostar.vn.catalog.Category;
import iostar.vn.catalog.CategoryRepository;
import iostar.vn.catalog.DeliveryGroup;
import iostar.vn.catalog.Product;
import iostar.vn.catalog.ProductRepository;
import iostar.vn.catalog.ProductSku;
import iostar.vn.catalog.ProductSkuRepository;
import iostar.vn.catalog.ProductStatus;
import iostar.vn.common.BusinessException;
import iostar.vn.config.TimeConfig;
import iostar.vn.farm.Farm;
import iostar.vn.farm.FarmRepository;
import iostar.vn.flashsale.FlashSaleCampaign;
import iostar.vn.flashsale.FlashSaleCampaignRepository;
import iostar.vn.inventory.AdjustmentReason;
import iostar.vn.inventory.BatchStatus;
import iostar.vn.inventory.InventoryAdjustment;
import iostar.vn.inventory.InventoryAdjustmentRepository;
import iostar.vn.inventory.ProductBatch;
import iostar.vn.inventory.ProductBatchRepository;
import iostar.vn.order.Order;
import iostar.vn.order.OrderItem;
import iostar.vn.order.OrderRepository;
import iostar.vn.order.OrderStatus;
import iostar.vn.order.PaymentMethod;
import iostar.vn.order.PaymentStatus;
import iostar.vn.order.ShipmentStatus;
import iostar.vn.payment.PaymentTransaction;
import iostar.vn.payment.PaymentTransactionRepository;
import iostar.vn.payment.PaymentTransactionStatus;
import iostar.vn.settings.SystemSettingsService;
import iostar.vn.shipping.DeliveryMode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.main.allow-bean-definition-overriding=true")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AdminDashboardServiceTests {

	@TestConfiguration
	static class FixedClockConfig {
		@Bean
		@Primary
		Clock fixedDashboardClock() {
			return Clock.fixed(
					LocalDateTime.of(2026, 12, 21, 10, 0, 0)
							.atZone(TimeConfig.APP_ZONE)
							.toInstant(),
					TimeConfig.APP_ZONE
			);
		}
	}

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private AdminDashboardService adminDashboardService;

	@Autowired
	private SystemSettingsService systemSettingsService;

	@Autowired
	private AuthService authService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private CategoryRepository categoryRepository;

	@Autowired
	private ProductRepository productRepository;

	@Autowired
	private ProductSkuRepository productSkuRepository;

	@Autowired
	private FarmRepository farmRepository;

	@Autowired
	private ProductBatchRepository productBatchRepository;

	@Autowired
	private InventoryAdjustmentRepository inventoryAdjustmentRepository;

	@Autowired
	private FlashSaleCampaignRepository flashSaleCampaignRepository;

	@Autowired
	private OrderRepository orderRepository;

	@Autowired
	private PaymentTransactionRepository paymentTransactionRepository;

	private final LocalDate today = LocalDate.of(2026, 12, 21);
	private final LocalDateTime now = LocalDateTime.of(2026, 12, 21, 10, 0, 0);

	private User customer;
	private User admin;
	private Category freshCategory;
	private Category dryCategory;
	private ProductSku freshSku;
	private ProductSku drySku;
	private Farm farm;

	@BeforeEach
	void setUp() {
		systemSettingsService.ensureDefaults();

		String suffix = UUID.randomUUID().toString().substring(0, 6);
		customer = authService.register(
				"Khách Dashboard", "cust-" + suffix + "@agritrace.vn", "Secret123!", "Secret123!");
		admin = authService.createAdminUser(
				"Admin Dashboard", "admin-" + suffix + "@agritrace.vn", "Admin123!", null, "SYSTEM");

		freshCategory = categoryRepository.save(Category.builder()
				.name("Rau củ tươi " + suffix)
				.slug("rau-cu-tuoi-" + suffix)
				.sortOrder(1)
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());

		dryCategory = categoryRepository.save(Category.builder()
				.name("Nông sản khô " + suffix)
				.slug("nong-san-kho-" + suffix)
				.sortOrder(2)
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());

		Product freshProduct = productRepository.save(Product.builder()
				.category(freshCategory)
				.name("Xà lách hữu cơ")
				.slug("xa-lach-huu-co-" + suffix)
				.deliveryGroup(DeliveryGroup.FRESH)
				.status(ProductStatus.ACTIVE)
				.createdAt(now)
				.updatedAt(now)
				.build());

		Product dryProduct = productRepository.save(Product.builder()
				.category(dryCategory)
				.name("Gạo ST25")
				.slug("gao-st25-" + suffix)
				.deliveryGroup(DeliveryGroup.STANDARD)
				.status(ProductStatus.ACTIVE)
				.createdAt(now)
				.updatedAt(now)
				.build());

		freshSku = productSkuRepository.save(ProductSku.builder()
				.product(freshProduct)
				.skuCode("XL-500-" + suffix)
				.variantName("500g")
				.unit("túi")
				.priceVnd(50_000L)
				.weightGrams(500)
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());

		drySku = productSkuRepository.save(ProductSku.builder()
				.product(dryProduct)
				.skuCode("ST25-1KG-" + suffix)
				.variantName("1kg")
				.unit("túi")
				.priceVnd(100_000L)
				.weightGrams(1000)
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());

		farm = farmRepository.save(Farm.builder()
				.code("NT-" + suffix)
				.name("Nông trại AgriTrace")
				.province("Lâm Đồng")
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());
	}

	@Test
	void computesAllSixKpisAccuratelyExcludingShippingAndDisposedBatches() {
		LocalDate from = LocalDate.of(2026, 12, 1);
		LocalDate to = LocalDate.of(2026, 12, 21);

		// Empty period check: KPI-003 must return null + "Không đủ dữ liệu"
		DashboardDtos.SummaryDto emptySummary = adminDashboardService.getSummary(
				LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31), null);
		assertThat(emptySummary.kpi001NetRevenueVnd()).isZero();
		assertThat(emptySummary.kpi002TotalOrders()).isZero();
		assertThat(emptySummary.kpi002CompletedOrders()).isZero();
		assertThat(emptySummary.kpi002CancelRatePercent()).isZero();
		assertThat(emptySummary.kpi003AovVnd()).isNull();
		assertThat(emptySummary.kpi003Label()).isEqualTo("Không đủ dữ liệu");

		// --- Batches for KPI-004 (snapshot) & KPI-006 (receivedQty denominator) ---
		// 1) Safe fresh batch received inside period: H=40, R=5 -> F=35, received=50
		ProductBatch safeFresh = saveBatch("SAFE-1", freshSku, today.plusDays(10),
				50, 40, 5, BatchStatus.SAFE, LocalDateTime.of(2026, 12, 5, 8, 0));

		// 2) Near-expiry fresh batch (expiry = today+2 <= 2 days) created BEFORE period -> MUST STILL COUNT in KPI-004!
		ProductBatch nearExpiryFresh = saveBatch("NEAR-1", freshSku, today.plusDays(2),
				30, 12, 2, BatchStatus.NEAR_EXPIRY, LocalDateTime.of(2026, 11, 20, 8, 0));

		// 3) Expired undisposed batch (onHand > 0) created BEFORE period -> MUST count in KPI-004 expiredUndisposed & H/F
		saveBatch("EXP-1", drySku, today.minusDays(1),
				20, 8, 0, BatchStatus.EXPIRED, LocalDateTime.of(2026, 11, 10, 8, 0));

		// 4) Disposed batch (H=10 left on record) -> MUST be excluded from KPI-004 H/F and expiredUndisposed!
		saveBatch("DISP-1", drySku, today.minusDays(3),
				0, 10, 0, BatchStatus.DISPOSED, LocalDateTime.of(2026, 11, 1, 8, 0));

		// 5) Standard safe batch received inside period: received=50, H=50, R=0 -> F=50
		// Total receivedQty inside [Dec 1, Dec 21] = 50 + 50 = 100
		ProductBatch safeDry = saveBatch("SAFE-2", drySku, today.plusDays(30),
				50, 50, 0, BatchStatus.SAFE, LocalDateTime.of(2026, 12, 10, 8, 0));

		// --- Flash Sale campaign overlapping period ---
		FlashSaleCampaign campaign = flashSaleCampaignRepository.save(FlashSaleCampaign.builder()
				.batch(nearExpiryFresh)
				.title("Xả kho Xà lách")
				.discountPercent(30)
				.salePriceVnd(35_000L)
				.quotaQty(10)
				.reservedQty(0)
				.soldQty(3)
				.maxQtyPerUser(2)
				.startAt(LocalDateTime.of(2026, 12, 15, 8, 0))
				.endAt(LocalDateTime.of(2026, 12, 22, 20, 0))
				.active(true)
				.createdBy("admin")
				.createdAt(LocalDateTime.of(2026, 12, 15, 7, 0))
				.updatedAt(LocalDateTime.of(2026, 12, 15, 7, 0))
				.build());

		// --- Orders ---
		// Order 1: COMPLETED multi-category order (fresh: 2*50k=100k, dry: 1*100k=100k, subtotal=200k, shipping=30k!)
		// Completed on Dec 18 -> MUST exclude shippingFeeVnd (30k)
		Order completedMulti = saveOrder("ORD-COMP-1", OrderStatus.COMPLETED, PaymentStatus.PAID,
				ShipmentStatus.DELIVERED, false, 200_000L, 30_000L,
				LocalDateTime.of(2026, 12, 17, 10, 0),
				LocalDateTime.of(2026, 12, 18, 15, 0),
				null);
		addItem(completedMulti, freshSku, SaleType.REGULAR, null, 2, 50_000L);
		addItem(completedMulti, drySku, SaleType.REGULAR, null, 1, 100_000L);
		orderRepository.save(completedMulti);

		// Order 2: COMPLETED Flash Sale order (3 packs of 500g = 1.5kg, 3*35k=105k, shipping=20k)
		Order completedFs = saveOrder("ORD-COMP-FS", OrderStatus.COMPLETED, PaymentStatus.PAID,
				ShipmentStatus.DELIVERED, true, 105_000L, 20_000L,
				LocalDateTime.of(2026, 12, 19, 9, 0),
				LocalDateTime.of(2026, 12, 20, 23, 59, 59),
				null);
		addItem(completedFs, freshSku, SaleType.FLASH_SALE, campaign, 3, 35_000L);
		orderRepository.save(completedFs);

		// Order 3: CANCELLED order created in period
		Order cancelled = saveOrder("ORD-CANCEL", OrderStatus.CANCELLED, PaymentStatus.UNPAID,
				ShipmentStatus.CANCELLED, false, 50_000L, 15_000L,
				LocalDateTime.of(2026, 12, 12, 14, 0),
				null,
				null);
		addItem(cancelled, freshSku, SaleType.REGULAR, null, 1, 50_000L);
		orderRepository.save(cancelled);

		// Order 4: SHIPPING -> FAILED (stockDeducted = true, shipmentStatus = DELIVERY_FAILED) -> COUNTS in KPI-006! (2 packs * 1000g = 2kg)
		Order shippingFailed = saveOrder("ORD-SHIP-FAIL", OrderStatus.FAILED, PaymentStatus.UNPAID,
				ShipmentStatus.DELIVERY_FAILED, true, 200_000L, 25_000L,
				LocalDateTime.of(2026, 12, 14, 11, 0),
				null,
				LocalDateTime.of(2026, 12, 16, 17, 0));
		addItem(shippingFailed, drySku, SaleType.REGULAR, null, 2, 100_000L);
		orderRepository.save(shippingFailed);

		// Order 5: PENDING -> FAILED VNPay timeout (stockDeducted = false, shipmentStatus = NOT_CREATED) -> MUST NOT count in KPI-006!
		Order vnpayTimeout = saveOrder("ORD-VNPAY-FAIL", OrderStatus.FAILED, PaymentStatus.EXPIRED,
				ShipmentStatus.NOT_CREATED, false, 100_000L, 20_000L,
				LocalDateTime.of(2026, 12, 15, 11, 0),
				null,
				LocalDateTime.of(2026, 12, 15, 11, 15));
		addItem(vnpayTimeout, drySku, SaleType.REGULAR, null, 4, 25_000L);
		orderRepository.save(vnpayTimeout);

		// --- Inventory Adjustments for KPI-006 ---
		// DAMAGED (-2 fresh = 1.0kg)
		saveAdjustment("ADJ-DMG", safeFresh, AdjustmentReason.DAMAGED, -2, LocalDateTime.of(2026, 12, 6, 9, 0));
		// LOST (-1 fresh = 0.5kg)
		saveAdjustment("ADJ-LOST", safeFresh, AdjustmentReason.LOST, -1, LocalDateTime.of(2026, 12, 7, 9, 0));
		// EXPIRED_DISPOSED (-3 dry = 3.0kg)
		saveAdjustment("ADJ-EXP", safeDry, AdjustmentReason.EXPIRED_DISPOSED, -3, LocalDateTime.of(2026, 12, 8, 9, 0));
		// STOCKTAKE_ADJUST (-5) -> MUST NOT count in KPI-006!
		saveAdjustment("ADJ-STK", safeDry, AdjustmentReason.STOCKTAKE_ADJUST, -5, LocalDateTime.of(2026, 12, 9, 9, 0));
		// Out-of-period DAMAGED (-10) -> MUST NOT count in KPI-006!
		saveAdjustment("ADJ-OLD", safeDry, AdjustmentReason.DAMAGED, -10, LocalDateTime.of(2026, 11, 28, 9, 0));

		// Act: Full warehouse summary
		DashboardDtos.SummaryDto summary = adminDashboardService.getSummary(from, to, null);

		// Assert KPI-001: 200_000 + 105_000 = 305_000 (shipping 30k + 20k excluded)
		assertThat(summary.kpi001NetRevenueVnd()).isEqualTo(305_000L);

		// Assert KPI-002: 5 created orders, 2 completed, 1 cancelled -> 20.0%
		assertThat(summary.kpi002TotalOrders()).isEqualTo(5L);
		assertThat(summary.kpi002CompletedOrders()).isEqualTo(2L);
		assertThat(summary.kpi002CancelRatePercent()).isEqualTo(20.0);

		// Assert KPI-003: 305_000 / 2 = 152_500
		assertThat(summary.kpi003AovVnd()).isEqualTo(152_500L);
		assertThat(summary.kpi003Label()).isNotEqualTo("Không đủ dữ liệu");

		// Assert KPI-004 (ignores date filter, excludes DISPOSED):
		// H = 40 + 12 + 8 + 50 = 110; R = 5 + 2 + 0 + 0 = 7 -> F = 103
		assertThat(summary.kpi004OnHandQty()).isEqualTo(110L);
		assertThat(summary.kpi004FreeQty()).isEqualTo(103L);
		assertThat(summary.kpi004NearExpiryBatches()).isEqualTo(1L);
		assertThat(summary.kpi004ExpiredUndisposedBatches()).isEqualTo(1L);

		// Verify KPI-004 ignores date filter even for empty Jan 2026 range
		DashboardDtos.SummaryDto janSummary = adminDashboardService.getSummary(
				LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31), null);
		assertThat(janSummary.kpi004OnHandQty()).isEqualTo(110L);
		assertThat(janSummary.kpi004FreeQty()).isEqualTo(103L);
		assertThat(janSummary.kpi004NearExpiryBatches()).isEqualTo(1L);
		assertThat(janSummary.kpi004ExpiredUndisposedBatches()).isEqualTo(1L);
		assertThat(janSummary.kpi003AovVnd()).isNull();
		assertThat(janSummary.kpi003Label()).isEqualTo("Không đủ dữ liệu");

		// Assert KPI-005: sold 3 / quota 10 = 30.0%, 3 * 500g = 1.5 kg
		assertThat(summary.kpi005FlashSaleSellThroughPercent()).isEqualTo(30.0);
		assertThat(summary.kpi005FlashSaleSoldKg()).isEqualTo(1.5);

		// Assert KPI-006 (T24):
		// Loss qty = (2 + 1 + 3) adj + 2 shipping-failed = 8 packs
		// Loss kg = (1.0 + 0.5 + 3.0) + 2.0 = 6.5 kg
		// Received qty in period = 50 + 50 = 100 -> Loss rate = 8.0%
		assertThat(summary.kpi006LossQty()).isEqualTo(8L);
		assertThat(summary.kpi006LossKg()).isEqualTo(6.5);
		assertThat(summary.kpi006LossRatePercent()).isEqualTo(8.0);

		// Assert categoryId filter on multi-category order (freshCategory only):
		// Revenue = 100_000 (from ORD-COMP-1 fresh item) + 105_000 (from ORD-COMP-FS) = 205_000
		DashboardDtos.SummaryDto freshOnly = adminDashboardService.getSummary(from, to, freshCategory.getId());
		assertThat(freshOnly.kpi001NetRevenueVnd()).isEqualTo(205_000L);
		assertThat(freshOnly.kpi002CompletedOrders()).isEqualTo(2L);
	}

	@Test
	void alertsQueueReturnsTopPriorityOperationalItemsIndependentOfDateFilter() {
		// 12 near-expiry batches WITHOUT active Flash Sale -> must cap at 10
		for (int i = 1; i <= 12; i++) {
			saveBatch("NEAR-NOFS-" + i, freshSku, today.plusDays(i % 3),
					10, 5, 0, BatchStatus.NEAR_EXPIRY, now.minusDays(20));
		}

		// Near-expiry batch WITH active Flash Sale -> MUST be excluded from nearExpiryWithoutFlashSale
		ProductBatch nearWithFs = saveBatch("NEAR-WITH-FS", freshSku, today.plusDays(1),
				10, 5, 0, BatchStatus.NEAR_EXPIRY, now.minusDays(20));
		flashSaleCampaignRepository.save(FlashSaleCampaign.builder()
				.batch(nearWithFs)
				.title("Đang chạy FS")
				.discountPercent(25)
				.salePriceVnd(37_500L)
				.quotaQty(5)
				.reservedQty(0)
				.soldQty(0)
				.maxQtyPerUser(2)
				.startAt(now.minusHours(2))
				.endAt(now.plusHours(4))
				.active(true)
				.createdBy("admin")
				.createdAt(now.minusHours(3))
				.updatedAt(now.minusHours(3))
				.build());

		// Expired undisposed batch -> MUST appear
		saveBatch("EXP-ALERT-1", drySku, today.minusDays(2),
				10, 4, 0, BatchStatus.EXPIRED, now.minusDays(40));

		// Disposed batch -> MUST NOT appear
		saveBatch("DISP-ALERT-1", drySku, today.minusDays(5),
				10, 4, 0, BatchStatus.DISPOSED, now.minusDays(40));

		// VNPay NEEDS_RECONCILIATION & REFUND_PENDING transactions
		Order orderRecon = saveOrder("ORD-RECON", OrderStatus.PENDING, PaymentStatus.PENDING,
				ShipmentStatus.NOT_CREATED, false, 150_000L, 20_000L, now.minusDays(3), null, null);
		paymentTransactionRepository.save(PaymentTransaction.builder()
				.order(orderRecon)
				.txnRef("TXN-RECON-1")
				.amountVnd(170_000L)
				.status(PaymentTransactionStatus.NEEDS_RECONCILIATION)
				.expireAt(now.minusDays(3).plusMinutes(15))
				.querydrAttempts(2)
				.reconciliationNote("Lỗi mạng QueryDR")
				.createdAt(now.minusDays(3))
				.updatedAt(now.minusDays(2))
				.build());

		Order orderRefund = saveOrder("ORD-REFUND", OrderStatus.CANCELLED, PaymentStatus.REFUND_PENDING,
				ShipmentStatus.CANCELLED, false, 200_000L, 20_000L, now.minusDays(2), null, null);
		paymentTransactionRepository.save(PaymentTransaction.builder()
				.order(orderRefund)
				.txnRef("TXN-REFUND-1")
				.amountVnd(220_000L)
				.status(PaymentTransactionStatus.REFUND_PENDING)
				.expireAt(now.minusDays(2).plusMinutes(15))
				.refundReason("Khách hủy sau khi thanh toán")
				.createdAt(now.minusDays(2))
				.updatedAt(now.minusDays(1))
				.build());

		DashboardDtos.AlertsDto alerts = adminDashboardService.getAlerts();

		assertThat(alerts.nearExpiryWithoutFlashSale()).hasSize(10);
		assertThat(alerts.nearExpiryWithoutFlashSale())
				.extracting(DashboardDtos.BatchAlertItem::batchCode)
				.doesNotContain("NEAR-WITH-FS");

		assertThat(alerts.expiredUndisposed())
				.extracting(DashboardDtos.BatchAlertItem::batchCode)
				.contains("EXP-ALERT-1")
				.doesNotContain("DISP-ALERT-1");

		assertThat(alerts.vnpayNeedsReconciliation())
				.extracting(DashboardDtos.PaymentAlertItem::txnRef)
				.containsExactly("TXN-RECON-1");

		assertThat(alerts.refundPending())
				.extracting(DashboardDtos.PaymentAlertItem::txnRef)
				.containsExactly("TXN-REFUND-1");
	}

	@Test
	void apiEndpointsRejectRoleUserWith403AndReturnDtosForAdmin() throws Exception {
		CustomUserDetails userDetails = CustomUserDetails.from(customer);
		CustomUserDetails adminDetails = CustomUserDetails.from(admin);

		saveBatch("CHART-SAFE", freshSku, today.plusDays(10), 20, 20, 0, BatchStatus.SAFE, now.minusDays(2));
		Order completed = saveOrder("ORD-CHART-1", OrderStatus.COMPLETED, PaymentStatus.PAID,
				ShipmentStatus.DELIVERED, false, 150_000L, 25_000L,
				LocalDateTime.of(2026, 12, 20, 10, 0),
				LocalDateTime.of(2026, 12, 20, 14, 0),
				null);
		addItem(completed, freshSku, SaleType.REGULAR, null, 3, 50_000L);
		orderRepository.save(completed);

		// Anonymous -> 401
		mockMvc.perform(get("/api/admin/dashboard/summary"))
				.andExpect(status().isUnauthorized());

		// ROLE_USER -> 403 on all 3 endpoints
		mockMvc.perform(get("/api/admin/dashboard/summary").with(user(userDetails)))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		mockMvc.perform(get("/api/admin/dashboard/charts").with(user(userDetails)))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/admin/dashboard/alerts").with(user(userDetails)))
				.andExpect(status().isForbidden());

		// ROLE_ADMIN -> 200 with exact DTO payload under data
		mockMvc.perform(get("/api/admin/dashboard/summary")
						.param("from", "2026-12-19")
						.param("to", "2026-12-21")
						.with(user(adminDetails)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.kpi001NetRevenueVnd").value(150_000))
				.andExpect(jsonPath("$.data.kpi002TotalOrders").value(1))
				.andExpect(jsonPath("$.data.kpi002CompletedOrders").value(1))
				.andExpect(jsonPath("$.data.kpi003AovVnd").value(150_000))
				.andExpect(jsonPath("$.data.kpi004OnHandQty").value(20))
				.andExpect(jsonPath("$.data.kpi004FreeQty").value(20));

		// DAY granularity charts
		mockMvc.perform(get("/api/admin/dashboard/charts")
						.param("from", "2026-12-19")
						.param("to", "2026-12-21")
						.param("granularity", "DAY")
						.with(user(adminDetails)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.labels.length()").value(3))
				.andExpect(jsonPath("$.data.labels[1]").value("2026-12-20"))
				.andExpect(jsonPath("$.data.netRevenueSeries[1]").value(150_000))
				.andExpect(jsonPath("$.data.orderCountSeries[1]").value(1))
				.andExpect(jsonPath("$.data.batchStatusCounts.SAFE").value(1))
				.andExpect(jsonPath("$.data.batchStatusCounts.DISPOSED").value(0));

		// MONTH granularity charts
		mockMvc.perform(get("/api/admin/dashboard/charts")
						.param("from", "2026-11-01")
						.param("to", "2026-12-21")
						.param("granularity", "MONTH")
						.with(user(adminDetails)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.labels.length()").value(2))
				.andExpect(jsonPath("$.data.labels[0]").value("2026-11"))
				.andExpect(jsonPath("$.data.labels[1]").value("2026-12"))
				.andExpect(jsonPath("$.data.netRevenueSeries[1]").value(150_000));

		// Alerts endpoint
		mockMvc.perform(get("/api/admin/dashboard/alerts").with(user(adminDetails)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.nearExpiryWithoutFlashSale").isArray())
				.andExpect(jsonPath("$.data.expiredUndisposed").isArray())
				.andExpect(jsonPath("$.data.vnpayNeedsReconciliation").isArray())
				.andExpect(jsonPath("$.data.refundPending").isArray());

		// Validation checks: from > to and invalid granularity
		assertThatThrownBy(() -> adminDashboardService.getSummary(
				LocalDate.of(2026, 12, 25), LocalDate.of(2026, 12, 20), null))
				.isInstanceOf(BusinessException.class);
		mockMvc.perform(get("/api/admin/dashboard/charts")
						.param("granularity", "YEAR")
						.with(user(adminDetails)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_GRANULARITY"));
	}

	private ProductBatch saveBatch(
			String code,
			ProductSku sku,
			LocalDate expiryDate,
			int receivedQty,
			int onHandQty,
			int reservedQty,
			BatchStatus status,
			LocalDateTime createdAt
	) {
		return productBatchRepository.save(ProductBatch.builder()
				.batchCode(code)
				.qrToken("QR-" + code + "-" + UUID.randomUUID().toString().substring(0, 4))
				.farm(farm)
				.sku(sku)
				.harvestDate(expiryDate.minusDays(10))
				.expiryDate(expiryDate)
				.receivedQty(receivedQty)
				.onHandQty(onHandQty)
				.reservedQty(reservedQty)
				.issuedQty(Math.max(0, receivedQty - onHandQty))
				.status(status)
				.createdAt(createdAt)
				.updatedAt(createdAt)
				.build());
	}

	private Order saveOrder(
			String code,
			OrderStatus orderStatus,
			PaymentStatus paymentStatus,
			ShipmentStatus shipmentStatus,
			boolean stockDeducted,
			long subtotalVnd,
			long shippingFeeVnd,
			LocalDateTime createdAt,
			LocalDateTime completedAt,
			LocalDateTime failedAt
	) {
		return orderRepository.save(Order.builder()
				.orderCode(code)
				.user(customer)
				.idempotencyKey("IDEMP-" + code)
				.cartHash("hash-" + code)
				.orderStatus(orderStatus)
				.paymentMethod(PaymentMethod.COD)
				.paymentStatus(paymentStatus)
				.deliveryMode(DeliveryMode.STANDARD_GHN)
				.shipmentStatus(shipmentStatus)
				.recipientName("Người nhận")
				.recipientPhone("0901234567")
				.containsFresh(false)
				.totalWeightGrams(500)
				.subtotalVnd(subtotalVnd)
				.shippingFeeVnd(shippingFeeVnd)
				.totalAmountVnd(subtotalVnd + shippingFeeVnd)
				.stockDeducted(stockDeducted)
				.createdAt(createdAt)
				.completedAt(completedAt)
				.failedAt(failedAt)
				.updatedAt(completedAt != null ? completedAt : (failedAt != null ? failedAt : createdAt))
				.build());
	}

	private void addItem(Order order, ProductSku sku, SaleType saleType, FlashSaleCampaign campaign, int qty, long unitPrice) {
		order.addItem(OrderItem.builder()
				.sku(sku)
				.saleType(saleType)
				.flashSaleCampaign(campaign)
				.lineKey(sku.getSkuCode() + ":" + saleType.name())
				.productNameSnapshot(sku.getProduct().getName())
				.skuCodeSnapshot(sku.getSkuCode())
				.variantNameSnapshot(sku.getVariantName())
				.unitSnapshot(sku.getUnit())
				.deliveryGroupSnapshot(sku.getProduct().getDeliveryGroup())
				.weightGramsSnapshot(sku.getWeightGrams())
				.quantity(qty)
				.unitPriceVnd(unitPrice)
				.lineTotalVnd(qty * unitPrice)
				.build());
	}

	private InventoryAdjustment saveAdjustment(
			String voucherCode,
			ProductBatch batch,
			AdjustmentReason reason,
			int deltaQty,
			LocalDateTime createdAt
	) {
		return inventoryAdjustmentRepository.save(InventoryAdjustment.builder()
				.voucherCode(voucherCode)
				.batch(batch)
				.reason(reason)
				.deltaQty(deltaQty)
				.beforeOnHandQty(batch.getOnHandQty())
				.afterOnHandQty(Math.max(0, batch.getOnHandQty() + deltaQty))
				.note("Test adjustment")
				.actorId(admin.getId())
				.actorEmail(admin.getEmail())
				.createdAt(createdAt)
				.build());
	}
}
