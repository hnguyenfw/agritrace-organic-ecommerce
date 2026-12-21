package iostar.vn.order;

import iostar.vn.auth.Role;
import iostar.vn.auth.User;
import iostar.vn.auth.UserRepository;
import iostar.vn.cart.SaleType;
import iostar.vn.catalog.CatalogService;
import iostar.vn.catalog.Category;
import iostar.vn.catalog.DeliveryGroup;
import iostar.vn.catalog.Product;
import iostar.vn.catalog.ProductSku;
import iostar.vn.catalog.ProductStatus;
import iostar.vn.common.AuditLog;
import iostar.vn.common.AuditLogRepository;
import iostar.vn.common.AuditSeverity;
import iostar.vn.common.BusinessException;
import iostar.vn.config.HybridProperties;
import iostar.vn.config.TimeConfig;
import iostar.vn.farm.Farm;
import iostar.vn.farm.FarmService;
import iostar.vn.flashsale.FlashSaleCampaign;
import iostar.vn.flashsale.FlashSaleCampaignRepository;
import iostar.vn.flashsale.FlashSaleService;
import iostar.vn.inventory.AdjustmentReason;
import iostar.vn.inventory.BatchStatus;
import iostar.vn.inventory.InventoryAdjustment;
import iostar.vn.inventory.InventoryAdjustmentRepository;
import iostar.vn.inventory.InventoryService;
import iostar.vn.inventory.ProductBatch;
import iostar.vn.inventory.ProductBatchRepository;
import iostar.vn.payment.PaymentTransaction;
import iostar.vn.payment.PaymentTransactionRepository;
import iostar.vn.payment.PaymentTransactionStatus;
import iostar.vn.payment.SimulatorVnpayGateway;
import iostar.vn.payment.VnpayService;
import iostar.vn.payment.VnpaySignatureUtil;
import iostar.vn.settings.SystemSettingsService;
import iostar.vn.shipping.DeliveryMode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = "spring.main.allow-bean-definition-overriding=true")
@ActiveProfiles("test")
class VnpayPaymentAndLifecycleTests {

	@TestConfiguration
	static class MutableClockConfig {
		@Bean
		@Primary
		MutableClock mutableClock() {
			return new MutableClock(LocalDateTime.of(2026, 12, 21, 10, 0, 0)
					.atZone(TimeConfig.APP_ZONE).toInstant(), TimeConfig.APP_ZONE);
		}
	}

	static class MutableClock extends Clock {
		private final AtomicReference<Instant> current;
		private final ZoneId zone;

		MutableClock(Instant initial, ZoneId zone) {
			this.current = new AtomicReference<>(initial);
			this.zone = zone;
		}

		void setInstant(Instant instant) {
			this.current.set(instant);
		}

		void advance(Duration duration) {
			this.current.updateAndGet(now -> now.plus(duration));
		}

		@Override
		public ZoneId getZone() {
			return zone;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			return current.get();
		}
	}

	@Autowired
	private MutableClock mutableClock;

	@Autowired
	private VnpayService vnpayService;

	@Autowired
	private SimulatorVnpayGateway simulatorVnpayGateway;

	@Autowired
	private OrderLifecycleService orderLifecycleService;

	@Autowired
	private FefoOrderService fefoOrderService;

	@Autowired
	private OrderRepository orderRepository;

	@Autowired
	private OrderBatchAllocationRepository orderBatchAllocationRepository;

	@Autowired
	private PaymentTransactionRepository paymentTransactionRepository;

	@Autowired
	private AuditLogRepository auditLogRepository;

	@Autowired
	private InventoryAdjustmentRepository inventoryAdjustmentRepository;

	@Autowired
	private ProductBatchRepository productBatchRepository;

	@Autowired
	private FlashSaleCampaignRepository flashSaleCampaignRepository;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private CatalogService catalogService;

	@Autowired
	private FarmService farmService;

	@Autowired
	private InventoryService inventoryService;

	@Autowired
	private FlashSaleService flashSaleService;

	@Autowired
	private SystemSettingsService systemSettingsService;

	@Autowired
	private HybridProperties hybridProperties;

	private LocalDateTime baseNow;
	private LocalDate baseToday;
	private Farm farm;
	private Category category;

	@BeforeEach
	void setUp() {
		baseNow = LocalDateTime.of(2026, 12, 21, 10, 0, 0);
		mutableClock.setInstant(baseNow.atZone(TimeConfig.APP_ZONE).toInstant());
		baseToday = baseNow.toLocalDate();
		simulatorVnpayGateway.clearSimulatedOutcomes();
		systemSettingsService.ensureDefaults();

		// Isolate each test from any INITIATED transactions left by earlier test methods
		paymentTransactionRepository.findByStatusInOrderByUpdatedAtDescIdDesc(
				List.of(PaymentTransactionStatus.INITIATED)).forEach(t -> {
			t.setStatus(PaymentTransactionStatus.EXPIRED);
			paymentTransactionRepository.save(t);
		});

		String suffix = uniqueSuffix();
		category = catalogService.saveCategory(
				new CatalogService.CategoryCommand(null, "Nông sản T8 " + suffix, null, null, null, 1, true),
				1L, "admin@agritrace.vn");
		farm = farmService.saveFarm(
				new FarmService.FarmCommand(null, "FM-" + suffix, "Trang trại " + suffix, "Lâm Đồng",
						"Đà Lạt", "Khu A", null, null, null, "Mô tả", true),
				1L, "admin@agritrace.vn");
	}

