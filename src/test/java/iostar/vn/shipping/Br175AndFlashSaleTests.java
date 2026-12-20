package iostar.vn.shipping;

import iostar.vn.catalog.CatalogService;
import iostar.vn.catalog.Category;
import iostar.vn.catalog.DeliveryGroup;
import iostar.vn.catalog.Product;
import iostar.vn.catalog.ProductSku;
import iostar.vn.catalog.ProductStatus;
import iostar.vn.common.BusinessException;
import iostar.vn.config.TimeConfig;
import iostar.vn.farm.Farm;
import iostar.vn.farm.FarmService;
import iostar.vn.flashsale.FlashSaleCampaign;
import iostar.vn.flashsale.FlashSaleCampaignRepository;
import iostar.vn.flashsale.FlashSaleService;
import iostar.vn.inventory.Br175Evaluator;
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
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class Br175AndFlashSaleTests {

	@Autowired
	private SystemSettingsService systemSettingsService;

	@Autowired
	private Br175Evaluator br175Evaluator;

	@Autowired
	private ShippingService shippingService;

	@Autowired
	private ShippingGateway shippingGateway;

	@Autowired
	private CatalogService catalogService;

	@Autowired
	private FarmService farmService;

	@Autowired
	private InventoryService inventoryService;

	@Autowired
	private FlashSaleService flashSaleService;

	@Autowired
	private FlashSaleCampaignRepository flashSaleCampaignRepository;

	@Autowired
	private ProductBatchRepository productBatchRepository;

	@Autowired
	private Clock clock;

	private LocalDate today;
	private Farm farm;
	private Product freshProduct;
	private ProductSku roundingSku;
	private ProductSku standardPriceSku;

	@BeforeEach
	void setUp() {
		systemSettingsService.ensureDefaults();
		today = LocalDate.now(clock);

		Category category = catalogService.saveCategory(
				new CatalogService.CategoryCommand(null, "Rau củ tươi", null, null, null, 1, true),
				1L, "admin@agritrace.vn");

		freshProduct = catalogService.saveProductWithImages(
				new CatalogService.ProductCommand(
						null, category.getId(), "Cải bó xôi hữu cơ", null, "Tươi ngon", "Mô tả",
						"Đà Lạt", "Nông trại Xanh", null,
						DeliveryGroup.FRESH, ProductStatus.ACTIVE, true),
				List.of(), 1L, "admin@agritrace.vn");

		roundingSku = catalogService.saveSku(
				new CatalogService.SkuCommand(null, freshProduct.getId(), "CBX-HALF", "250g", "túi", 10_001L, null, 250, true),
				1L, "admin@agritrace.vn");

		standardPriceSku = catalogService.saveSku(
				new CatalogService.SkuCommand(null, freshProduct.getId(), "CBX-500G", "500g", "túi", 45_000L, null, 500, true),
				1L, "admin@agritrace.vn");

		farm = farmService.saveFarm(
				new FarmService.FarmCommand(
						null, "NT-XANH", "Nông trại Xanh", "Lâm Đồng", "Đà Lạt",
						"Khu A", null, null, null, null, true),
				1L, "admin@agritrace.vn");
	}

	@Test
	void br175StrictBoundaryFreshAndStandard() {
		LocalDate expiryDate = LocalDate.of(2026, 12, 20);
		LocalDateTime expiryBoundary = expiryDate.atTime(23, 59, 59);

		// FRESH buffer = +240m (4 hours) => exact boundary ETA = 19:59:59
		LocalDateTime freshExactEta = expiryBoundary.minusMinutes(240);
		assertThat(br175Evaluator.isBatchEligible(expiryDate, DeliveryGroup.FRESH, freshExactEta.minusSeconds(1)))
				.isTrue();
		assertThat(br175Evaluator.isBatchEligible(expiryDate, DeliveryGroup.FRESH, freshExactEta))
				.isFalse();
		assertThat(br175Evaluator.isBatchEligible(expiryDate, DeliveryGroup.FRESH, freshExactEta.plusSeconds(1)))
				.isFalse();

		// STANDARD buffer = +1440m (24 hours) => exact boundary ETA = 2026-12-19T23:59:59
		LocalDateTime stdExactEta = expiryBoundary.minusMinutes(1440);
		assertThat(br175Evaluator.isBatchEligible(expiryDate, DeliveryGroup.STANDARD, stdExactEta.minusSeconds(1)))
				.isTrue();
		assertThat(br175Evaluator.isBatchEligible(expiryDate, DeliveryGroup.STANDARD, stdExactEta))
				.isFalse();
		assertThat(br175Evaluator.isBatchEligible(expiryDate, DeliveryGroup.STANDARD, stdExactEta.plusSeconds(1)))
				.isFalse();

		// STANDARD_GHN ETA always uses 23:59:00 of ghnExpectedDate
		LocalDate ghnDate = LocalDate.of(2026, 12, 19);
		LocalDateTime ghnEta = br175Evaluator.calculateExpectedDelivery(
				DeliveryMode.STANDARD_GHN, ghnDate, LocalDateTime.of(2026, 12, 17, 9, 0));
		assertThat(ghnEta).isEqualTo(ghnDate.atTime(23, 59, 0));
		assertThat(br175Evaluator.isBatchEligible(expiryDate, DeliveryGroup.STANDARD, ghnEta)).isTrue();
	}

	@Test
	void freshSameDayAfter18CutoffRollsToNextDay10Am() {
		LocalDateTime beforeCutoff = LocalDateTime.of(2026, 12, 20, 17, 59, 0);
		LocalDateTime atCutoff = LocalDateTime.of(2026, 12, 20, 18, 0, 0);
		LocalDateTime afterCutoff = LocalDateTime.of(2026, 12, 20, 18, 1, 0);

		assertThat(br175Evaluator.calculateExpectedDelivery(DeliveryMode.FRESH_SAME_DAY, null, beforeCutoff))
				.isEqualTo(LocalDateTime.of(2026, 12, 20, 19, 59, 0));

		assertThat(br175Evaluator.calculateExpectedDelivery(DeliveryMode.FRESH_SAME_DAY, null, atCutoff))
				.isEqualTo(LocalDateTime.of(2026, 12, 20, 20, 0, 0));

		assertThat(br175Evaluator.calculateExpectedDelivery(DeliveryMode.FRESH_SAME_DAY, null, afterCutoff))
				.isEqualTo(LocalDateTime.of(2026, 12, 21, 10, 0, 0));

		assertThat(br175Evaluator.calculateExpectedDelivery(DeliveryMode.WAREHOUSE_PICKUP, null, afterCutoff))
				.isEqualTo(afterCutoff);

		// Fixed clock check using Asia/Ho_Chi_Minh (UTC+7)
		Clock fixedAfter = Clock.fixed(
				afterCutoff.atZone(TimeConfig.APP_ZONE).toInstant(),
				TimeConfig.APP_ZONE);
		ShippingService fixedShippingService = new ShippingService(
				shippingGateway, systemSettingsService, br175Evaluator, fixedAfter);
		ShippingQuote afterQuote = fixedShippingService.quote(
				1442, "20101", 1000, 150_000L, true, DeliveryMode.FRESH_SAME_DAY);
		assertThat(afterQuote.expectedDeliveryUtc7()).isEqualTo(LocalDateTime.of(2026, 12, 21, 10, 0, 0));

		Clock fixedBefore = Clock.fixed(
				beforeCutoff.atZone(TimeConfig.APP_ZONE).toInstant(),
				TimeConfig.APP_ZONE);
		ShippingService beforeShippingService = new ShippingService(
				shippingGateway, systemSettingsService, br175Evaluator, fixedBefore);
		ShippingQuote beforeQuote = beforeShippingService.quote(
				1442, "20101", 1000, 150_000L, true, DeliveryMode.FRESH_SAME_DAY);
		assertThat(beforeQuote.expectedDeliveryUtc7()).isEqualTo(LocalDateTime.of(2026, 12, 20, 19, 59, 0));
	}

	@Test
	void shippingServiceBlocksFreshOutsideInnerHcmUnlessWarehousePickupAndAppliesFreeShipAt399k() {
		assertThat(shippingService.listProvinces()).hasSizeGreaterThanOrEqualTo(7);
		List<LocationOption> hcmDistricts = shippingService.listDistricts(202);
		assertThat(hcmDistricts).hasSize(29); // 24 inner + 5 outer
		assertThat(shippingService.listWards(1442)).isNotEmpty();

		int innerHcm = 1442; // Quận 1
		int outerHcm = 1533; // Huyện Bình Chánh (outer HCM)
		int lamDong = 1550; // South & Central Highlands
		int haNoi = 1482; // Central & North

		assertThat(shippingService.isFreshAllowedDistrict(innerHcm)).isTrue();
		assertThat(shippingService.isFreshAllowedDistrict(outerHcm)).isFalse();

		// Outer HCM blocks FRESH_SAME_DAY
		assertThatThrownBy(() -> shippingService.quote(
				outerHcm, "90101", 1000, 500_000L, true, DeliveryMode.FRESH_SAME_DAY))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

		// Outer HCM blocks STANDARD_GHN for fresh items
		assertThatThrownBy(() -> shippingService.quote(
				outerHcm, "90101", 1000, 500_000L, true, DeliveryMode.STANDARD_GHN))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

		// WAREHOUSE_PICKUP always allowed, fee 0
		ShippingQuote pickup = shippingService.quote(
				outerHcm, "90101", 2000, 100_000L, true, DeliveryMode.WAREHOUSE_PICKUP);
		assertThat(pickup.feeVnd()).isZero();
		assertThat(pickup.mode()).isEqualTo(DeliveryMode.WAREHOUSE_PICKUP);

		// Inner HCM FRESH_SAME_DAY free ship boundary at 399_000
		ShippingQuote belowThreshold = shippingService.quote(
				innerHcm, "20101", 1000, 398_999L, true, DeliveryMode.FRESH_SAME_DAY);
		assertThat(belowThreshold.feeVnd()).isEqualTo(25_000L);
		assertThat(belowThreshold.freeShipApplied()).isFalse();

		ShippingQuote atThreshold = shippingService.quote(
				innerHcm, "20101", 1000, 399_000L, true, DeliveryMode.FRESH_SAME_DAY);
		assertThat(atThreshold.feeVnd()).isZero();
		assertThat(atThreshold.freeShipApplied()).isTrue();

		// STANDARD_GHN tariff matrix: 22k / 28k / 32k / 42k + 5k per started kg over 3000g
		ShippingQuote innerStd = shippingService.quote(
				innerHcm, "20101", 3000, 100_000L, false, DeliveryMode.STANDARD_GHN);
		assertThat(innerStd.feeVnd()).isEqualTo(22_000L);
		assertThat(innerStd.ghnExpectedDate()).isEqualTo(today.plusDays(1));
		assertThat(innerStd.expectedDeliveryUtc7()).isEqualTo(today.plusDays(1).atTime(23, 59, 0));

		ShippingQuote outerStd = shippingService.quote(
				outerHcm, "90101", 3000, 100_000L, false, DeliveryMode.STANDARD_GHN);
		assertThat(outerStd.feeVnd()).isEqualTo(28_000L);
		assertThat(outerStd.ghnExpectedDate()).isEqualTo(today.plusDays(1));

		ShippingQuote highlandsStd = shippingService.quote(
				lamDong, "420101", 3000, 100_000L, false, DeliveryMode.STANDARD_GHN);
		assertThat(highlandsStd.feeVnd()).isEqualTo(32_000L);
		assertThat(highlandsStd.ghnExpectedDate()).isEqualTo(today.plusDays(2));

		ShippingQuote northStd = shippingService.quote(
				haNoi, "10101", 3000, 100_000L, false, DeliveryMode.STANDARD_GHN);
		assertThat(northStd.feeVnd()).isEqualTo(42_000L);
		assertThat(northStd.ghnExpectedDate()).isEqualTo(today.plusDays(3));

		// Weight surcharge checks over 3kg
		assertThat(shippingService.quote(innerHcm, "20101", 3001, 100_000L, false, DeliveryMode.STANDARD_GHN).feeVnd())
				.isEqualTo(27_000L);
		assertThat(shippingService.quote(innerHcm, "20101", 4000, 100_000L, false, DeliveryMode.STANDARD_GHN).feeVnd())
				.isEqualTo(27_000L);
		assertThat(shippingService.quote(innerHcm, "20101", 4001, 100_000L, false, DeliveryMode.STANDARD_GHN).feeVnd())
				.isEqualTo(32_000L);
	}

	@Test
	void flashSaleRejectsSafeBatchAndDuplicateActiveCampaignAndComputesSaleAvailable() {
		// SAFE batch (FRESH threshold = 2 days => expiry +5 days is SAFE)
		ProductBatch safeBatch = inventoryService.createBatch(
				new InventoryService.CreateBatchCommand(
						"LO-SAFE-01", farm.getId(), roundingSku.getId(),
						today.minusDays(1), today.plusDays(5), 20, null, "An toàn"),
				1L, "admin@agritrace.vn");

		LocalDateTime now = LocalDateTime.now(clock);
		assertThatThrownBy(() -> flashSaleService.createCampaign(
				new FlashSaleService.CreateFlashSaleCommand(
						safeBatch.getId(), "Sale lỗi", 30, 10, 2, now.minusMinutes(10), now.plusHours(2)),
				1L, "admin@agritrace.vn"))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

		// NEAR_EXPIRY batch (expiry +1 day <= FRESH threshold 2)
		ProductBatch nearExpiry1 = inventoryService.createBatch(
				new InventoryService.CreateBatchCommand(
						"LO-NEAR-01", farm.getId(), roundingSku.getId(),
						today.minusDays(2), today.plusDays(1), 20, null, "Cận hạn 1"),
				1L, "admin@agritrace.vn");

		// HALF_UP check: 10_001 * (1 - 50/100) = 5000.5 -> HALF_UP = 5001 (HALF_EVEN would be 5000)
		FlashSaleCampaign campaign1 = flashSaleService.createCampaign(
				new FlashSaleService.CreateFlashSaleCommand(
						nearExpiry1.getId(), "Giải cứu rau tươi 50%", 50, 15, 3,
						now.minusMinutes(10), now.plusHours(3)),
				1L, "admin@agritrace.vn");

		assertThat(campaign1.getSalePriceVnd()).isEqualTo(5_001L);
		assertThat(campaign1.isActive()).isTrue();

		// Does NOT pre-reserve batch.R
		ProductBatch reloadedNear1 = productBatchRepository.findById(nearExpiry1.getId()).orElseThrow();
		assertThat(reloadedNear1.getReservedQty()).isZero();
		assertThat(reloadedNear1.getFreeQty()).isEqualTo(20);

		// Duplicate active campaign on same batch rejected
		assertThatThrownBy(() -> flashSaleService.createCampaign(
				new FlashSaleService.CreateFlashSaleCommand(
						nearExpiry1.getId(), "Trùng lặp", 40, 5, 1,
						now.minusMinutes(5), now.plusHours(2)),
				1L, "admin@agritrace.vn"))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.CONFLICT));

		// D5 1-Click Template uses D5_TEMPLATE_* settings (16:00-20:00, 30%, maxQtyPerUser=2)
		ProductBatch nearExpiry2 = inventoryService.createBatch(
				new InventoryService.CreateBatchCommand(
						"LO-NEAR-02", farm.getId(), standardPriceSku.getId(),
						today.minusDays(2), today.plusDays(1), 12, null, "Cận hạn 2"),
				1L, "admin@agritrace.vn");

		FlashSaleCampaign d5Campaign = flashSaleService.createFromD5Template(
				nearExpiry2.getId(), 1L, "admin@agritrace.vn");
		assertThat(d5Campaign.getDiscountPercent()).isEqualTo(30);
		assertThat(d5Campaign.getSalePriceVnd()).isEqualTo(31_500L);
		assertThat(d5Campaign.getMaxQtyPerUser()).isEqualTo(2);
		assertThat(d5Campaign.getStartAt()).isEqualTo(today.atTime(LocalTime.of(16, 0)));
		assertThat(d5Campaign.getEndAt()).isEqualTo(today.atTime(LocalTime.of(20, 0)));
		assertThat(d5Campaign.getQuotaQty()).isEqualTo(12);
		assertThat(productBatchRepository.findById(nearExpiry2.getId()).orElseThrow().getReservedQty()).isZero();

		// Repository pessimistic lock query orders by id ASC
		List<FlashSaleCampaign> locked = flashSaleCampaignRepository
				.findByIdInForUpdateOrderByIdAsc(List.of(d5Campaign.getId(), campaign1.getId()));
		assertThat(locked).extracting(FlashSaleCampaign::getId)
				.containsExactly(campaign1.getId(), d5Campaign.getId());

		// Toggle inactive then allow new active campaign on same batch; block reactivating duplicate
		flashSaleService.toggleActive(campaign1.getId(), false, 1L, "admin@agritrace.vn");
		FlashSaleCampaign replacement = flashSaleService.createCampaign(
				new FlashSaleService.CreateFlashSaleCommand(
						nearExpiry1.getId(), "Chiến dịch thay thế", 30, 10, 2,
						now.minusMinutes(5), now.plusHours(2)),
				1L, "admin@agritrace.vn");
		assertThat(replacement.isActive()).isTrue();
		assertThatThrownBy(() -> flashSaleService.toggleActive(campaign1.getId(), true, 1L, "admin@agritrace.vn"))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.CONFLICT));

		// getSaleAvailable = max(0, min(batch.F, quota - reserved - sold))
		ProductBatch sampleBatch = ProductBatch.builder().onHandQty(15).reservedQty(5).build(); // F = 10
		FlashSaleCampaign cappedByBatch = FlashSaleCampaign.builder()
				.active(true).quotaQty(15).reservedQty(2).soldQty(1).build(); // rem = 12
		assertThat(flashSaleService.getSaleAvailable(cappedByBatch, sampleBatch)).isEqualTo(10);

		FlashSaleCampaign cappedByQuota = FlashSaleCampaign.builder()
				.active(true).quotaQty(10).reservedQty(3).soldQty(4).build(); // rem = 3
		assertThat(flashSaleService.getSaleAvailable(cappedByQuota, sampleBatch)).isEqualTo(3);

		FlashSaleCampaign exhausted = FlashSaleCampaign.builder()
				.active(true).quotaQty(10).reservedQty(6).soldQty(5).build(); // rem = -1
		assertThat(flashSaleService.getSaleAvailable(exhausted, sampleBatch)).isZero();

		// Storefront / product queries include replacement (active + in window) and exclude campaign1 (inactive)
		assertThat(flashSaleService.findActiveCampaignsForStorefront())
				.extracting(FlashSaleCampaign::getId)
				.contains(replacement.getId())
				.doesNotContain(campaign1.getId());
		assertThat(flashSaleService.findActiveCampaignsForProduct(freshProduct.getId()))
				.extracting(FlashSaleCampaign::getId)
				.contains(replacement.getId())
				.doesNotContain(campaign1.getId());
	}
}
