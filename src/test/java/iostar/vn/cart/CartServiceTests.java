package iostar.vn.cart;

import iostar.vn.auth.Role;
import iostar.vn.auth.User;
import iostar.vn.auth.UserRepository;
import iostar.vn.catalog.CatalogService;
import iostar.vn.catalog.Category;
import iostar.vn.catalog.DeliveryGroup;
import iostar.vn.catalog.Product;
import iostar.vn.catalog.ProductSku;
import iostar.vn.catalog.ProductSkuRepository;
import iostar.vn.catalog.ProductStatus;
import iostar.vn.common.BusinessException;
import iostar.vn.farm.Farm;
import iostar.vn.farm.FarmService;
import iostar.vn.flashsale.FlashSaleCampaign;
import iostar.vn.flashsale.FlashSaleService;
import iostar.vn.inventory.BatchStatus;
import iostar.vn.inventory.InventoryService;
import iostar.vn.inventory.ProductBatch;
import iostar.vn.inventory.ProductBatchRepository;
import iostar.vn.settings.SystemSettingsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class CartServiceTests {

	@Autowired
	private CartService cartService;

	@Autowired
	private CartItemRepository cartItemRepository;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private CatalogService catalogService;

	@Autowired
	private ProductSkuRepository productSkuRepository;

	@Autowired
	private FarmService farmService;

	@Autowired
	private InventoryService inventoryService;

	@Autowired
	private ProductBatchRepository productBatchRepository;

	@Autowired
	private FlashSaleService flashSaleService;

	@Autowired
	private SystemSettingsService systemSettingsService;

	@Autowired
	private Clock clock;

	private User userA;
	private User userB;
	private Farm farm;
	private Category category;
	private Product freshProduct;
	private Product standardProduct;
	private ProductSku tomatoSku;
	private ProductSku riceSku;
	private ProductSku inactiveSku;
	private ProductBatch tomatoSafeBatch;
	private ProductBatch tomatoNearExpiryBatch;
	private FlashSaleCampaign tomatoFlashSale;
	private LocalDate today;
	private LocalDateTime now;

	@BeforeEach
	void setUp() {
		systemSettingsService.ensureDefaults();
		now = LocalDateTime.now(clock);
		today = now.toLocalDate();

		userA = createUser("usera@agritrace.vn", "Nguyen Van A");
		userB = createUser("userb@agritrace.vn", "Tran Thi B");

		category = catalogService.saveCategory(
				new CatalogService.CategoryCommand(null, "Nông sản sạch", null, null, null, 1, true),
				1L, "admin@agritrace.vn");

		freshProduct = catalogService.saveProductWithImages(
				new CatalogService.ProductCommand(
						null, category.getId(), "Cà chua bi hữu cơ", null, "Ngọt thanh", "Mô tả",
						"Đà Lạt", "Nông trại Xanh", null,
						DeliveryGroup.FRESH, ProductStatus.ACTIVE, true),
				List.of(), 1L, "admin@agritrace.vn");

		standardProduct = catalogService.saveProductWithImages(
				new CatalogService.ProductCommand(
						null, category.getId(), "Gạo ST25", null, "Thơm dẻo", "Mô tả",
						"Sóc Trăng", "HTX ST25", null,
						DeliveryGroup.STANDARD, ProductStatus.ACTIVE, false),
				List.of(), 1L, "admin@agritrace.vn");

		tomatoSku = catalogService.saveSku(
				new CatalogService.SkuCommand(null, freshProduct.getId(), "CCB-500G", "500g", "hộp", 49_000L, 55_000L, 500, true),
				1L, "admin@agritrace.vn");

		riceSku = catalogService.saveSku(
				new CatalogService.SkuCommand(null, standardProduct.getId(), "ST25-5KG", "5kg", "túi", 160_000L, null, 5_000, true),
				1L, "admin@agritrace.vn");

		inactiveSku = catalogService.saveSku(
				new CatalogService.SkuCommand(null, freshProduct.getId(), "CCB-OLD", "1kg", "hộp", 90_000L, null, 1_000, false),
				1L, "admin@agritrace.vn");

		farm = farmService.saveFarm(
				new FarmService.FarmCommand(
						null, "NT-CART", "Nông trại Cart", "Lâm Đồng", "Đà Lạt",
						"Khu B", null, null, null, null, true),
				1L, "admin@agritrace.vn");

		// SAFE regular stock for tomato (10 units) and rice (5 units)
		tomatoSafeBatch = inventoryService.createBatch(
				new InventoryService.CreateBatchCommand(
						"AT-TOM-SAFE", farm.getId(), tomatoSku.getId(),
						today.minusDays(1), today.plusDays(10), 10, null, null),
				1L, "admin@agritrace.vn");

		inventoryService.createBatch(
				new InventoryService.CreateBatchCommand(
						"AT-RICE-SAFE", farm.getId(), riceSku.getId(),
						today.minusDays(5), today.plusDays(60), 5, null, null),
				1L, "admin@agritrace.vn");

		// NEAR_EXPIRY batch for Flash Sale (expires tomorrow for FRESH threshold)
		tomatoNearExpiryBatch = inventoryService.createBatch(
				new InventoryService.CreateBatchCommand(
						"AT-TOM-NEAR", farm.getId(), tomatoSku.getId(),
						today.minusDays(2), today.plusDays(1), 8, null, null),
				1L, "admin@agritrace.vn");
		assertThat(tomatoNearExpiryBatch.getStatus()).isEqualTo(BatchStatus.NEAR_EXPIRY);

		tomatoFlashSale = flashSaleService.createCampaign(
				new FlashSaleService.CreateFlashSaleCommand(
						tomatoNearExpiryBatch.getId(),
						"Flash Sale Cà chua bi",
						30,
						6,
						2,
						now.minusHours(1),
						now.plusHours(4)),
				1L, "admin@agritrace.vn");
	}

	@Test
	void separatesRegularAndFlashSaleLinesForSameSku() {
		cartService.addItem(userA.getId(), tomatoSku.getId(), SaleType.REGULAR, null, 2);
		CartDtos.CartView view = cartService.addItem(
				userA.getId(), tomatoSku.getId(), SaleType.FLASH_SALE, tomatoFlashSale.getId(), 1);

		List<CartItem> rows = cartItemRepository.findByUserIdOrderByCreatedAtAscIdAsc(userA.getId());
		assertThat(rows).hasSize(2);
		assertThat(rows)
				.extracting(CartItem::getLineKey)
				.containsExactly("SKU:" + tomatoSku.getId(), "FS:" + tomatoFlashSale.getId());

		assertThat(view.items()).hasSize(2);
		assertThat(view.totalItems()).isEqualTo(2);
		assertThat(view.totalQuantity()).isEqualTo(3);
		assertThat(view.selectedCount()).isEqualTo(2);
		assertThat(view.containsFresh()).isTrue();
		assertThat(view.hasExceptions()).isFalse();

		long expectedRegularTotal = 49_000L * 2;
		long expectedFlashPrice = tomatoFlashSale.getSalePriceVnd(); // 34,300
		assertThat(view.subtotalVnd()).isEqualTo(expectedRegularTotal + expectedFlashPrice);
		assertThat(view.totalWeightGrams()).isEqualTo(500 * 3);

		CartDtos.CartLineView regularLine = view.items().stream()
				.filter(l -> l.saleType() == SaleType.REGULAR).findFirst().orElseThrow();
		CartDtos.CartLineView flashLine = view.items().stream()
				.filter(l -> l.saleType() == SaleType.FLASH_SALE).findFirst().orElseThrow();

		assertThat(regularLine.status()).isEqualTo(CartLineStatus.OK);
		assertThat(regularLine.maxSelectableMore()).isEqualTo(8); // 10 available - 2 in cart
		assertThat(flashLine.status()).isEqualTo(CartLineStatus.OK);
		assertThat(flashLine.maxSelectableMore()).isEqualTo(1); // min(6, 2) - 1 in cart
		assertThat(view.maxSelectableMore()).isEqualTo(9);
		assertThat(cartService.countItems(userA.getId())).isEqualTo(3);
	}

	@Test
	void flagsOutOfStockFlashSaleEndedAndPriceChangedLinesAndExcludesFromSubtotal() {
		// 1) Valid standard rice line (stays OK and contributes to subtotal & weight)
		cartService.addItem(userA.getId(), riceSku.getId(), SaleType.REGULAR, null, 1);

		// 2) Fresh tomato regular line -> we'll change its price after adding
		cartService.addItem(userA.getId(), tomatoSku.getId(), SaleType.REGULAR, null, 1);

		// 3) Flash sale tomato line -> we'll backdate batch expiry to yesterday WITHOUT changing persisted status
		cartService.addItem(userA.getId(), tomatoSku.getId(), SaleType.FLASH_SALE, tomatoFlashSale.getId(), 1);

		// 4) Out-of-stock SKU: add another SKU with stock 2, then deplete its batch
		ProductSku cucumberSku = catalogService.saveSku(
				new CatalogService.SkuCommand(null, freshProduct.getId(), "DTL-500G", "500g", "túi", 25_000L, null, 500, true),
				1L, "admin@agritrace.vn");
		ProductBatch cucumberBatch = inventoryService.createBatch(
				new InventoryService.CreateBatchCommand(
						"AT-CUC-SAFE", farm.getId(), cucumberSku.getId(),
						today.minusDays(1), today.plusDays(10), 2, null, null),
				1L, "admin@agritrace.vn");
		cartService.addItem(userA.getId(), cucumberSku.getId(), SaleType.REGULAR, null, 1);

		// Trigger all 3 exceptions simultaneously:
		// - Price change on tomatoSku: 49,000 -> 59,000
		tomatoSku.setPriceVnd(59_000L);
		productSkuRepository.save(tomatoSku);

		// - Dynamic batch expiry on Flash Sale batch (persisted status remains NEAR_EXPIRY!)
		tomatoNearExpiryBatch.setExpiryDate(today.minusDays(1));
		assertThat(tomatoNearExpiryBatch.getStatus()).isEqualTo(BatchStatus.NEAR_EXPIRY);
		productBatchRepository.save(tomatoNearExpiryBatch);

		// - Out of stock on cucumberBatch
		cucumberBatch.setOnHandQty(0);
		cucumberBatch.setStatus(BatchStatus.SOLD_OUT);
		productBatchRepository.save(cucumberBatch);

		CartDtos.CartView diagnosed = cartService.getCartView(userA.getId());
		assertThat(diagnosed.hasExceptions()).isTrue();
		assertThat(diagnosed.selectedCount()).isEqualTo(1);
		assertThat(diagnosed.subtotalVnd()).isEqualTo(160_000L);
		assertThat(diagnosed.totalWeightGrams()).isEqualTo(5_000);
		assertThat(diagnosed.containsFresh()).isFalse();

		CartDtos.CartLineView riceLine = findLine(diagnosed, "SKU:" + riceSku.getId());
		CartDtos.CartLineView tomatoRegularLine = findLine(diagnosed, "SKU:" + tomatoSku.getId());
		CartDtos.CartLineView tomatoFlashLine = findLine(diagnosed, "FS:" + tomatoFlashSale.getId());
		CartDtos.CartLineView cucumberLine = findLine(diagnosed, "SKU:" + cucumberSku.getId());

		assertThat(riceLine.status()).isEqualTo(CartLineStatus.OK);
		assertThat(riceLine.selected()).isTrue();

		assertThat(tomatoRegularLine.status()).isEqualTo(CartLineStatus.PRICE_CHANGED);
		assertThat(tomatoRegularLine.selected()).isFalse();
		assertThat(tomatoRegularLine.unitPriceSnapshotVnd()).isEqualTo(49_000L);
		assertThat(tomatoRegularLine.liveUnitPriceVnd()).isEqualTo(59_000L);

		assertThat(tomatoFlashLine.status()).isEqualTo(CartLineStatus.FLASH_SALE_ENDED);
		assertThat(tomatoFlashLine.selected()).isFalse();

		assertThat(cucumberLine.status()).isEqualTo(CartLineStatus.OUT_OF_STOCK);
		assertThat(cucumberLine.selected()).isFalse();

		// Persisted auto-unselect in DB
		assertThat(cartItemRepository.findById(tomatoRegularLine.id()).orElseThrow().isSelected()).isFalse();
		assertThat(cartItemRepository.findById(tomatoFlashLine.id()).orElseThrow().isSelected()).isFalse();
		assertThat(cartItemRepository.findById(cucumberLine.id()).orElseThrow().isSelected()).isFalse();

		// Manual re-select on unacknowledged PRICE_CHANGED line is rejected
		assertThatThrownBy(() -> cartService.toggleSelected(userA.getId(), tomatoRegularLine.id(), true))
				.isInstanceOf(BusinessException.class)
				.extracting(e -> ((BusinessException) e).getStatus())
				.isEqualTo(HttpStatus.BAD_REQUEST);

		// Acknowledge price change restores eligibility and includes line in subtotal/weight/fresh flag
		CartDtos.CartView afterAck = cartService.acknowledgePriceChange(userA.getId(), tomatoRegularLine.id());
		CartDtos.CartLineView ackedLine = findLine(afterAck, "SKU:" + tomatoSku.getId());
		assertThat(ackedLine.status()).isEqualTo(CartLineStatus.OK);
		assertThat(ackedLine.selected()).isTrue();
		assertThat(ackedLine.priceChangeAcknowledged()).isTrue();
		assertThat(ackedLine.unitPriceSnapshotVnd()).isEqualTo(59_000L);
		assertThat(afterAck.subtotalVnd()).isEqualTo(160_000L + 59_000L);
		assertThat(afterAck.totalWeightGrams()).isEqualTo(5_500);
		assertThat(afterAck.containsFresh()).isTrue();
	}

	@Test
	void mergeGuestCartClampsQuotaFlagsPriceChangeAndIgnoresNonPositiveQty() {
		List<CartDtos.GuestCartItem> guestPayload = Arrays.asList(
				null,
				new CartDtos.GuestCartItem(null, SaleType.REGULAR, null, 2, 49_000L),
				new CartDtos.GuestCartItem(tomatoSku.getId(), SaleType.REGULAR, null, 0, 49_000L),
				new CartDtos.GuestCartItem(tomatoSku.getId(), SaleType.REGULAR, null, -3, 49_000L),
				new CartDtos.GuestCartItem(999_999L, SaleType.REGULAR, null, 2, 10_000L),
				new CartDtos.GuestCartItem(inactiveSku.getId(), SaleType.REGULAR, null, 1, 90_000L),
				// Valid Flash Sale with excessive qty (99 > maxQtyPerUser=2)
				new CartDtos.GuestCartItem(
						tomatoSku.getId(), SaleType.FLASH_SALE, tomatoFlashSale.getId(), 99, tomatoFlashSale.getSalePriceVnd()),
				// Duplicate Flash Sale row in same payload should not throw unique constraint violation
				new CartDtos.GuestCartItem(
						tomatoSku.getId(), SaleType.FLASH_SALE, tomatoFlashSale.getId(), 5, tomatoFlashSale.getSalePriceVnd()),
				// Valid Regular SKU with stale price snapshot (10_000 vs live 49_000)
				new CartDtos.GuestCartItem(tomatoSku.getId(), SaleType.REGULAR, null, 1, 10_000L)
		);

		CartDtos.CartView merged = cartService.mergeGuestCart(userA.getId(), guestPayload);
		assertThat(merged.items()).hasSize(2);

		CartDtos.CartLineView flashLine = findLine(merged, "FS:" + tomatoFlashSale.getId());
		assertThat(flashLine.quantity()).isEqualTo(2);
		assertThat(flashLine.status()).isEqualTo(CartLineStatus.OK);
		assertThat(flashLine.selected()).isTrue();

		CartDtos.CartLineView regularLine = findLine(merged, "SKU:" + tomatoSku.getId());
		assertThat(regularLine.quantity()).isEqualTo(1);
		assertThat(regularLine.status()).isEqualTo(CartLineStatus.PRICE_CHANGED);
		assertThat(regularLine.selected()).isFalse();
		assertThat(regularLine.unitPriceSnapshotVnd()).isEqualTo(10_000L);
		assertThat(regularLine.liveUnitPriceVnd()).isEqualTo(49_000L);

		// Only valid selected Flash Sale line contributes to subtotal and weight
		assertThat(merged.subtotalVnd()).isEqualTo(tomatoFlashSale.getSalePriceVnd() * 2L);
		assertThat(merged.totalWeightGrams()).isEqualTo(500 * 2);
		assertThat(merged.hasExceptions()).isTrue();
	}

	@Test
	void flagsQuotaExceededWhenAvailableShrinksBelowCartQuantity() {
		cartService.addItem(userA.getId(), tomatoSku.getId(), SaleType.REGULAR, null, 5);

		tomatoSafeBatch.setOnHandQty(3);
		productBatchRepository.save(tomatoSafeBatch);

		CartDtos.CartView view = cartService.getCartView(userA.getId());
		CartDtos.CartLineView line = findLine(view, "SKU:" + tomatoSku.getId());
		assertThat(line.status()).isEqualTo(CartLineStatus.QUOTA_EXCEEDED);
		assertThat(line.selected()).isFalse();
		assertThat(line.availableQty()).isEqualTo(3);
		assertThat(line.maxSelectableQty()).isEqualTo(3);
		assertThat(line.maxSelectableMore()).isEqualTo(0);
		assertThat(view.subtotalVnd()).isEqualTo(0L);
		assertThat(view.totalWeightGrams()).isEqualTo(0);
	}

	@Test
	void preventsCrossUserCartMutationIdor() {
		CartDtos.CartView viewA = cartService.addItem(userA.getId(), tomatoSku.getId(), SaleType.REGULAR, null, 1);
		Long itemIdA = viewA.items().get(0).id();

		assertThatThrownBy(() -> cartService.updateQuantity(userB.getId(), itemIdA, 2))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> {
					BusinessException be = (BusinessException) ex;
					assertThat(be.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
					assertThat(be.getCode()).isEqualTo("FORBIDDEN");
				});

		assertThatThrownBy(() -> cartService.toggleSelected(userB.getId(), itemIdA, false))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> {
					BusinessException be = (BusinessException) ex;
					assertThat(be.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
					assertThat(be.getCode()).isEqualTo("FORBIDDEN");
				});

		assertThatThrownBy(() -> cartService.acknowledgePriceChange(userB.getId(), itemIdA))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> {
					BusinessException be = (BusinessException) ex;
					assertThat(be.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
					assertThat(be.getCode()).isEqualTo("FORBIDDEN");
				});

		assertThatThrownBy(() -> cartService.removeItem(userB.getId(), itemIdA))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> {
					BusinessException be = (BusinessException) ex;
					assertThat(be.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
					assertThat(be.getCode()).isEqualTo("FORBIDDEN");
				});

		// Verify user A's item was untouched
		CartItem intact = cartItemRepository.findById(itemIdA).orElseThrow();
		assertThat(intact.getQuantity()).isEqualTo(1);
		assertThat(intact.isSelected()).isTrue();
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

	private static CartDtos.CartLineView findLine(CartDtos.CartView view, String lineKey) {
		return view.items().stream()
				.filter(l -> lineKey.equals(l.lineKey()))
				.findFirst()
				.orElseThrow(() -> new AssertionError("Missing lineKey: " + lineKey));
	}
}