	@Test
	void returnUrlNeverMarksOrderPaid() {
		User buyer = createUser("buyer-ret");
		ProductSku sku = createSku(DeliveryGroup.STANDARD, 50_000L);
		createBatch(sku, baseToday.plusDays(30), 10);

		Order order = placeOrder(buyer.getId(), sku.getId(), SaleType.REGULAR, null, 2, PaymentMethod.VNPAY, null);
		vnpayService.createPaymentUrl(order, "127.0.0.1");
		PaymentTransaction txn = latestTxn(order.getId());

		Map<String, String> returnParams = buildSignedVnpayParams(
				txn.getTxnRef(), order.getTotalAmountVnd(), "00", "00");

		VnpayService.VnpayReturnView view = vnpayService.handleReturnUrl(returnParams);

		assertThat(view.signatureValid()).isTrue();
		assertThat(view.txnRef()).isEqualTo(txn.getTxnRef());
		assertThat(view.paymentStatus()).isEqualTo(PaymentStatus.PENDING);
		assertThat(view.orderStatus()).isEqualTo(OrderStatus.PENDING);

		Order reloaded = orderRepository.findById(order.getId()).orElseThrow();
		PaymentTransaction reloadedTxn = paymentTransactionRepository.findById(txn.getId()).orElseThrow();
		assertThat(reloaded.getPaymentStatus()).isEqualTo(PaymentStatus.PENDING);
		assertThat(reloaded.getOrderStatus()).isEqualTo(OrderStatus.PENDING);
		assertThat(reloadedTxn.getStatus()).isEqualTo(PaymentTransactionStatus.INITIATED);
	}

	@Test
	void t22QueryDrAtMinute16ReleasesStockOnceForUnpaidVnpayOrder() {
		User buyer = createUser("buyer-t22");
		ProductSku sku = createSku(DeliveryGroup.STANDARD, 60_000L);
		ProductBatch batch = createBatch(sku, baseToday.plusDays(30), 10);

		Order order = placeOrder(buyer.getId(), sku.getId(), SaleType.REGULAR, null, 3, PaymentMethod.VNPAY, null);
		vnpayService.createPaymentUrl(order, "127.0.0.1");
		PaymentTransaction txn = latestTxn(order.getId());
		simulatorVnpayGateway.setSimulatedOutcome(txn.getTxnRef(), "SIM_UNPAID");

		assertThat(reloadBatch(batch.getId()).getReservedQty()).isEqualTo(3);

		// At +15m, QueryDR sweep must not run yet (first check is minute 16)
		mutableClock.advance(Duration.ofMinutes(15));
		int earlySweep = vnpayService.runQueryDrSweep(false);
		assertThat(earlySweep).isEqualTo(0);
		assertThat(reloadBatch(batch.getId()).getReservedQty()).isEqualTo(3);

		// At +16m, QueryDR fails unpaid order and releases reserved stock ONCE
		mutableClock.advance(Duration.ofMinutes(1));
		int firstSweep = vnpayService.runQueryDrSweep(false);
		assertThat(firstSweep).isEqualTo(1);

		Order failedOrder = orderRepository.findById(order.getId()).orElseThrow();
		PaymentTransaction failedTxn = paymentTransactionRepository.findById(txn.getId()).orElseThrow();
		ProductBatch afterFirst = reloadBatch(batch.getId());

		assertThat(failedOrder.getOrderStatus()).isEqualTo(OrderStatus.FAILED);
		assertThat(failedOrder.getPaymentStatus()).isEqualTo(PaymentStatus.FAILED);
		assertThat(failedOrder.isStockReleased()).isTrue();
		assertThat(failedTxn.getStatus()).isEqualTo(PaymentTransactionStatus.FAILED);
		assertThat(afterFirst.getReservedQty()).isEqualTo(0);
		assertThat(afterFirst.getOnHandQty()).isEqualTo(10);

		// Second sweep is strictly a no-op
		int secondSweep = vnpayService.runQueryDrSweep(false);
		assertThat(secondSweep).isEqualTo(0);
		assertThat(reloadBatch(batch.getId()).getReservedQty()).isEqualTo(0);
	}

