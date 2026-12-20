package iostar.vn.order;

import iostar.vn.auth.Role;
import iostar.vn.auth.User;
import iostar.vn.auth.UserRepository;
import iostar.vn.cart.CartItemRepository;
import iostar.vn.cart.CartService;
import iostar.vn.cart.SaleType;
import iostar.vn.catalog.CatalogService;
import iostar.vn.catalog.Category;
import iostar.vn.catalog.CategoryRepository;
import iostar.vn.catalog.DeliveryGroup;
import iostar.vn.catalog.Product;
import iostar.vn.catalog.ProductRepository;
import iostar.vn.catalog.ProductSku;
import iostar.vn.catalog.ProductSkuRepository;
import iostar.vn.catalog.ProductStatus;
import iostar.vn.common.BusinessException;
import iostar.vn.farm.Farm;
import iostar.vn.farm.FarmRepository;
import iostar.vn.farm.FarmService;
import iostar.vn.flashsale.FlashSaleCampaign;
import iostar.vn.flashsale.FlashSaleCampaignRepository;
import iostar.vn.flashsale.FlashSaleService;
import iostar.vn.inventory.BatchStatus;
import iostar.vn.inventory.InventoryService;
import iostar.vn.inventory.ProductBatch;
import iostar.vn.inventory.ProductBatchRepository;
import iostar.vn.settings.SystemSettingsService;
import iostar.vn.shipping.DeliveryMode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class FefoCheckoutTests {

	@Autowired
	private FefoOrderService fefoOrderService;

	@Autowired
	private OrderRepository orderRepository;

	@Autowired
	private OrderBatchAllocationRepository orderBatchAllocationRepository;

	@Autowired
	private CartService cartService;

	@Autowired
	private CartItemRepository cartItemRepository;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private CatalogService catalogService;

	@Autowired
	private CategoryRepository categoryRepository;

	@Autowired
	private ProductRepository productRepository;

	@Autowired
	private ProductSkuRepository productSkuRepository;

	@Autowired
	private FarmService farmService;

	@Autowired
	private FarmRepository farmRepository;

	@Autowired
	private InventoryService inventoryService;

	@Autowired
	private ProductBatchRepository productBatchRepository;

	@Autowired
	private FlashSaleService flashSaleService;

	@Autowired
	private FlashSaleCampaignRepository flashSaleCampaignRepository;

	@Autowired
	private SystemSettingsService systemSettingsService;

	@Autowired
	private TransactionTemplate transactionTemplate;

	@Autowired
	private Clock clock;

	private LocalDateTime now;
	private LocalDate today;

	@BeforeEach
	void setUp() {
		systemSettingsService.ensureDefaults();
		now = LocalDateTime.now(clock);
		today = now.toLocalDate();
	}

	@Test
	void duplicateSubmitAfterCartClearedReturnsSameOrderAndMismatchedPayloadReturns409() {
		Fixture f = createStandardFixture(10);
		try {
			cartService.addItem(f.user.getId(), f.sku.getId(), SaleType.REGULAR, null, 2);
			assertThat(cartItemRepository.findByUserIdOrderByCreatedAtAscIdAsc(f.user.getId())).hasSize(1);

			String idemKey = "idem-" + UUID.randomUUID();
			CheckoutDtos.CheckoutRequest req = new CheckoutDtos.CheckoutRequest(
					idemKey,
					List.of(new CheckoutDtos.CheckoutLineRequest(
							f.sku.getId(), SaleType.REGULAR, null, 2, f.sku.getPriceVnd())),
					"Nguyen Van A",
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
			);

			CheckoutDtos.CheckoutResult first = fefoOrderService.placeOrder(f.user.getId(), req);
			assertThat(first.idempotentReplay()).isFalse();
			assertThat(first.order().getOrderCode()).isNotBlank();
			assertThat(first.order().getOrderStatus()).isEqualTo(OrderStatus.PENDING);
			assertThat(first.order().getPaymentStatus()).isEqualTo(PaymentStatus.UNPAID);

			// Cart items must be cleared after checkout
			assertThat(cartItemRepository.findByUserIdOrderByCreatedAtAscIdAsc(f.user.getId())).isEmpty();
			ProductBatch afterFirst = productBatchRepository.findById(f.batch.getId()).orElseThrow();
			assertThat(afterFirst.getReservedQty()).isEqualTo(2);

			// Replay identical payload AFTER cart_items is empty -> returns same orderCode, replay=true, reserved_qty unchanged
			CheckoutDtos.CheckoutResult replay = fefoOrderService.placeOrder(f.user.getId(), req);
			assertThat(replay.idempotentReplay()).isTrue();
			assertThat(replay.order().getOrderCode()).isEqualTo(first.order().getOrderCode());
			ProductBatch afterReplay = productBatchRepository.findById(f.batch.getId()).orElseThrow();
			assertThat(afterReplay.getReservedQty()).isEqualTo(2);

			// Replay same key with altered quantity -> 409 CONFLICT
			CheckoutDtos.CheckoutRequest alteredQty = new CheckoutDtos.CheckoutRequest(
					idemKey,
					List.of(new CheckoutDtos.CheckoutLineRequest(
							f.sku.getId(), SaleType.REGULAR, null, 3, f.sku.getPriceVnd())),
					"Nguyen Van A",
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
			);
			assertThatThrownBy(() -> fefoOrderService.placeOrder(f.user.getId(), alteredQty))
					.isInstanceOf(BusinessException.class)
					.satisfies(ex -> {
						BusinessException be = (BusinessException) ex;
						assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
						assertThat(be.getCode()).isEqualTo("IDEMPOTENCY_CONFLICT");
					});

			// Replay same key with altered address -> 409 CONFLICT
			CheckoutDtos.CheckoutRequest alteredAddress = new CheckoutDtos.CheckoutRequest(
					idemKey,
					List.of(new CheckoutDtos.CheckoutLineRequest(
							f.sku.getId(), SaleType.REGULAR, null, 2, f.sku.getPriceVnd())),
					"Nguyen Van A",
					"0901234567",
					202,
					"TP. Hồ Chí Minh",
					1442,
					"Quận 1",
					"20101",
					"Phường Bến Nghé",
					"456 Nguyễn Huệ",
					DeliveryMode.WAREHOUSE_PICKUP,
					PaymentMethod.COD,
					"Giao giờ hành chính"
			);
			assertThatThrownBy(() -> fefoOrderService.placeOrder(f.user.getId(), alteredAddress))
					.isInstanceOf(BusinessException.class)
					.satisfies(ex -> {
						BusinessException be = (BusinessException) ex;
						assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
						assertThat(be.getCode()).isEqualTo("IDEMPOTENCY_CONFLICT");
					});

			assertThat(productBatchRepository.findById(f.batch.getId()).orElseThrow().getReservedQty()).isEqualTo(2);
		} finally {
			cleanupFixture(f, List.of(), List.of());
		}
	}

	@Test
	void pendingCapBlocksThirdCodAndThirdVnpayOrderIndependently() {
		Fixture f = createStandardFixture(20);
		try {
			// 2 COD orders succeed
			CheckoutDtos.CheckoutResult cod1 = fefoOrderService.placeOrder(
					f.user.getId(), pickupRequest("cod-1-" + UUID.randomUUID(), f.sku.getId(), 1, PaymentMethod.COD));
			CheckoutDtos.CheckoutResult cod2 = fefoOrderService.placeOrder(
					f.user.getId(), pickupRequest("cod-2-" + UUID.randomUUID(), f.sku.getId(), 1, PaymentMethod.COD));
			assertThat(cod1.order().getOrderStatus()).isEqualTo(OrderStatus.PENDING);
			assertThat(cod2.order().getOrderStatus()).isEqualTo(OrderStatus.PENDING);

			// 3rd COD throws 400
			assertThatThrownBy(() -> fefoOrderService.placeOrder(
					f.user.getId(), pickupRequest("cod-3-" + UUID.randomUUID(), f.sku.getId(), 1, PaymentMethod.COD)))
					.isInstanceOf(BusinessException.class)
					.satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

			// VNPay cap is independent: 1st and 2nd succeed
			CheckoutDtos.CheckoutResult vnp1 = fefoOrderService.placeOrder(
					f.user.getId(), pickupRequest("vnp-1-" + UUID.randomUUID(), f.sku.getId(), 1, PaymentMethod.VNPAY));
			CheckoutDtos.CheckoutResult vnp2 = fefoOrderService.placeOrder(
					f.user.getId(), pickupRequest("vnp-2-" + UUID.randomUUID(), f.sku.getId(), 1, PaymentMethod.VNPAY));
			assertThat(vnp1.order().getPaymentStatus()).isEqualTo(PaymentStatus.PENDING);
			assertThat(vnp1.order().getPaymentExpiresAt()).isNotNull();
			assertThat(vnp2.order().getOrderStatus()).isEqualTo(OrderStatus.PENDING);

			// 3rd VNPay throws 400
			assertThatThrownBy(() -> fefoOrderService.placeOrder(
					f.user.getId(), pickupRequest("vnp-3-" + UUID.randomUUID(), f.sku.getId(), 1, PaymentMethod.VNPAY)))
					.isInstanceOf(BusinessException.class)
					.satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
		} finally {
			cleanupFixture(f, List.of(), List.of());
		}
	}

	@Test
	void fefoAllocatesInExpiryThenReceivedThenIdOrderSkippingExpiredAndBr175FailingLots() {
		String oldBuffer = systemSettingsService.getString("D6_STANDARD_BUFFER_MINUTES");
		// Hanoi GHN leadDays = 3 -> ETA = (today + 3) 23:59:00. With buffer 10080 min (7 days), limit = (today + 10) 23:59:00.
		systemSettingsService.updateSettings(Map.of("D6_STANDARD_BUFFER_MINUTES", "10080"), 1L, "admin@agritrace.vn");

		Fixture f = createStandardFixture(0);
		List<Long> extraBatchIds = new ArrayList<>();
		try {
			// Delete default unused batch so only controlled test batches exist
			productBatchRepository.deleteById(f.batch.getId());

			// 1. Expired batch with stale persisted status SAFE -> MUST be skipped
			ProductBatch expired = inventoryService.createBatch(
					new InventoryService.CreateBatchCommand(
							"FEFO-EXP-" + suffix(), f.farm.getId(), f.sku.getId(),
							today.minusDays(20), today.plusDays(30), 5, null, null),
					1L, "admin@agritrace.vn");
			expired.setExpiryDate(today.minusDays(1));
			expired.setStatus(BatchStatus.SAFE);
			expired = productBatchRepository.saveAndFlush(expired);
			extraBatchIds.add(expired.getId());

			// 2. BR-175 failing batch: SAFE (daysRemaining=9 > D2=7), but limit is (today + 10) 23:59:00 -> MUST be skipped
			ProductBatch br175Fail = inventoryService.createBatch(
					new InventoryService.CreateBatchCommand(
							"FEFO-BR175-" + suffix(), f.farm.getId(), f.sku.getId(),
							today.minusDays(5), today.plusDays(9), 5, null, null),
					1L, "admin@agritrace.vn");
			assertThat(br175Fail.getStatus()).isEqualTo(BatchStatus.SAFE);
			extraBatchIds.add(br175Fail.getId());

			LocalDateTime earlierReceived = now.minusHours(2).withNano(0);
			LocalDateTime laterReceived = now.minusHours(1).withNano(0);

			// 3. Later expiry (today + 15), OLDEST received -> MUST be allocated 4th
			ProductBatch lotD = inventoryService.createBatch(
					new InventoryService.CreateBatchCommand(
							"FEFO-D-" + suffix(), f.farm.getId(), f.sku.getId(),
							today.minusDays(5), today.plusDays(15), 5, null, null),
					1L, "admin@agritrace.vn");
			lotD.setCreatedAt(now.minusHours(5).withNano(0));
			lotD = productBatchRepository.saveAndFlush(lotD);
			extraBatchIds.add(lotD.getId());

			// 4. Same expiry (today + 12), later received, LOWER id -> MUST be allocated 2nd
			ProductBatch lotB = inventoryService.createBatch(
					new InventoryService.CreateBatchCommand(
							"FEFO-B-" + suffix(), f.farm.getId(), f.sku.getId(),
							today.minusDays(5), today.plusDays(12), 2, null, null),
					1L, "admin@agritrace.vn");
			lotB.setCreatedAt(laterReceived);
			lotB = productBatchRepository.saveAndFlush(lotB);
			extraBatchIds.add(lotB.getId());

			// 5. Same expiry (today + 12), SAME later received, HIGHER id -> MUST be allocated 3rd
			ProductBatch lotC = inventoryService.createBatch(
					new InventoryService.CreateBatchCommand(
							"FEFO-C-" + suffix(), f.farm.getId(), f.sku.getId(),
							today.minusDays(5), today.plusDays(12), 2, null, null),
					1L, "admin@agritrace.vn");
			lotC.setCreatedAt(laterReceived);
			lotC = productBatchRepository.saveAndFlush(lotC);
			extraBatchIds.add(lotC.getId());
			assertThat(lotB.getId()).isLessThan(lotC.getId());

			// 6. Same expiry (today + 12), EARLIER received -> MUST be allocated 1st (even though highest id!)
			ProductBatch lotA = inventoryService.createBatch(
					new InventoryService.CreateBatchCommand(
							"FEFO-A-" + suffix(), f.farm.getId(), f.sku.getId(),
							today.minusDays(5), today.plusDays(12), 2, null, null),
					1L, "admin@agritrace.vn");
			lotA.setCreatedAt(earlierReceived);
			lotA = productBatchRepository.saveAndFlush(lotA);
			extraBatchIds.add(lotA.getId());

			CheckoutDtos.CheckoutRequest req = new CheckoutDtos.CheckoutRequest(
					"fefo-" + UUID.randomUUID(),
					List.of(new CheckoutDtos.CheckoutLineRequest(
							f.sku.getId(), SaleType.REGULAR, null, 7, f.sku.getPriceVnd())),
					"Le Thi C",
					"0909876543",
					201,
					"Hà Nội",
					1482,
					"Quận Ba Đình",
					"10101",
					"Phường Điện Biên",
					"10 Hoàng Diệu",
					DeliveryMode.STANDARD_GHN,
					PaymentMethod.COD,
					null
			);

			CheckoutDtos.CheckoutResult result = fefoOrderService.placeOrder(f.user.getId(), req);
			List<OrderBatchAllocation> allocs = orderBatchAllocationRepository
					.findByOrderIdWithDetails(result.order().getId());

			assertThat(allocs).hasSize(4);
			assertThat(allocs.stream().map(a -> a.getBatch().getId()).toList())
					.containsExactly(lotA.getId(), lotB.getId(), lotC.getId(), lotD.getId());
			assertThat(allocs.stream().map(OrderBatchAllocation::getAllocatedQty).toList())
					.containsExactly(2, 2, 2, 1);
			assertThat(allocs).allMatch(a -> a.getStatus() == AllocationStatus.RESERVED);

			// Verify reserved_qty on every lot
			assertThat(productBatchRepository.findById(expired.getId()).orElseThrow().getReservedQty()).isEqualTo(0);
			assertThat(productBatchRepository.findById(br175Fail.getId()).orElseThrow().getReservedQty()).isEqualTo(0);
			assertThat(productBatchRepository.findById(lotA.getId()).orElseThrow().getReservedQty()).isEqualTo(2);
			assertThat(productBatchRepository.findById(lotB.getId()).orElseThrow().getReservedQty()).isEqualTo(2);
			assertThat(productBatchRepository.findById(lotC.getId()).orElseThrow().getReservedQty()).isEqualTo(2);
			assertThat(productBatchRepository.findById(lotD.getId()).orElseThrow().getReservedQty()).isEqualTo(1);
		} finally {
			systemSettingsService.updateSettings(Map.of("D6_STANDARD_BUFFER_MINUTES", oldBuffer), 1L, "admin@agritrace.vn");
			cleanupFixture(f, extraBatchIds, List.of());
		}
	}

	@Test
	void concurrentLastPackRaceNeverOversellsOrDeadlocks() throws Exception {
		// Deliberately NOT @Transactional so all 10 threads execute real DB transactions with PESSIMISTIC_WRITE locks
		Fixture f = createStandardFixture(3);
		List<User> buyers = new ArrayList<>();
		for (int i = 0; i < 10; i++) {
			buyers.add(createUser("race-" + i + "-" + suffix() + "@agritrace.vn", "Buyer " + i));
		}

		ExecutorService pool = Executors.newFixedThreadPool(10);
		CountDownLatch ready = new CountDownLatch(10);
		CountDownLatch start = new CountDownLatch(1);
		AtomicInteger succeeded = new AtomicInteger();
		AtomicInteger failedCleanly = new AtomicInteger();
		List<Throwable> unexpected = Collections.synchronizedList(new ArrayList<>());

		try {
			List<Future<?>> futures = new ArrayList<>();
			for (User buyer : buyers) {
				futures.add(pool.submit(() -> {
					ready.countDown();
					try {
						start.await();
						CheckoutDtos.CheckoutRequest req = pickupRequest(
								"race-idem-" + buyer.getId() + "-" + UUID.randomUUID(),
								f.sku.getId(),
								1,
								PaymentMethod.COD);
						CheckoutDtos.CheckoutResult res = fefoOrderService.placeOrder(buyer.getId(), req);
						if (!res.idempotentReplay()) {
							succeeded.incrementAndGet();
						}
					} catch (BusinessException ex) {
						if (ex.getStatus() == HttpStatus.CONFLICT || ex.getStatus() == HttpStatus.BAD_REQUEST) {
							failedCleanly.incrementAndGet();
						} else {
							unexpected.add(ex);
						}
					} catch (Throwable t) {
						unexpected.add(t);
					}
				}));
			}

			assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
			start.countDown();

			for (Future<?> future : futures) {
				future.get(15, TimeUnit.SECONDS);
			}

			assertThat(unexpected).isEmpty();
			assertThat(succeeded.get()).isEqualTo(3);
			assertThat(failedCleanly.get()).isEqualTo(7);

			ProductBatch finalBatch = productBatchRepository.findById(f.batch.getId()).orElseThrow();
			assertThat(finalBatch.getOnHandQty()).isEqualTo(3);
			assertThat(finalBatch.getReservedQty()).isEqualTo(3);
			assertThat(finalBatch.getFreeQty()).isEqualTo(0);
		} finally {
			pool.shutdownNow();
			cleanupFixture(f, List.of(), buyers);
		}
	}

	@Test
	void simultaneousDoubleClickWithSameIdempotencyKeyReturnsSameOrder() throws Exception {
		Fixture f = createStandardFixture(5);
		ExecutorService pool = Executors.newFixedThreadPool(2);
		CountDownLatch ready = new CountDownLatch(2);
		CountDownLatch start = new CountDownLatch(1);
		String idemKey = "dbl-" + UUID.randomUUID();
		CheckoutDtos.CheckoutRequest req = pickupRequest(idemKey, f.sku.getId(), 2, PaymentMethod.COD);

		try {
			List<Future<CheckoutDtos.CheckoutResult>> futures = new ArrayList<>();
			for (int i = 0; i < 2; i++) {
				futures.add(pool.submit(() -> {
					ready.countDown();
					start.await();
					return fefoOrderService.placeOrder(f.user.getId(), req);
				}));
			}

			assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
			start.countDown();

			CheckoutDtos.CheckoutResult r1 = futures.get(0).get(15, TimeUnit.SECONDS);
			CheckoutDtos.CheckoutResult r2 = futures.get(1).get(15, TimeUnit.SECONDS);

			assertThat(r1.order().getOrderCode()).isEqualTo(r2.order().getOrderCode());
			assertThat(List.of(r1.idempotentReplay(), r2.idempotentReplay())).containsExactlyInAnyOrder(false, true);
			assertThat(productBatchRepository.findById(f.batch.getId()).orElseThrow().getReservedQty()).isEqualTo(2);
		} finally {
			pool.shutdownNow();
			cleanupFixture(f, List.of(), List.of());
		}
	}

	@Test
	void flashSaleMaxQtyPerUserEnforcedAcrossOrders() {
		Fixture f = createStandardFixture(10);
		List<Long> extraBatchIds = new ArrayList<>();
		Long campaignId = null;
		try {
			// Create a NEAR_EXPIRY batch for the fresh-enough Flash Sale (expiring tomorrow)
			ProductBatch nearExpiry = inventoryService.createBatch(
					new InventoryService.CreateBatchCommand(
							"FS-NEAR-" + suffix(), f.farm.getId(), f.sku.getId(),
							today.minusDays(5), today.plusDays(3), 10, null, null),
					1L, "admin@agritrace.vn");
			assertThat(nearExpiry.getStatus()).isEqualTo(BatchStatus.NEAR_EXPIRY);
			extraBatchIds.add(nearExpiry.getId());

			FlashSaleCampaign campaign = flashSaleService.createCampaign(
					new FlashSaleService.CreateFlashSaleCommand(
							nearExpiry.getId(),
							"Flash Sale Gạo ST25",
							30,
							10,
							2,
							now.minusHours(1),
							now.plusHours(4)),
					1L, "admin@agritrace.vn");
			campaignId = campaign.getId();

			// First order buys 2 packs -> succeeds
			CheckoutDtos.CheckoutRequest order1 = new CheckoutDtos.CheckoutRequest(
					"fs-1-" + UUID.randomUUID(),
					List.of(new CheckoutDtos.CheckoutLineRequest(
							f.sku.getId(), SaleType.FLASH_SALE, campaign.getId(), 2, campaign.getSalePriceVnd())),
					"Pham Van D",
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
					null
			);
			CheckoutDtos.CheckoutResult res1 = fefoOrderService.placeOrder(f.user.getId(), order1);
			assertThat(res1.order().getSubtotalVnd()).isEqualTo(campaign.getSalePriceVnd() * 2L);
			assertThat(fefoOrderService.countUserFlashSaleQty(f.user.getId(), campaign.getId())).isEqualTo(2);

			// Second attempt for 1 more pack -> throws BusinessException(400)
			final Long cid = campaign.getId();
			final long salePrice = campaign.getSalePriceVnd();
			CheckoutDtos.CheckoutRequest order2 = new CheckoutDtos.CheckoutRequest(
					"fs-2-" + UUID.randomUUID(),
					List.of(new CheckoutDtos.CheckoutLineRequest(
							f.sku.getId(), SaleType.FLASH_SALE, cid, 1, salePrice)),
					"Pham Van D",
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
					null
			);
			assertThatThrownBy(() -> fefoOrderService.placeOrder(f.user.getId(), order2))
					.isInstanceOf(BusinessException.class)
					.satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

			assertThat(flashSaleCampaignRepository.findById(cid).orElseThrow().getReservedQty()).isEqualTo(2);
			assertThat(productBatchRepository.findById(nearExpiry.getId()).orElseThrow().getReservedQty()).isEqualTo(2);
		} finally {
			if (campaignId != null) {
				final Long cid = campaignId;
				transactionTemplate.executeWithoutResult(status -> {
					orderRepository.findAll().stream()
							.filter(o -> o.getUser().getId().equals(f.user.getId()))
							.forEach(orderRepository::delete);
					flashSaleCampaignRepository.deleteById(cid);
				});
			}
			cleanupFixture(f, extraBatchIds, List.of());
		}
	}

	private CheckoutDtos.CheckoutRequest pickupRequest(
			String idemKey, Long skuId, int qty, PaymentMethod paymentMethod) {
		return new CheckoutDtos.CheckoutRequest(
				idemKey,
				List.of(new CheckoutDtos.CheckoutLineRequest(skuId, SaleType.REGULAR, null, qty, null)),
				"Nguyen Test",
				"0900000001",
				202,
				"TP. Hồ Chí Minh",
				1442,
				"Quận 1",
				"20101",
				"Phường Bến Nghé",
				"123 Lê Lợi",
				DeliveryMode.WAREHOUSE_PICKUP,
				paymentMethod,
				null
		);
	}

	private Fixture createStandardFixture(int initialQty) {
		String s = suffix();
		User user = createUser("user-" + s + "@agritrace.vn", "User " + s);
		Category cat = catalogService.saveCategory(
				new CatalogService.CategoryCommand(null, "Cat " + s, null, null, null, 1, true),
				1L, "admin@agritrace.vn");
		Product product = catalogService.saveProductWithImages(
				new CatalogService.ProductCommand(
						null, cat.getId(), "Gạo ST25 " + s, null, "Thơm", "Mô tả",
						"Sóc Trăng", "HTX", null, DeliveryGroup.STANDARD, ProductStatus.ACTIVE, true),
				List.of(), 1L, "admin@agritrace.vn");
		ProductSku sku = catalogService.saveSku(
				new CatalogService.SkuCommand(null, product.getId(), "SKU-" + s, "5kg", "túi", 150_000L, null, 1_000, true),
				1L, "admin@agritrace.vn");
		Farm farm = farmService.saveFarm(
				new FarmService.FarmCommand(
						null, "FM-" + s, "Farm " + s, "Sóc Trăng", "Sóc Trăng",
						"Khu A", null, null, null, null, true),
				1L, "admin@agritrace.vn");

		ProductBatch batch = null;
		if (initialQty > 0) {
			batch = inventoryService.createBatch(
					new InventoryService.CreateBatchCommand(
							"BAT-" + s, farm.getId(), sku.getId(),
							today.minusDays(5), today.plusDays(60), initialQty, null, null),
					1L, "admin@agritrace.vn");
		} else {
			batch = inventoryService.createBatch(
					new InventoryService.CreateBatchCommand(
							"BAT-" + s, farm.getId(), sku.getId(),
							today.minusDays(5), today.plusDays(60), 1, null, null),
					1L, "admin@agritrace.vn");
		}
		return new Fixture(user, cat, product, sku, farm, batch);
	}

	private User createUser(String email, String fullName) {
		return userRepository.save(User.builder()
				.email(email)
				.fullName(fullName)
				.passwordHash("$2a$10$dummyhashvaluefortestsonly123456789012345678901234567")
				.role(Role.ROLE_USER)
				.locked(false)
				.sessionVersion(1)
				.createdAt(now)
				.updatedAt(now)
				.build());
	}

	private void cleanupFixture(Fixture f, List<Long> extraBatchIds, List<User> extraUsers) {
		transactionTemplate.executeWithoutResult(status -> {
			List<Long> userIds = new ArrayList<>();
			userIds.add(f.user.getId());
			for (User u : extraUsers) {
				userIds.add(u.getId());
			}
			for (Long uid : userIds) {
				cartItemRepository.deleteByUserId(uid);
			}
			List<Order> orders = orderRepository.findAll().stream()
					.filter(o -> userIds.contains(o.getUser().getId()))
					.toList();
			orderRepository.deleteAll(orders);
			orderRepository.flush();

			for (Long bid : extraBatchIds) {
				if (productBatchRepository.existsById(bid)) {
					productBatchRepository.deleteById(bid);
				}
			}
			if (f.batch != null && productBatchRepository.existsById(f.batch.getId())) {
				productBatchRepository.deleteById(f.batch.getId());
			}
			productBatchRepository.flush();

			if (productSkuRepository.existsById(f.sku.getId())) {
				productSkuRepository.deleteById(f.sku.getId());
			}
			if (productRepository.existsById(f.product.getId())) {
				productRepository.deleteById(f.product.getId());
			}
			if (categoryRepository.existsById(f.category.getId())) {
				categoryRepository.deleteById(f.category.getId());
			}
			if (farmRepository.existsById(f.farm.getId())) {
				farmRepository.deleteById(f.farm.getId());
			}
			for (Long uid : userIds) {
				if (userRepository.existsById(uid)) {
					userRepository.deleteById(uid);
				}
			}
		});
	}

	private static String suffix() {
		return UUID.randomUUID().toString().substring(0, 8).toUpperCase();
	}

	private record Fixture(User user, Category category, Product product, ProductSku sku, Farm farm, ProductBatch batch) {
	}
}
