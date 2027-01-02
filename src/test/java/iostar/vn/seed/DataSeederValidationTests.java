package iostar.vn.seed;

import iostar.vn.auth.Role;
import iostar.vn.auth.User;
import iostar.vn.auth.UserRepository;
import iostar.vn.cart.SaleType;
import iostar.vn.catalog.CategoryRepository;
import iostar.vn.catalog.DeliveryGroup;
import iostar.vn.catalog.Product;
import iostar.vn.catalog.ProductRepository;
import iostar.vn.catalog.ProductSku;
import iostar.vn.catalog.ProductSkuRepository;
import iostar.vn.dashboard.AdminDashboardService;
import iostar.vn.dashboard.DashboardDtos;
import iostar.vn.farm.CertificationStatus;
import iostar.vn.farm.Farm;
import iostar.vn.farm.FarmCertification;
import iostar.vn.farm.FarmCertificationRepository;
import iostar.vn.farm.FarmRepository;
import iostar.vn.flashsale.FlashSaleCampaign;
import iostar.vn.flashsale.FlashSaleCampaignRepository;
import iostar.vn.flashsale.FlashSaleService;
import iostar.vn.inventory.AdjustmentReason;
import iostar.vn.inventory.BatchStatus;
import iostar.vn.inventory.CultivationLog;
import iostar.vn.inventory.CultivationLogRepository;
import iostar.vn.inventory.InventoryAdjustment;
import iostar.vn.inventory.InventoryAdjustmentRepository;
import iostar.vn.inventory.ProductBatch;
import iostar.vn.inventory.ProductBatchRepository;
import iostar.vn.order.AllocationStatus;
import iostar.vn.order.Order;
import iostar.vn.order.OrderBatchAllocation;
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
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
		"agritrace.seed.enabled=false",
		"spring.datasource.url=jdbc:h2:mem:agritrace_data01;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;TIME ZONE=+07:00"
})
class DataSeederValidationTests {

	@Autowired
	private DataSeeder dataSeeder;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private CategoryRepository categoryRepository;

	@Autowired
	private FarmRepository farmRepository;

	@Autowired
	private FarmCertificationRepository farmCertificationRepository;

	@Autowired
	private ProductRepository productRepository;

	@Autowired
	private ProductSkuRepository productSkuRepository;

	@Autowired
	private ProductBatchRepository productBatchRepository;

	@Autowired
	private FlashSaleCampaignRepository flashSaleCampaignRepository;

	@Autowired
	private CultivationLogRepository cultivationLogRepository;

	@Autowired
	private InventoryAdjustmentRepository inventoryAdjustmentRepository;

	@Autowired
	private OrderRepository orderRepository;

	@Autowired
	private PaymentTransactionRepository paymentTransactionRepository;

	@Autowired
	private SystemSettingsService systemSettingsService;

	@Autowired
	private AdminDashboardService adminDashboardService;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private Clock clock;

	@Test
	@Transactional
	void seedIfEmptyDoesNotOverwriteExistingRealData() {
		LocalDateTime now = LocalDateTime.now(clock);
		userRepository.save(User.builder()
				.fullName("Real Production User")
				.email("real.user@example.com")
				.passwordHash("encoded-hash")
				.phone("0988000111")
				.role(Role.ROLE_USER)
				.locked(false)
				.sessionVersion(1)
				.createdAt(now)
				.updatedAt(now)
				.build());

		dataSeeder.seedIfEmpty();

		assertThat(userRepository.count()).isEqualTo(1);
		assertThat(userRepository.findByEmailIgnoreCase("real.user@example.com")).isPresent();
		assertThat(userRepository.findByEmailIgnoreCase(DataSeeder.ADMIN_EMAIL)).isEmpty();
		assertThat(productRepository.count()).isZero();
		assertThat(productBatchRepository.count()).isZero();
		assertThat(orderRepository.count()).isZero();
	}