	@Test
	void networkErrorAtMinute16RetriesAtMinute25ThenMarksNeedsReconciliation() {
		User buyer = createUser("buyer-neterr");
		ProductSku sku = createSku(DeliveryGroup.STANDARD, 45_000L);
		ProductBatch batch = createBatch(sku, baseToday.plusDays(30), 10);

		Order order = placeOrder(buyer.getId(), sku.getId(), SaleType.REGULAR, null, 2, PaymentMethod.VNPAY, null);
		vnpayService.createPaymentUrl(order, "127.0.0.1");
		PaymentTransaction txn = latestTxn(order.getId());
		simulatorVnpayGateway.setSimulatedOutcome(txn.getTxnRef(), "SIM_NETWORK_ERROR");

		// Minute 16: network error -> keep INITIATED / PENDING, querydrAttempts = 1
		mutableClock.advance(Duration.ofMinutes(16));
		assertThat(vnpayService.runQueryDrSweep(false)).isEqualTo(1);

		PaymentTransaction afterMin16 = paymentTransactionRepository.findById(txn.getId()).orElseThrow();
		Order orderAfterMin16 = orderRepository.findById(order.getId()).orElseThrow();
		assertThat(afterMin16.getStatus()).isEqualTo(PaymentTransactionStatus.INITIATED);
		assertThat(afterMin16.getQuerydrAttempts()).isEqualTo(1);
		assertThat(orderAfterMin16.getOrderStatus()).isEqualTo(OrderStatus.PENDING);
		assertThat(orderAfterMin16.getPaymentStatus()).isEqualTo(PaymentStatus.PENDING);
		assertThat(reloadBatch(batch.getId()).getReservedQty()).isEqualTo(2);

		// Minute 20: retry is not due yet (minute 25)
		mutableClock.advance(Duration.ofMinutes(4));
		assertThat(vnpayService.runQueryDrSweep(false)).isEqualTo(0);

		// Minute 25: second network error -> NEEDS_RECONCILIATION + AuditLog(CRITICAL)
		mutableClock.advance(Duration.ofMinutes(5));
		assertThat(vnpayService.runQueryDrSweep(false)).isEqualTo(1);

		PaymentTransaction afterMin25 = paymentTransactionRepository.findById(txn.getId()).orElseThrow();
		Order orderAfterMin25 = orderRepository.findById(order.getId()).orElseThrow();
		assertThat(afterMin25.getStatus()).isEqualTo(PaymentTransactionStatus.NEEDS_RECONCILIATION);
		assertThat(afterMin25.getQuerydrAttempts()).isEqualTo(2);
		assertThat(orderAfterMin25.getOrderStatus()).isEqualTo(OrderStatus.PENDING);

		List<AuditLog> criticalLogs = auditLogRepository.findByModuleOrderByCreatedAtDesc("PAYMENT").stream()
				.filter(l -> l.getSeverity() == AuditSeverity.CRITICAL
						&& ("txn:" + txn.getTxnRef()).equals(l.getTargetRef()))
				.toList();
		assertThat(criticalLogs).isNotEmpty();
	}

	@Test
	void lateSuccessIpnOnFailedOrderCreatesCriticalReconciliationWithoutReopeningOrder() {
		User buyer = createUser("buyer-late-ipn");
		ProductSku sku = createSku(DeliveryGroup.STANDARD, 70_000L);
		ProductBatch batch = createBatch(sku, baseToday.plusDays(30), 10);

		Order order = placeOrder(buyer.getId(), sku.getId(), SaleType.REGULAR, null, 2, PaymentMethod.VNPAY, null);
		vnpayService.createPaymentUrl(order, "127.0.0.1");
		PaymentTransaction txn = latestTxn(order.getId());
		simulatorVnpayGateway.setSimulatedOutcome(txn.getTxnRef(), "SIM_UNPAID");

		// Expire and fail via QueryDR at minute 16
		mutableClock.advance(Duration.ofMinutes(16));
		vnpayService.runQueryDrSweep(false);
		Order failed = orderRepository.findById(order.getId()).orElseThrow();
		assertThat(failed.getOrderStatus()).isEqualTo(OrderStatus.FAILED);
		assertThat(failed.isStockReleased()).isTrue();
		assertThat(reloadBatch(batch.getId()).getReservedQty()).isEqualTo(0);

		// Late signed 00 IPN arrives
		Map<String, String> ipnParams = buildSignedVnpayParams(
				txn.getTxnRef(), order.getTotalAmountVnd(), "00", "00");
		Map<String, String> resp = vnpayService.handleIpnCallback(ipnParams);

		assertThat(resp.get("RspCode")).isEqualTo("00");

		Order afterIpn = orderRepository.findById(order.getId()).orElseThrow();
		PaymentTransaction txnAfterIpn = paymentTransactionRepository.findById(txn.getId()).orElseThrow();
		assertThat(afterIpn.getOrderStatus()).isEqualTo(OrderStatus.FAILED);
		assertThat(afterIpn.getPaymentStatus()).isEqualTo(PaymentStatus.FAILED);
		assertThat(reloadBatch(batch.getId()).getReservedQty()).isEqualTo(0);
		assertThat(txnAfterIpn.getStatus()).isEqualTo(PaymentTransactionStatus.NEEDS_RECONCILIATION);

		List<AuditLog> criticalLogs = auditLogRepository.findByModuleOrderByCreatedAtDesc("PAYMENT").stream()
				.filter(l -> l.getSeverity() == AuditSeverity.CRITICAL
						&& "VNPAY_LATE_SUCCESS_IPN".equals(l.getAction())
						&& ("order:" + order.getOrderCode()).equals(l.getTargetRef()))
				.toList();
		assertThat(criticalLogs).hasSize(1);
	}

	@Test
	void t24HandoverIsIdempotentAndBlocksRecalledOrNearExpiryWithoutOverride() {
		User buyer = createUser("buyer-t24");
		ProductSku sku = createSku(DeliveryGroup.STANDARD, 55_000L);
		// Initially SAFE (> 7 days for STANDARD)
		ProductBatch batch = createBatch(sku, baseToday.plusDays(9), 10);

		// 1) Normal COD order -> approve -> pack -> handover TWICE -> idempotent single deduction
		Order codOrder = placeOrder(buyer.getId(), sku.getId(), SaleType.REGULAR, null, 3, PaymentMethod.COD, null);
		orderLifecycleService.approveCodOrder(codOrder.getId(), 1L, "admin@agritrace.vn");
		orderLifecycleService.startPacking(codOrder.getId(), 1L, "admin@agritrace.vn");

		Order handedOver1 = orderLifecycleService.confirmHandover(codOrder.getId(), false, null, 1L, "admin@agritrace.vn");
		Order handedOver2 = orderLifecycleService.confirmHandover(codOrder.getId(), false, null, 1L, "admin@agritrace.vn");

		assertThat(handedOver1.getOrderStatus()).isEqualTo(OrderStatus.SHIPPING);
		assertThat(handedOver1.getShipmentStatus()).isEqualTo(ShipmentStatus.IN_TRANSIT);
		assertThat(handedOver1.isStockDeducted()).isTrue();
		assertThat(handedOver2.isStockDeducted()).isTrue();

		ProductBatch afterHandover = reloadBatch(batch.getId());
		assertThat(afterHandover.getOnHandQty()).isEqualTo(7);
		assertThat(afterHandover.getReservedQty()).isEqualTo(0);
		assertThat(afterHandover.getIssuedQty()).isEqualTo(3);

		// 2) RECALLED lot hard-blocked even when confirmNearExpiryAcceptedByCustomer = true
		Order recallOrder = placeOrder(buyer.getId(), sku.getId(), SaleType.REGULAR, null, 1, PaymentMethod.COD, null);
		orderLifecycleService.approveCodOrder(recallOrder.getId(), 1L, "admin@agritrace.vn");
		orderLifecycleService.startPacking(recallOrder.getId(), 1L, "admin@agritrace.vn");

		inventoryService.markBatchRecalled(batch.getId(), "Phát hiện lỗi bao bì", 1L, "admin@agritrace.vn");
		assertThatThrownBy(() -> orderLifecycleService.confirmHandover(
				recallOrder.getId(), true, "Khách đồng ý", 1L, "admin@agritrace.vn"))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> assertThat(((BusinessException) ex).getCode()).isEqualTo("BATCH_RECALLED_BLOCKED"));

		// 3) REGULAR lot that slipped into NEAR_EXPIRY is blocked without flag/note, allowed with flag+note + AuditLog
		ProductSku slipSku = createSku(DeliveryGroup.STANDARD, 55_000L);
		ProductBatch slipBatch = createBatch(slipSku, baseToday.plusDays(9), 10);
		Order slipOrder = placeOrder(buyer.getId(), slipSku.getId(), SaleType.REGULAR, null, 2, PaymentMethod.COD, null);
		orderLifecycleService.approveCodOrder(slipOrder.getId(), 1L, "admin@agritrace.vn");
		orderLifecycleService.startPacking(slipOrder.getId(), 1L, "admin@agritrace.vn");

		// Advance clock 3 days -> expiry is now baseToday + 6 <= 7 (STANDARD near-expiry threshold)
		mutableClock.advance(Duration.ofDays(3));