	@Test
	@Transactional
	void seedLoadDatasetIfNeededDoesNotPolluteNonEmptyRealDatabase() {
		LocalDateTime now = LocalDateTime.now(clock);
		userRepository.save(User.builder()
				.fullName("Real Production User")
				.email("real.loadguard@example.com")
				.passwordHash("encoded-hash")
				.phone("0988000222")
				.role(Role.ROLE_USER)
				.locked(false)
				.sessionVersion(1)
				.createdAt(now)
				.updatedAt(now)
				.build());

		dataSeeder.seedLoadDatasetIfNeeded();

		assertThat(userRepository.count()).isEqualTo(1);
		assertThat(userRepository.findByEmailIgnoreCase("real.loadguard@example.com")).isPresent();
		assertThat(userRepository.findByEmailIgnoreCase(DataSeeder.ADMIN_EMAIL)).isEmpty();
		assertThat(productRepository.count()).isZero();
		assertThat(productBatchRepository.count()).isZero();
		assertThat(orderRepository.count()).isZero();
	}

	@Test
	@Transactional
	void loadDatasetMeetsAllData01ScaleIntegrityAndKpiReconciliationCriteria() {
		// Seed and verify idempotency
		dataSeeder.seedLoadDatasetIfNeeded();
		dataSeeder.seedLoadDatasetIfNeeded();
		entityManager.flush();
		entityManager.clear();

		LocalDateTime now = LocalDateTime.now(clock);
		LocalDate today = now.toLocalDate();
		int freshNearDays = systemSettingsService.getInt("D2_FRESH_NEAR_EXPIRY_DAYS");
		int stdNearDays = systemSettingsService.getInt("D2_STANDARD_NEAR_EXPIRY_DAYS");
		LocalDate freshCutoff = today.plusDays(freshNearDays);
		LocalDate stdCutoff = today.plusDays(stdNearDays);

		// 1. Scale targets
		List<Product> products = productRepository.findAll();
		List<ProductSku> skus = productSkuRepository.findAll();
		List<Farm> farms = farmRepository.findAll();
		List<FarmCertification> certs = farmCertificationRepository.findAll();
		List<ProductBatch> batches = productBatchRepository.findAll();
		List<CultivationLog> logs = cultivationLogRepository.findAll();
		List<Order> orders = orderRepository.findAll();
		List<PaymentTransaction> paymentTxns = paymentTransactionRepository.findAll();
		List<InventoryAdjustment> adjustments = inventoryAdjustmentRepository.findAll();

		assertThat(products).hasSize(DataSeeder.LOAD_TARGET_PRODUCTS);
		assertThat(batches).hasSize(DataSeeder.LOAD_TARGET_BATCHES);
		assertThat(orders).hasSize(DataSeeder.LOAD_TARGET_ORDERS);

		// 2. Products & SKUs: no orphans, every product has >= 1 SKU, positive price & weight
		Map<Long, Integer> skuCountByProduct = new HashMap<>();
		Set<String> skuCodes = new HashSet<>();
		for (ProductSku sku : skus) {
			assertThat(sku.getProduct()).isNotNull();
			assertThat(sku.getProduct().getCategory()).isNotNull();
			assertThat(sku.getPriceVnd()).isPositive();
			assertThat(sku.getWeightGrams()).isPositive();
			assertThat(skuCodes.add(sku.getSkuCode())).as("Unique SKU code %s", sku.getSkuCode()).isTrue();
			skuCountByProduct.merge(sku.getProduct().getId(), 1, Integer::sum);
		}
		for (Product prod : products) {
			assertThat(prod.getCategory()).isNotNull();
			assertThat(skuCountByProduct.getOrDefault(prod.getId(), 0))
					.as("Product %s must have >= 1 SKU", prod.getSlug())
					.isGreaterThanOrEqualTo(1);
		}

		// 3. Farms & Certifications: every farm has >= 1 active valid certification
		Map<Long, Long> validCertCountByFarm = new HashMap<>();
		for (FarmCertification cert : certs) {
			assertThat(cert.getFarm()).isNotNull();
			assertThat(cert.getIssueDate()).isBefore(cert.getExpiryDate());
			if (cert.getStatus() == CertificationStatus.ACTIVE
					&& !cert.getIssueDate().isAfter(today)
					&& !cert.getExpiryDate().isBefore(today)) {
				validCertCountByFarm.merge(cert.getFarm().getId(), 1L, Long::sum);
			}
		}
		for (Farm farm : farms) {
			assertThat(validCertCountByFarm.getOrDefault(farm.getId(), 0L))
					.as("Farm %s must have >= 1 active valid certification", farm.getCode())
					.isGreaterThanOrEqualTo(1L);
		}

		// 4. Cultivation logs: no orphans, every batch has >= 1 log
		Map<Long, Integer> logCountByBatch = new HashMap<>();
		for (CultivationLog logEntry : logs) {
			assertThat(logEntry.getBatch()).isNotNull();
			assertThat(logEntry.getActivityDate()).isNotNull();
			assertThat(logEntry.getVersion()).isGreaterThanOrEqualTo(1);
			logCountByBatch.merge(logEntry.getBatch().getId(), 1, Integer::sum);
		}

		// 5. Batches: expiry dates, status consistency, non-negative H/R/F, logs present
		Map<BatchStatus, Long> batchStatusCounts = new EnumMap<>(BatchStatus.class);
		Set<String> batchCodes = new HashSet<>();
		Set<String> qrTokens = new HashSet<>();
		for (ProductBatch batch : batches) {
			assertThat(batch.getFarm()).isNotNull();
			assertThat(batch.getSku()).isNotNull();
			assertThat(batchCodes.add(batch.getBatchCode())).isTrue();
			assertThat(qrTokens.add(batch.getQrToken())).isTrue();
			assertThat(batch.getHarvestDate())
					.as("Batch %s harvestDate must be before expiryDate", batch.getBatchCode())
					.isBefore(batch.getExpiryDate());
			assertThat(batch.getReceivedQty()).isPositive();
			assertThat(batch.getOnHandQty()).isGreaterThanOrEqualTo(0);
			assertThat(batch.getReservedQty()).isGreaterThanOrEqualTo(0);
			assertThat(batch.getIssuedQty()).isGreaterThanOrEqualTo(0);
			assertThat(batch.getFreeQty())
					.as("Batch %s freeQty (H - R) must be >= 0", batch.getBatchCode())
					.isGreaterThanOrEqualTo(0);
			assertThat(batch.getOnHandQty() + batch.getIssuedQty())
					.as("Batch %s onHand + issued <= received", batch.getBatchCode())
					.isLessThanOrEqualTo(batch.getReceivedQty());
			assertThat(logCountByBatch.getOrDefault(batch.getId(), 0))
					.as("Batch %s must have >= 1 cultivation log", batch.getBatchCode())
					.isGreaterThanOrEqualTo(1);

			boolean isFresh = batch.getSku().getProduct().getDeliveryGroup() == DeliveryGroup.FRESH;
			LocalDate cutoff = isFresh ? freshCutoff : stdCutoff;
			switch (batch.getStatus()) {
				case EXPIRED -> {
					assertThat(batch.getExpiryDate()).isBefore(today);
					assertThat(batch.getReservedQty()).isZero();
				}
				case DISPOSED -> {
					assertThat(batch.getOnHandQty()).isZero();
					assertThat(batch.getReservedQty()).isZero();
					assertThat(batch.getDisposedAt()).isNotNull();
				}
				case SOLD_OUT -> {
					assertThat(batch.getOnHandQty()).isZero();
					assertThat(batch.getReservedQty()).isZero();
				}
				case RECALLED -> assertThat(batch.getReservedQty()).isZero();
				case NEAR_EXPIRY -> {
					assertThat(batch.getExpiryDate()).isAfterOrEqualTo(today);
					assertThat(batch.getExpiryDate()).isBeforeOrEqualTo(cutoff);
				}
				case SAFE -> assertThat(batch.getExpiryDate()).isAfter(cutoff);
			}
			batchStatusCounts.merge(batch.getStatus(), 1L, Long::sum);
		}

		// 6. Orders, OrderItems, Allocations, PaymentTransactions consistency + H/R/F/A reconciliation
		Map<Long, Integer> reservedAllocatedByBatch = new HashMap<>();
		Map<Long, List<PaymentTransaction>> txnsByOrder = new HashMap<>();
		for (PaymentTransaction txn : paymentTxns) {
			assertThat(txn.getOrder()).isNotNull();
			txnsByOrder.computeIfAbsent(txn.getOrder().getId(), k -> new java.util.ArrayList<>()).add(txn);
		}

		Map<OrderStatus, Long> orderStatusCounts = new EnumMap<>(OrderStatus.class);
		Map<YearMonth, Long> ordersByMonth = new TreeMap<>();
		LocalDateTime sixMonthsWindowStart = now.minusDays(181);

		for (Order order : orders) {
			assertThat(order.getUser()).isNotNull();
			assertThat(order.getCreatedAt())
					.as("Order %s createdAt within last 6 months", order.getOrderCode())
					.isAfterOrEqualTo(sixMonthsWindowStart)
					.isBeforeOrEqualTo(now.plusMinutes(1));
			assertThat(order.getItems()).isNotEmpty();

			long computedSubtotal = 0L;
			int computedWeight = 0;
			boolean computedFresh = false;
			for (OrderItem item : order.getItems()) {
				assertThat(item.getSku()).isNotNull();
				assertThat(item.getQuantity()).isPositive();
				assertThat(item.getLineTotalVnd()).isEqualTo(item.getUnitPriceVnd() * item.getQuantity());
				computedSubtotal += item.getLineTotalVnd();
				computedWeight += item.getWeightGramsSnapshot() * item.getQuantity();
				if (item.getDeliveryGroupSnapshot() == DeliveryGroup.FRESH) {
					computedFresh = true;
				}
				assertThat(item.getAllocations()).isNotEmpty();
				int sumAlloc = 0;
				for (OrderBatchAllocation alloc : item.getAllocations()) {
					assertThat(alloc.getBatch()).isNotNull();
					assertThat(alloc.getAllocatedQty()).isPositive();
					sumAlloc += alloc.getAllocatedQty();
					if (alloc.getStatus() == AllocationStatus.RESERVED) {
						reservedAllocatedByBatch.merge(alloc.getBatch().getId(), alloc.getAllocatedQty(), Integer::sum);
					}
					// Allocation status vs order status consistency
					switch (order.getOrderStatus()) {
						case COMPLETED, SHIPPING -> assertThat(alloc.getStatus()).isEqualTo(AllocationStatus.ISSUED);
						case CANCELLED -> assertThat(alloc.getStatus()).isEqualTo(AllocationStatus.RELEASED);
						case FAILED -> {
							if (order.getShipmentStatus() == ShipmentStatus.DELIVERY_FAILED) {
								assertThat(alloc.getStatus()).isEqualTo(AllocationStatus.DAMAGED_WRITTEN_OFF);
							} else {
								assertThat(alloc.getStatus()).isEqualTo(AllocationStatus.RELEASED);
							}
						}
						case PENDING, CONFIRMED, PACKING, PACKED ->
								assertThat(alloc.getStatus()).isEqualTo(AllocationStatus.RESERVED);
					}
				}
				assertThat(sumAlloc).isEqualTo(item.getQuantity());
			}

			assertThat(order.getSubtotalVnd()).isEqualTo(computedSubtotal);
			assertThat(order.getTotalAmountVnd()).isEqualTo(computedSubtotal + order.getShippingFeeVnd());
			assertThat(order.getTotalWeightGrams()).isEqualTo(computedWeight);
			assertThat(order.isContainsFresh()).isEqualTo(computedFresh);
			if (order.isContainsFresh()) {
				assertThat(order.getDeliveryMode())
						.as("Fresh order %s must not use STANDARD_GHN", order.getOrderCode())
						.isNotEqualTo(DeliveryMode.STANDARD_GHN);
			}

			// OrderStatus <-> ShipmentStatus <-> PaymentStatus consistency
			switch (order.getOrderStatus()) {
				case COMPLETED -> {
					assertThat(order.getShipmentStatus())
							.as("COMPLETED order %s must be DELIVERED", order.getOrderCode())
							.isEqualTo(ShipmentStatus.DELIVERED);
					assertThat(order.getPaymentStatus())
							.as("COMPLETED order %s must be PAID", order.getOrderCode())
							.isEqualTo(PaymentStatus.PAID);
					assertThat(order.getCompletedAt()).isNotNull();
					assertThat(order.isStockDeducted()).isTrue();
					assertThat(order.isStockReleased()).isFalse();
				}
				case CANCELLED -> {
					assertThat(order.getShipmentStatus()).isEqualTo(ShipmentStatus.CANCELLED);
					assertThat(order.isStockDeducted()).isFalse();
					assertThat(order.isStockReleased()).isTrue();
				}
				case SHIPPING -> {
					assertThat(order.getShipmentStatus()).isEqualTo(ShipmentStatus.DELIVERING);
					assertThat(order.isStockDeducted()).isTrue();
				}
				case FAILED -> {
					if (order.getShipmentStatus() == ShipmentStatus.DELIVERY_FAILED) {
						assertThat(order.isStockDeducted()).isTrue();
					} else {
						assertThat(order.isStockReleased()).isTrue();
					}
				}
				case PENDING, CONFIRMED, PACKING, PACKED -> {
					assertThat(order.isStockDeducted()).isFalse();
					assertThat(order.isStockReleased()).isFalse();
				}
			}

			// VNPay transaction consistency
			if (order.getPaymentMethod() == PaymentMethod.VNPAY) {
				List<PaymentTransaction> orderTxns = txnsByOrder.getOrDefault(order.getId(), List.of());
				assertThat(orderTxns)
						.as("VNPAY order %s must have a PaymentTransaction", order.getOrderCode())
						.isNotEmpty();
				PaymentTransaction txn = orderTxns.get(0);
				assertThat(txn.getAmountVnd()).isEqualTo(order.getTotalAmountVnd());
				if (order.getPaymentStatus() == PaymentStatus.PAID) {
					assertThat(txn.getStatus()).isEqualTo(PaymentTransactionStatus.PAID);
				}
				if (order.getOrderStatus() == OrderStatus.FAILED
						&& order.getShipmentStatus() == ShipmentStatus.DELIVERY_FAILED) {
					assertThat(order.getPaymentStatus())
							.as("Shipped VNPAY DELIVERY_FAILED order %s must be PAID", order.getOrderCode())
							.isEqualTo(PaymentStatus.PAID);
					assertThat(txn.getStatus())
							.as("Shipped VNPAY DELIVERY_FAILED txn %s must be PAID", txn.getTxnRef())
							.isEqualTo(PaymentTransactionStatus.PAID);
				}
			}

			orderStatusCounts.merge(order.getOrderStatus(), 1L, Long::sum);
			ordersByMonth.merge(YearMonth.from(order.getCreatedAt()), 1L, Long::sum);
		}

		// Exact H/R/F/A check across ALL 180 batches: batch.reservedQty == sum(RESERVED allocations)
		for (ProductBatch batch : batches) {
			int expectedReserved = reservedAllocatedByBatch.getOrDefault(batch.getId(), 0);
			assertThat(batch.getReservedQty())
					.as("Batch %s reservedQty (R) must equal sum of RESERVED allocations (A)", batch.getBatchCode())
					.isEqualTo(expectedReserved);
		}

		// 7. 6-month KPI reconciliation against direct DB computation
		LocalDate from = today.minusDays(179);
		LocalDateTime rangeStart = from.atStartOfDay();
		LocalDateTime rangeEndExclusive = today.plusDays(1).atStartOfDay();

		DashboardDtos.SummaryDto summary = adminDashboardService.getSummary(from, today, null);

		long expectedNetRevenue = orders.stream()
				.filter(o -> o.getOrderStatus() == OrderStatus.COMPLETED
						&& o.getCompletedAt() != null
						&& !o.getCompletedAt().isBefore(rangeStart)
						&& o.getCompletedAt().isBefore(rangeEndExclusive))
				.mapToLong(Order::getSubtotalVnd)
				.sum();
		long expectedTotalOrders = orders.stream()
				.filter(o -> !o.getCreatedAt().isBefore(rangeStart) && o.getCreatedAt().isBefore(rangeEndExclusive))
				.count();
		long expectedCompletedOrders = orders.stream()
				.filter(o -> o.getOrderStatus() == OrderStatus.COMPLETED
						&& o.getCompletedAt() != null
						&& !o.getCompletedAt().isBefore(rangeStart)
						&& o.getCompletedAt().isBefore(rangeEndExclusive))
				.count();
		long expectedCancelledOrders = orders.stream()
				.filter(o -> o.getOrderStatus() == OrderStatus.CANCELLED
						&& !o.getCreatedAt().isBefore(rangeStart)
						&& o.getCreatedAt().isBefore(rangeEndExclusive))
				.count();
		double expectedCancelRate = expectedTotalOrders == 0 ? 0.0
				: BigDecimal.valueOf((expectedCancelledOrders * 100.0) / expectedTotalOrders)
				.setScale(2, RoundingMode.HALF_UP).doubleValue();
		long expectedAov = BigDecimal.valueOf(expectedNetRevenue)
				.divide(BigDecimal.valueOf(expectedCompletedOrders), 0, RoundingMode.HALF_UP)
				.longValue();

		long expectedOnHand = batches.stream()
				.filter(b -> b.getStatus() != BatchStatus.DISPOSED)
				.mapToLong(ProductBatch::getOnHandQty)
				.sum();
		long expectedFree = batches.stream()
				.filter(b -> b.getStatus() != BatchStatus.DISPOSED)
				.mapToLong(ProductBatch::getFreeQty)
				.sum();
		long expectedNearExpiry = batches.stream()
				.filter(b -> b.getStatus() != BatchStatus.DISPOSED
						&& b.getStatus() != BatchStatus.RECALLED
						&& b.getOnHandQty() > 0
						&& !b.getExpiryDate().isBefore(today)
						&& !b.getExpiryDate().isAfter(
						b.getSku().getProduct().getDeliveryGroup() == DeliveryGroup.FRESH ? freshCutoff : stdCutoff))
				.count();
		long expectedExpiredUndisposed = batches.stream()
				.filter(b -> b.getStatus() != BatchStatus.DISPOSED
						&& b.getStatus() != BatchStatus.RECALLED
						&& b.getOnHandQty() > 0
						&& b.getExpiryDate().isBefore(today))
				.count();

		Set<AdjustmentReason> lossReasons = EnumSet.of(
				AdjustmentReason.DAMAGED, AdjustmentReason.LOST, AdjustmentReason.EXPIRED_DISPOSED);
		long expectedAdjLossQty = adjustments.stream()
				.filter(a -> lossReasons.contains(a.getReason())
						&& a.getDeltaQty() < 0
						&& !a.getCreatedAt().isBefore(rangeStart)
						&& a.getCreatedAt().isBefore(rangeEndExclusive))
				.mapToLong(a -> Math.abs(a.getDeltaQty()))
				.sum();
		long expectedFailedLossQty = orders.stream()
				.filter(o -> o.getOrderStatus() == OrderStatus.FAILED
						&& o.getShipmentStatus() == ShipmentStatus.DELIVERY_FAILED
						&& o.isStockDeducted()
						&& o.getFailedAt() != null
						&& !o.getFailedAt().isBefore(rangeStart)
						&& o.getFailedAt().isBefore(rangeEndExclusive))
				.flatMap(o -> o.getItems().stream())
				.mapToLong(OrderItem::getQuantity)
				.sum();
		long expectedFsSoldQty = orders.stream()
				.filter(o -> o.getOrderStatus() == OrderStatus.COMPLETED
						&& o.getCompletedAt() != null
						&& !o.getCompletedAt().isBefore(rangeStart)
						&& o.getCompletedAt().isBefore(rangeEndExclusive))
				.flatMap(o -> o.getItems().stream())
				.filter(i -> i.getSaleType() == SaleType.FLASH_SALE)
				.mapToLong(OrderItem::getQuantity)
				.sum();

		assertThat(summary.kpi001NetRevenueVnd()).isEqualTo(expectedNetRevenue);
		assertThat(summary.kpi002TotalOrders()).isEqualTo(expectedTotalOrders);
		assertThat(summary.kpi002CompletedOrders()).isEqualTo(expectedCompletedOrders);
		assertThat(summary.kpi002CancelRatePercent()).isEqualTo(expectedCancelRate);
		assertThat(summary.kpi003AovVnd()).isEqualTo(expectedAov);
		assertThat(summary.kpi004OnHandQty()).isEqualTo(expectedOnHand);
		assertThat(summary.kpi004FreeQty()).isEqualTo(expectedFree);
		assertThat(summary.kpi004NearExpiryBatches()).isEqualTo(expectedNearExpiry);
		assertThat(summary.kpi004ExpiredUndisposedBatches()).isEqualTo(expectedExpiredUndisposed);
		assertThat(summary.kpi006LossQty()).isEqualTo(expectedAdjLossQty + expectedFailedLossQty);
		assertThat(expectedFsSoldQty).isGreaterThan(0L);

		// Every seeded Flash Sale campaign (curated + [FS-6M]) must match FlashSaleService.calculateSalePriceVnd
		List<FlashSaleCampaign> seededCampaigns = flashSaleCampaignRepository.findAllWithDetails();
		assertThat(seededCampaigns).hasSizeGreaterThanOrEqualTo(12);
		for (FlashSaleCampaign c : seededCampaigns) {
			long expectedSalePrice = FlashSaleService.calculateSalePriceVnd(
					c.getBatch().getSku().getPriceVnd(), c.getDiscountPercent());
			assertThat(c.getSalePriceVnd())
					.as("Flash Sale '%s' (%s, base=%d, -%d%%)", c.getTitle(), c.getBatch().getBatchCode(),
							c.getBatch().getSku().getPriceVnd(), c.getDiscountPercent())
					.isEqualTo(expectedSalePrice);
		}
		// Reconciliation must be a no-op when prices already match, and fix any legacy mismatch
		assertThat(dataSeeder.reconcileSeededFlashSalePricesIfNeeded()).isZero();
		FlashSaleCampaign sampleFs = seededCampaigns.get(0);
		long expectedSamplePrice = sampleFs.getSalePriceVnd();
		sampleFs.setSalePriceVnd(expectedSamplePrice - 300L);
		flashSaleCampaignRepository.saveAndFlush(sampleFs);
		assertThat(dataSeeder.reconcileSeededFlashSalePricesIfNeeded()).isEqualTo(1);
		assertThat(flashSaleCampaignRepository.findById(sampleFs.getId()).orElseThrow().getSalePriceVnd())
				.isEqualTo(expectedSamplePrice);

		// KPI-004 must NOT change when changing date filter
		DashboardDtos.SummaryDto shortSummary = adminDashboardService.getSummary(today.minusDays(6), today, null);
		assertThat(shortSummary.kpi004OnHandQty()).isEqualTo(summary.kpi004OnHandQty());
		assertThat(shortSummary.kpi004FreeQty()).isEqualTo(summary.kpi004FreeQty());
		assertThat(shortSummary.kpi004NearExpiryBatches()).isEqualTo(summary.kpi004NearExpiryBatches());
		assertThat(shortSummary.kpi004ExpiredUndisposedBatches()).isEqualTo(summary.kpi004ExpiredUndisposedBatches());

		System.out.println("=== [DATA-01] DATASET VALIDATION SUMMARY ===");
		System.out.printf("Counts: users=%d, categories=%d, farms=%d, certs=%d, products=%d, skus=%d, batches=%d, logs=%d, orders=%d, paymentTxns=%d, adjustments=%d%n",
				userRepository.count(), categoryRepository.count(), farms.size(), certs.size(),
				products.size(), skus.size(), batches.size(), logs.size(), orders.size(), paymentTxns.size(), adjustments.size());
		System.out.println("Batch status breakdown: " + batchStatusCounts);
		System.out.println("Order status breakdown: " + orderStatusCounts);
		System.out.println("Orders by month: " + ordersByMonth);
		System.out.printf("KPI-001 NetRevenue=%d VND | KPI-002 Total=%d Completed=%d CancelRate=%.2f%% | KPI-003 AOV=%d VND%n",
				summary.kpi001NetRevenueVnd(), summary.kpi002TotalOrders(), summary.kpi002CompletedOrders(),
				summary.kpi002CancelRatePercent(), summary.kpi003AovVnd());
		System.out.printf("KPI-004 OnHand=%d Free=%d NearExpiry=%d ExpiredUndisposed=%d | KPI-005 FS=%.2f%% (%.3f kg) | KPI-006 Loss=%d (%.3f kg, %.2f%%)%n",
				summary.kpi004OnHandQty(), summary.kpi004FreeQty(), summary.kpi004NearExpiryBatches(),
				summary.kpi004ExpiredUndisposedBatches(), summary.kpi005FlashSaleSellThroughPercent(),
				summary.kpi005FlashSaleSoldKg(), summary.kpi006LossQty(), summary.kpi006LossKg(),
				summary.kpi006LossRatePercent());
	}
}