		assertThatThrownBy(() -> orderLifecycleService.confirmHandover(
				slipOrder.getId(), false, null, 1L, "admin@agritrace.vn"))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> assertThat(((BusinessException) ex).getCode()).isEqualTo("NEAR_EXPIRY_OVERRIDE_REQUIRED"));

		assertThatThrownBy(() -> orderLifecycleService.confirmHandover(
				slipOrder.getId(), true, "   ", 1L, "admin@agritrace.vn"))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> assertThat(((BusinessException) ex).getCode()).isEqualTo("NEAR_EXPIRY_OVERRIDE_REQUIRED"));

		Order overridden = orderLifecycleService.confirmHandover(
				slipOrder.getId(), true, "Khách xác nhận qua điện thoại nhận lô cận hạn", 1L, "admin@agritrace.vn");
		assertThat(overridden.getOrderStatus()).isEqualTo(OrderStatus.SHIPPING);
		assertThat(overridden.isStockDeducted()).isTrue();
		assertThat(auditLogRepository.findByModuleOrderByCreatedAtDesc("ORDER")).anyMatch(
				l -> "HANDOVER_NEAR_EXPIRY_OVERRIDE".equals(l.getAction())
						&& ("order:" + slipOrder.getOrderCode()).equals(l.getTargetRef())
						&& l.getDetails().contains("Khách xác nhận qua điện thoại"));
	}

	@Test
	void packingDamagedSwapReplacesBatchOrRollsBackWhenOutOfStock() {
		User buyer = createUser("buyer-swap");
		// Flash sale SKU: batch1 is NEAR_EXPIRY (2 days for FRESH), batch2 is SAFE (10 days for FRESH)
		ProductSku fsSku = createSku(DeliveryGroup.FRESH, 100_000L);
		ProductBatch fsBatch1 = createBatch(fsSku, baseToday.plusDays(2), 5);
		ProductBatch fsBatch2 = createBatch(fsSku, baseToday.plusDays(10), 5);

		FlashSaleCampaign campaign = flashSaleService.createCampaign(
				new FlashSaleService.CreateFlashSaleCommand(
						fsBatch1.getId(),
						"Flash Sale Swap " + uniqueSuffix(),
						30,
						5,
						5,
						baseNow.minusMinutes(10),
						baseNow.plusHours(4)
				),
				1L, "admin@agritrace.vn");

		Order fsOrder = placeOrder(buyer.getId(), fsSku.getId(), SaleType.FLASH_SALE, campaign.getId(), 2,
				PaymentMethod.COD, null);
		orderLifecycleService.approveCodOrder(fsOrder.getId(), 1L, "admin@agritrace.vn");
		orderLifecycleService.startPacking(fsOrder.getId(), 1L, "admin@agritrace.vn");

		long originalUnitPrice = fsOrder.getItems().get(0).getUnitPriceVnd();
		assertThat(originalUnitPrice).isEqualTo(70_000L);
		Long allocId = orderBatchAllocationRepository.findByOrderIdWithDetails(fsOrder.getId()).get(0).getId();

		// Swap succeeds: DAMAGED adjustment on fsBatch1, reserved moved to fsBatch2, Flash Sale price kept!
		Order swappedOrder = orderLifecycleService.reportDamagedAndSwapInPacking(
				fsOrder.getId(), allocId, 2, "Bị dập khi đóng gói", 1L, "admin@agritrace.vn");

		assertThat(swappedOrder.getItems().get(0).getUnitPriceVnd()).isEqualTo(70_000L);
		ProductBatch afterOld = reloadBatch(fsBatch1.getId());
		ProductBatch afterNew = reloadBatch(fsBatch2.getId());
		assertThat(afterOld.getOnHandQty()).isEqualTo(3);
		assertThat(afterOld.getReservedQty()).isEqualTo(0);
		assertThat(afterNew.getReservedQty()).isEqualTo(2);

		List<InventoryAdjustment> damagedAdj = inventoryAdjustmentRepository
				.findByBatchIdOrderByCreatedAtDescIdDesc(fsBatch1.getId());
		assertThat(damagedAdj).hasSize(1);
		assertThat(damagedAdj.get(0).getReason()).isEqualTo(AdjustmentReason.DAMAGED);
		assertThat(damagedAdj.get(0).getDeltaQty()).isEqualTo(-2);

		List<OrderBatchAllocation> allocs = orderBatchAllocationRepository.findByOrderIdWithDetails(fsOrder.getId());
		assertThat(allocs).anyMatch(a -> a.getBatch().getId().equals(fsBatch1.getId())
				&& a.getStatus() == AllocationStatus.SWAPPED);
		assertThat(allocs).anyMatch(a -> a.getBatch().getId().equals(fsBatch2.getId())
				&& a.getStatus() == AllocationStatus.RESERVED && a.getAllocatedQty() == 2);

		// Atomic rollback when zero replacement lots exist
		ProductSku soloSku = createSku(DeliveryGroup.STANDARD, 80_000L);
		ProductBatch soloBatch = createBatch(soloSku, baseToday.plusDays(30), 4);
		Order soloOrder = placeOrder(buyer.getId(), soloSku.getId(), SaleType.REGULAR, null, 2, PaymentMethod.COD, null);
		orderLifecycleService.approveCodOrder(soloOrder.getId(), 1L, "admin@agritrace.vn");
		orderLifecycleService.startPacking(soloOrder.getId(), 1L, "admin@agritrace.vn");
		Long soloAllocId = orderBatchAllocationRepository.findByOrderIdWithDetails(soloOrder.getId()).get(0).getId();

		assertThatThrownBy(() -> orderLifecycleService.reportDamagedAndSwapInPacking(
				soloOrder.getId(), soloAllocId, 2, "Rách bao bì", 1L, "admin@agritrace.vn"))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> assertThat(((BusinessException) ex).getCode()).isEqualTo("NO_REPLACEMENT_BATCH"));

		// Verify complete rollback: no DAMAGED adjustment, reservedQty intact, allocation still RESERVED
		ProductBatch soloAfter = reloadBatch(soloBatch.getId());
		assertThat(soloAfter.getOnHandQty()).isEqualTo(4);
		assertThat(soloAfter.getReservedQty()).isEqualTo(2);
		assertThat(inventoryAdjustmentRepository.findByBatchIdOrderByCreatedAtDescIdDesc(soloBatch.getId())).isEmpty();
		assertThat(orderBatchAllocationRepository.findById(soloAllocId).orElseThrow().getStatus())
				.isEqualTo(AllocationStatus.RESERVED);
	}

	@Test
	void deliveryFailedDoesNotRestockAndTriggersRefundPendingIfPaid() {
		User buyer = createUser("buyer-delfail");
		ProductSku sku = createSku(DeliveryGroup.STANDARD, 90_000L);
		ProductBatch batch = createBatch(sku, baseToday.plusDays(30), 10);

		Order order = placeOrder(buyer.getId(), sku.getId(), SaleType.REGULAR, null, 2, PaymentMethod.VNPAY, null);
		vnpayService.createPaymentUrl(order, "127.0.0.1");
		PaymentTransaction txn = latestTxn(order.getId());

		// Pay via valid IPN
		Map<String, String> ipnResp = vnpayService.handleIpnCallback(
				buildSignedVnpayParams(txn.getTxnRef(), order.getTotalAmountVnd(), "00", "00"));
		assertThat(ipnResp.get("RspCode")).isEqualTo("00");

		orderLifecycleService.startPacking(order.getId(), 1L, "admin@agritrace.vn");
		orderLifecycleService.confirmHandover(order.getId(), false, null, 1L, "admin@agritrace.vn");

		ProductBatch afterHandover = reloadBatch(batch.getId());
		assertThat(afterHandover.getOnHandQty()).isEqualTo(8);
		assertThat(afterHandover.getIssuedQty()).isEqualTo(2);

		Order failed = orderLifecycleService.markDeliveryFailed(
				order.getId(), DeliveryFailReason.BUYER_REFUSED, 1L, "admin@agritrace.vn");

		assertThat(failed.getOrderStatus()).isEqualTo(OrderStatus.FAILED);
		assertThat(failed.getShipmentStatus()).isEqualTo(ShipmentStatus.DELIVERY_FAILED);
		assertThat(failed.getDeliveryFailReason()).isEqualTo(DeliveryFailReason.BUYER_REFUSED);
		assertThat(failed.getPaymentStatus()).isEqualTo(PaymentStatus.REFUND_PENDING);

		// Does NOT restock
		ProductBatch afterFail = reloadBatch(batch.getId());
		assertThat(afterFail.getOnHandQty()).isEqualTo(8);
		assertThat(afterFail.getReservedQty()).isEqualTo(0);

		// Refund transaction moves to REFUND_PENDING -> simulateRefund -> REFUNDED
		PaymentTransaction pendingRefund = paymentTransactionRepository.findById(txn.getId()).orElseThrow();
		assertThat(pendingRefund.getStatus()).isEqualTo(PaymentTransactionStatus.REFUND_PENDING);

		PaymentTransaction refunded = vnpayService.simulateRefund(
				pendingRefund.getId(), "Hoàn tiền giao thất bại", 1L, "admin@agritrace.vn");
		assertThat(refunded.getStatus()).isEqualTo(PaymentTransactionStatus.REFUNDED);
		assertThat(orderRepository.findById(order.getId()).orElseThrow().getPaymentStatus())
				.isEqualTo(PaymentStatus.REFUNDED);
	}

	@Test
	void customerCannotAccessOrCancelAnotherCustomersOrder() {
		User alice = createUser("alice-idor");
		User bob = createUser("bob-idor");
		ProductSku sku = createSku(DeliveryGroup.STANDARD, 50_000L);
		ProductBatch batch = createBatch(sku, baseToday.plusDays(30), 10);

		Order aliceCodOrder = placeOrder(alice.getId(), sku.getId(), SaleType.REGULAR, null, 2, PaymentMethod.COD, null);
		Order aliceVnpayOrder = placeOrder(alice.getId(), sku.getId(), SaleType.REGULAR, null, 1, PaymentMethod.VNPAY, null);

		// Cross-user view -> 403
		assertThatThrownBy(() -> orderLifecycleService.getOrderForCustomer(aliceCodOrder.getOrderCode(), bob.getId()))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

		// Cross-user cancel -> 403
		assertThatThrownBy(() -> orderLifecycleService.cancelByCustomer(aliceCodOrder.getId(), bob.getId(), "Test"))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

		// Owner cannot self-cancel VNPAY PENDING
		assertThatThrownBy(() -> orderLifecycleService.cancelByCustomer(aliceVnpayOrder.getId(), alice.getId(), "Đổi ý"))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

		// Owner CAN cancel COD PENDING and reserved stock is released
		Order cancelled = orderLifecycleService.cancelByCustomer(aliceCodOrder.getId(), alice.getId(), "Đổi địa chỉ");
		assertThat(cancelled.getOrderStatus()).isEqualTo(OrderStatus.CANCELLED);
		assertThat(cancelled.isStockReleased()).isTrue();
		assertThat(reloadBatch(batch.getId()).getReservedQty()).isEqualTo(1); // Only VNPay order remains reserved
	}

	@Test
	void handoverBlocksNonExpiredBatchFailingBr175() {
		User buyer = createUser("buyer-br175-ho");
		ProductSku freshSku = createSku(DeliveryGroup.FRESH, 40_000L);
		// Initially SAFE for FRESH (> 2 days threshold): baseToday + 3
		ProductBatch batch = createBatch(freshSku, baseToday.plusDays(3), 10);

		CheckoutDtos.CheckoutRequest req = new CheckoutDtos.CheckoutRequest(
				UUID.randomUUID().toString(),
				List.of(new CheckoutDtos.CheckoutLineRequest(freshSku.getId(), SaleType.REGULAR, null, 2, null)),
				"Nguyễn Văn Fresh",
				"0901234567",
				202,
				"TP. Hồ Chí Minh",
				1442,
				"Quận 1",
				"20101",
				"Phường Bến Nghé",
				"123 Lê Lợi",
				DeliveryMode.FRESH_SAME_DAY,
				PaymentMethod.COD,
				null
		);
		Order order = fefoOrderService.placeOrder(buyer.getId(), req).order();
		orderLifecycleService.approveCodOrder(order.getId(), 1L, "admin@agritrace.vn");
		orderLifecycleService.startPacking(order.getId(), 1L, "admin@agritrace.vn");

		// Advance clock 3 days + 9 hours -> baseToday+3 at 19:00 (after D4 cutoff 18:00).
		// Batch is NOT EXPIRED yet (expiry 23:59:59), but FRESH_SAME_DAY handover ETA is tomorrow 10:00 -> fails BR-175!
		mutableClock.advance(Duration.ofDays(3).plusHours(9));

		assertThatThrownBy(() -> orderLifecycleService.confirmHandover(
				order.getId(), true, "Khách đồng ý cận hạn", 1L, "admin@agritrace.vn"))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> assertThat(((BusinessException) ex).getCode()).isEqualTo("BATCH_BR175_FAILED"));

		ProductBatch unchanged = reloadBatch(batch.getId());
		assertThat(unchanged.getOnHandQty()).isEqualTo(10);
		assertThat(unchanged.getReservedQty()).isEqualTo(2);
		assertThat(unchanged.getIssuedQty()).isEqualTo(0);
		assertThat(orderRepository.findById(order.getId()).orElseThrow().isStockDeducted()).isFalse();
	}

	@Test
	void duplicateIpnPreservesOriginalMetadataAndPending0001IsNoOp() {
		User buyer = createUser("buyer-ipn-dup");
		ProductSku sku = createSku(DeliveryGroup.STANDARD, 65_000L);
		ProductBatch batch = createBatch(sku, baseToday.plusDays(30), 10);

		Order order = placeOrder(buyer.getId(), sku.getId(), SaleType.REGULAR, null, 2, PaymentMethod.VNPAY, null);
		vnpayService.createPaymentUrl(order, "127.0.0.1");
		PaymentTransaction txn = latestTxn(order.getId());

		// 1) Non-terminal 00/01 (pending/in-progress) must NOT fail order or release stock
		Map<String, String> pendingResp = vnpayService.handleIpnCallback(
				buildSignedVnpayParams(txn.getTxnRef(), order.getTotalAmountVnd(), "00", "01", "PENDING-NO"));
		assertThat(pendingResp.get("RspCode")).isEqualTo("00");
		assertThat(orderRepository.findById(order.getId()).orElseThrow().getOrderStatus()).isEqualTo(OrderStatus.PENDING);
		assertThat(paymentTransactionRepository.findById(txn.getId()).orElseThrow().getStatus())
				.isEqualTo(PaymentTransactionStatus.INITIATED);
		assertThat(reloadBatch(batch.getId()).getReservedQty()).isEqualTo(2);

		// 2) Valid 00/00 settles transaction with FIRST-TXN-NO
		Map<String, String> firstResp = vnpayService.handleIpnCallback(
				buildSignedVnpayParams(txn.getTxnRef(), order.getTotalAmountVnd(), "00", "00", "FIRST-TXN-NO"));
		assertThat(firstResp.get("RspCode")).isEqualTo("00");
		PaymentTransaction settled = paymentTransactionRepository.findById(txn.getId()).orElseThrow();
		assertThat(settled.getStatus()).isEqualTo(PaymentTransactionStatus.PAID);
		assertThat(settled.getVnpTransactionNo()).isEqualTo("FIRST-TXN-NO");
		String originalRawPayload = settled.getRawPayload();

		// 3) Duplicate 00/00 replay with different vnp_TransactionNo returns 02 and preserves original metadata
		Map<String, String> dupResp = vnpayService.handleIpnCallback(
				buildSignedVnpayParams(txn.getTxnRef(), order.getTotalAmountVnd(), "00", "00", "SECOND-REPLAY-NO"));
		assertThat(dupResp.get("RspCode")).isEqualTo("02");
		PaymentTransaction afterReplay = paymentTransactionRepository.findById(txn.getId()).orElseThrow();
		assertThat(afterReplay.getVnpTransactionNo()).isEqualTo("FIRST-TXN-NO");
		assertThat(afterReplay.getRawPayload()).isEqualTo(originalRawPayload);
	}

	@Test
	void confirmCodCollectedIsIdempotentWithoutOverwritingTimestamps() {
		User buyer = createUser("buyer-cod-idem");
		ProductSku sku = createSku(DeliveryGroup.STANDARD, 50_000L);
		createBatch(sku, baseToday.plusDays(30), 10);

		Order order = placeOrder(buyer.getId(), sku.getId(), SaleType.REGULAR, null, 1, PaymentMethod.COD, null);
		orderLifecycleService.approveCodOrder(order.getId(), 1L, "admin@agritrace.vn");
		orderLifecycleService.startPacking(order.getId(), 1L, "admin@agritrace.vn");
		orderLifecycleService.confirmHandover(order.getId(), false, null, 1L, "admin@agritrace.vn");
		orderLifecycleService.markDelivered(order.getId(), 1L, "admin@agritrace.vn");

		Order first = orderLifecycleService.confirmCodCollected(order.getId(), 1L, "admin@agritrace.vn");
		LocalDateTime firstPaidAt = first.getPaidAt();
		LocalDateTime firstCompletedAt = first.getCompletedAt();
		assertThat(first.getOrderStatus()).isEqualTo(OrderStatus.COMPLETED);

		mutableClock.advance(Duration.ofHours(2));
		Order second = orderLifecycleService.confirmCodCollected(order.getId(), 1L, "admin@agritrace.vn");
		assertThat(second.getPaidAt()).isEqualTo(firstPaidAt);
		assertThat(second.getCompletedAt()).isEqualTo(firstCompletedAt);
	}

	@Test
	void createPaymentUrlReusesActiveInitiatedTxnAndRejectsNonPendingOrders() {
		User buyer = createUser("buyer-create-guard");
		ProductSku sku = createSku(DeliveryGroup.STANDARD, 50_000L);
		createBatch(sku, baseToday.plusDays(30), 10);

		Order order = placeOrder(buyer.getId(), sku.getId(), SaleType.REGULAR, null, 2, PaymentMethod.VNPAY, null);
		String firstUrl = vnpayService.createPaymentUrl(order, "127.0.0.1");
		String replayUrl = vnpayService.createPaymentUrl(order, "127.0.0.1");
		assertThat(replayUrl).isEqualTo(firstUrl);
		assertThat(paymentTransactionRepository.findAllByOrderByCreatedAtDescIdDesc().stream()
				.filter(t -> t.getOrder().getId().equals(order.getId()))
				.toList()).hasSize(1);

		PaymentTransaction txn = latestTxn(order.getId());
		Map<String, String> ipnResp = vnpayService.handleIpnCallback(
				buildSignedVnpayParams(txn.getTxnRef(), order.getTotalAmountVnd(), "00", "00"));
		assertThat(ipnResp.get("RspCode")).isEqualTo("00");

		Order paidOrder = orderRepository.findById(order.getId()).orElseThrow();
		assertThat(paidOrder.getOrderStatus()).isEqualTo(OrderStatus.CONFIRMED);
		assertThat(paidOrder.getPaymentStatus()).isEqualTo(PaymentStatus.PAID);

		assertThatThrownBy(() -> vnpayService.createPaymentUrl(paidOrder, "127.0.0.1"))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> {
					BusinessException be = (BusinessException) ex;
					assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
					assertThat(be.getCode()).isEqualTo("INVALID_ORDER_STATE");
				});

		Order failedOrder = placeOrder(buyer.getId(), sku.getId(), SaleType.REGULAR, null, 1, PaymentMethod.VNPAY, null);
		vnpayService.createPaymentUrl(failedOrder, "127.0.0.1");
		PaymentTransaction failedTxn = latestTxn(failedOrder.getId());
		simulatorVnpayGateway.setSimulatedOutcome(failedTxn.getTxnRef(), "SIM_UNPAID");
		mutableClock.advance(Duration.ofMinutes(16));
		vnpayService.runQueryDrSweep(false);

		Order reloadedFailed = orderRepository.findById(failedOrder.getId()).orElseThrow();
		assertThat(reloadedFailed.getOrderStatus()).isEqualTo(OrderStatus.FAILED);

		assertThatThrownBy(() -> vnpayService.createPaymentUrl(reloadedFailed, "127.0.0.1"))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> {
					BusinessException be = (BusinessException) ex;
					assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
					assertThat(be.getCode()).isEqualTo("INVALID_ORDER_STATE");
				});
	}

	private Map<String, String> buildSignedVnpayParams(
			String txnRef,
			long amountVnd,
			String responseCode,
			String transactionStatus
	) {
		return buildSignedVnpayParams(txnRef, amountVnd, responseCode, transactionStatus, "14000001");
	}

	private Map<String, String> buildSignedVnpayParams(
			String txnRef,
			long amountVnd,
			String responseCode,
			String transactionStatus,
			String transactionNo
	) {
		Map<String, String> params = new LinkedHashMap<>();
		params.put("vnp_TmnCode", hybridProperties.getVnpay().getTmnCode());
		params.put("vnp_Amount", String.valueOf(amountVnd * 100L));
		params.put("vnp_BankCode", "NCB");
		params.put("vnp_OrderInfo", "Thanh toan don hang " + txnRef);
		params.put("vnp_TransactionNo", transactionNo);
		params.put("vnp_ResponseCode", responseCode);
		params.put("vnp_TransactionStatus", transactionStatus);
		params.put("vnp_TxnRef", txnRef);
		params.put("vnp_PayDate", "20261221100500");
		String sig = VnpaySignatureUtil.signParams(params, hybridProperties.getVnpay().getHashSecret());
		params.put("vnp_SecureHash", sig);
		return params;
	}

	private Order placeOrder(
			Long userId,
			Long skuId,
			SaleType saleType,
			Long flashSaleId,
			int qty,
			PaymentMethod method,
			String note
	) {
		CheckoutDtos.CheckoutLineRequest line = new CheckoutDtos.CheckoutLineRequest(
				skuId, saleType, flashSaleId, qty, null);
		CheckoutDtos.CheckoutRequest req = new CheckoutDtos.CheckoutRequest(
				UUID.randomUUID().toString(),
				List.of(line),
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
				method,
				note
		);
		return fefoOrderService.placeOrder(userId, req).order();
	}

	private User createUser(String prefix) {
		String suffix = uniqueSuffix();
		return userRepository.save(User.builder()
				.email(prefix + "-" + suffix + "@agritrace.vn")
				.passwordHash("$2a$10$dummyhashvaluefortestsonly123456789012345678901234567")
				.fullName(prefix)
				.role(Role.ROLE_USER)
				.locked(false)
				.sessionVersion(1)
				.createdAt(baseNow)
				.updatedAt(baseNow)
				.build());
	}

	private ProductSku createSku(DeliveryGroup group, long priceVnd) {
		String suffix = uniqueSuffix();
		Product product = catalogService.saveProductWithImages(
				new CatalogService.ProductCommand(
						null, category.getId(), "SP " + suffix, null, "Mô tả ngắn", "Mô tả chi tiết",
						"Lâm Đồng", "HTX", null, group, ProductStatus.ACTIVE, true),
				List.of(), 1L, "admin@agritrace.vn");
		return catalogService.saveSku(
				new CatalogService.SkuCommand(
						null, product.getId(), "SKU-" + suffix, "Gói 1kg", "Gói",
						priceVnd, null, 1000, true),
				1L, "admin@agritrace.vn");
	}

	private ProductBatch createBatch(ProductSku sku, LocalDate expiryDate, int qty) {
		return inventoryService.createBatch(
				new InventoryService.CreateBatchCommand(
						"BT-" + uniqueSuffix(), farm.getId(), sku.getId(),
						baseToday.minusDays(1), expiryDate, qty, null, "Lô test"),
				1L, "admin@agritrace.vn");
	}

	private ProductBatch reloadBatch(Long batchId) {
		return productBatchRepository.findById(batchId).orElseThrow();
	}

	private PaymentTransaction latestTxn(Long orderId) {
		return paymentTransactionRepository.findTopByOrderIdOrderByCreatedAtDescIdDesc(orderId).orElseThrow();
	}

	private static String uniqueSuffix() {
		return UUID.randomUUID().toString().replace("-", "").substring(0, 8);
	}
}
