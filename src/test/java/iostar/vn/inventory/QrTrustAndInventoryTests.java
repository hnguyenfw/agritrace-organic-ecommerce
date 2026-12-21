package iostar.vn.inventory;

import iostar.vn.catalog.CatalogService;
import iostar.vn.catalog.Category;
import iostar.vn.catalog.DeliveryGroup;
import iostar.vn.catalog.Product;
import iostar.vn.catalog.ProductSku;
import iostar.vn.catalog.ProductStatus;
import iostar.vn.common.BusinessException;
import iostar.vn.farm.CertificationScopeType;
import iostar.vn.farm.CertificationType;
import iostar.vn.farm.Farm;
import iostar.vn.farm.FarmCertification;
import iostar.vn.farm.FarmService;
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
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class QrTrustAndInventoryTests {

	@Autowired
	private SystemSettingsService systemSettingsService;

	@Autowired
	private CatalogService catalogService;

	@Autowired
	private FarmService farmService;

	@Autowired
	private InventoryService inventoryService;

	@Autowired
	private BatchStatusResolver batchStatusResolver;

	@Autowired
	private QrCodeService qrCodeService;

	@Autowired
	private ProductBatchRepository productBatchRepository;

	@Autowired
	private CultivationLogRepository cultivationLogRepository;

	@Autowired
	private Clock clock;

	private LocalDate today;
	private Category tomatoCategory;
	private Category leafyCategory;
	private Product tomato;
	private Product morningGlory;
	private Product dryRice;
	private ProductSku tomatoSku;
	private ProductSku dryRiceSku;
	private Farm farmA;
	private Farm farmB;

	@BeforeEach
	void setUp() {
		systemSettingsService.ensureDefaults();
		today = LocalDate.now(clock);

		tomatoCategory = catalogService.saveCategory(
				new CatalogService.CategoryCommand(null, "Quả hữu cơ", null, null, null, 1, true),
				1L, "admin@agritrace.vn");
		leafyCategory = catalogService.saveCategory(
				new CatalogService.CategoryCommand(null, "Rau ăn lá", null, null, null, 2, true),
				1L, "admin@agritrace.vn");
		Category grainCategory = catalogService.saveCategory(
				new CatalogService.CategoryCommand(null, "Gạo đặc sản", null, null, null, 3, true),
				1L, "admin@agritrace.vn");

		tomato = catalogService.saveProductWithImages(
				new CatalogService.ProductCommand(
						null, tomatoCategory.getId(), "Cà chua hữu cơ Đà Lạt", null, "Ngọt thanh", "Mô tả",
						"Đà Lạt", "Nông trại Đồi Xanh", null,
						DeliveryGroup.FRESH, ProductStatus.ACTIVE, true),
				List.of(), 1L, "admin@agritrace.vn");
		tomatoSku = catalogService.saveSku(
				new CatalogService.SkuCommand(null, tomato.getId(), "CC-500G", "500g", "hộp", 45000L, null, 500, true),
				1L, "admin@agritrace.vn");

		morningGlory = catalogService.saveProductWithImages(
				new CatalogService.ProductCommand(
						null, leafyCategory.getId(), "Rau muống hữu cơ", null, "Tươi giòn", "Mô tả",
						"Củ Chi", "Nông trại Đồi Xanh", null,
						DeliveryGroup.FRESH, ProductStatus.ACTIVE, false),
				List.of(), 1L, "admin@agritrace.vn");

		dryRice = catalogService.saveProductWithImages(
				new CatalogService.ProductCommand(
						null, grainCategory.getId(), "Gạo ST25", null, "Thơm dẻo", "Mô tả",
						"Sóc Trăng", "Nông trại Miền Tây", null,
						DeliveryGroup.STANDARD, ProductStatus.ACTIVE, false),
				List.of(), 1L, "admin@agritrace.vn");
		dryRiceSku = catalogService.saveSku(
				new CatalogService.SkuCommand(null, dryRice.getId(), "ST25-5KG", "5kg", "túi", 185000L, null, 5000, true),
				1L, "admin@agritrace.vn");

		farmA = farmService.saveFarm(
				new FarmService.FarmCommand(
						null, "FARM-DL01", "Nông trại Đồi Xanh", "Lâm Đồng",
						"Xã Xuân Trường, Đà Lạt", "5 ha", "Nguyễn Văn An", "0901234567", "an@doixanh.vn",
						"Chuyên canh rau quả sạch", true),
				1L, "admin@agritrace.vn");
		farmB = farmService.saveFarm(
				new FarmService.FarmCommand(
						null, "FARM-ST02", "Nông trại Miền Tây", "Sóc Trăng",
						"Huyện Mỹ Xuyên, Sóc Trăng", "12 ha", "Trần Thị Bình", "0909876543", "binh@mientay.vn",
						"Vùng trồng lúa ST25", true),
				1L, "admin@agritrace.vn");
	}

	@Test
	void batchStatusResolverBoundaryMathForFreshAndStandard() {
		// FRESH threshold = 2 days
		ProductBatch freshBase = ProductBatch.builder()
				.onHandQty(10)
				.reservedQty(0)
				.status(BatchStatus.SAFE)
				.build();

		freshBase.setExpiryDate(today.plusDays(3));
		assertThat(batchStatusResolver.resolveStatus(freshBase, tomatoSku, tomato, today)).isEqualTo(BatchStatus.SAFE);

		freshBase.setExpiryDate(today.plusDays(2));
		assertThat(batchStatusResolver.resolveStatus(freshBase, tomatoSku, tomato, today)).isEqualTo(BatchStatus.NEAR_EXPIRY);

		freshBase.setExpiryDate(today);
		assertThat(batchStatusResolver.resolveStatus(freshBase, tomatoSku, tomato, today)).isEqualTo(BatchStatus.NEAR_EXPIRY);

		freshBase.setExpiryDate(today.minusDays(1));
		assertThat(batchStatusResolver.resolveStatus(freshBase, tomatoSku, tomato, today)).isEqualTo(BatchStatus.EXPIRED);

		// STANDARD threshold = 7 days
		ProductBatch stdBase = ProductBatch.builder()
				.onHandQty(10)
				.reservedQty(0)
				.status(BatchStatus.SAFE)
				.build();

		stdBase.setExpiryDate(today.plusDays(8));
		assertThat(batchStatusResolver.resolveStatus(stdBase, dryRiceSku, dryRice, today)).isEqualTo(BatchStatus.SAFE);

		stdBase.setExpiryDate(today.plusDays(7));
		assertThat(batchStatusResolver.resolveStatus(stdBase, dryRiceSku, dryRice, today)).isEqualTo(BatchStatus.NEAR_EXPIRY);

		stdBase.setExpiryDate(today);
		assertThat(batchStatusResolver.resolveStatus(stdBase, dryRiceSku, dryRice, today)).isEqualTo(BatchStatus.NEAR_EXPIRY);

		stdBase.setExpiryDate(today.minusDays(1));
		assertThat(batchStatusResolver.resolveStatus(stdBase, dryRiceSku, dryRice, today)).isEqualTo(BatchStatus.EXPIRED);

		// H == 0 -> SOLD_OUT (unless DISPOSED/RECALLED)
		freshBase.setExpiryDate(today.plusDays(5));
		freshBase.setOnHandQty(0);
		assertThat(batchStatusResolver.resolveStatus(freshBase, tomatoSku, tomato, today)).isEqualTo(BatchStatus.SOLD_OUT);

		// DISPOSED and RECALLED are always preserved
		freshBase.setStatus(BatchStatus.DISPOSED);
		freshBase.setOnHandQty(0);
		assertThat(batchStatusResolver.resolveStatus(freshBase, tomatoSku, tomato, today)).isEqualTo(BatchStatus.DISPOSED);

		freshBase.setStatus(BatchStatus.RECALLED);
		freshBase.setOnHandQty(5);
		freshBase.setExpiryDate(today.minusDays(2));
		assertThat(batchStatusResolver.resolveStatus(freshBase, tomatoSku, tomato, today)).isEqualTo(BatchStatus.RECALLED);
	}

	@Test
	void t21QrTrustFiltersCertificationsAndPreservesAppendOnlyLogVersions() {
		LocalDate harvestDate = today.minusDays(1);

		// Valid organic cert scoped to Morning Glory's CATEGORY and PRODUCT (not Tomato!)
		farmService.saveCertification(
				new FarmService.CertificationCommand(
						null, farmA.getId(), CertificationType.ORGANIC, "ORG-CAT-001", "Control Union",
						harvestDate.minusDays(30), harvestDate.plusDays(180),
						CertificationScopeType.CATEGORY, Set.of(leafyCategory.getId()), Set.of(),
						null, "Organic cho rau ăn lá"),
				1L, "admin@agritrace.vn");
		farmService.saveCertification(
				new FarmService.CertificationCommand(
						null, farmA.getId(), CertificationType.ORGANIC, "ORG-PRD-002", "Control Union",
						harvestDate.minusDays(30), harvestDate.plusDays(180),
						CertificationScopeType.PRODUCT, Set.of(), Set.of(morningGlory.getId()),
						null, "Organic cho rau muống"),
				1L, "admin@agritrace.vn");

		// Expired VietGAP cert scoped to Tomato
		farmService.saveCertification(
				new FarmService.CertificationCommand(
						null, farmA.getId(), CertificationType.VIETGAP, "VG-EXP-003", "Trung tâm Kiểm nghiệm",
						harvestDate.minusDays(365), harvestDate.minusDays(2),
						CertificationScopeType.PRODUCT, Set.of(), Set.of(tomato.getId()),
						null, "Đã hết hạn trước ngày thu hoạch"),
				1L, "admin@agritrace.vn");

		// REVOKED ALL_FARM cert
		FarmCertification revokedCert = farmService.saveCertification(
				new FarmService.CertificationCommand(
						null, farmA.getId(), CertificationType.GLOBALGAP, "GG-REV-004", "SGS",
						harvestDate.minusDays(30), harvestDate.plusDays(180),
						CertificationScopeType.ALL_FARM, Set.of(), Set.of(),
						null, "Chứng nhận toàn trại"),
				1L, "admin@agritrace.vn");
		farmService.revokeCertification(revokedCert.getId(), "Thu hồi do đánh giá lại", 1L, "admin@agritrace.vn");

		ProductBatch batch = inventoryService.createBatch(
				new InventoryService.CreateBatchCommand(
						"LO-CC-001", farmA.getId(), tomatoSku.getId(),
						harvestDate, today.plusDays(5), 20, null, "Lô cà chua đầu mùa"),
				1L, "admin@agritrace.vn");

		// Append cultivation log v1 and correct to v2
		CultivationLog v1 = inventoryService.appendCultivationLog(
				new InventoryService.AppendLogCommand(
						batch.getId(), CultivationStage.FERTILIZING, harvestDate.minusDays(10),
						"Bón phân hữu cơ 50kg", null),
				null, 1L, "staff@agritrace.vn");
		assertThat(v1.getVersion()).isEqualTo(1);
		assertThat(v1.getSupersededById()).isNull();

		CultivationLog v2 = inventoryService.correctCultivationLog(
				v1.getId(),
				new InventoryService.AppendLogCommand(
						batch.getId(), CultivationStage.FERTILIZING, harvestDate.minusDays(10),
						"Bón phân hữu cơ 35kg (đã hiệu chỉnh theo phiếu kho)", "Nhập nhầm khối lượng"),
				null, 1L, "manager@agritrace.vn");

		CultivationLog reloadedV1 = cultivationLogRepository.findById(v1.getId()).orElseThrow();
		assertThat(reloadedV1.getDescription()).isEqualTo("Bón phân hữu cơ 50kg");
		assertThat(reloadedV1.getVersion()).isEqualTo(1);
		assertThat(reloadedV1.getSupersededById()).isEqualTo(v2.getId());
		assertThat(v2.getVersion()).isEqualTo(2);
		assertThat(v2.getLogGroupId()).isEqualTo(v1.getLogGroupId());
		assertThat(v2.getSupersededById()).isNull();

		PublicTracePassport passport = inventoryService.getPublicPassport(batch.getQrToken());
		assertThat(passport.validCertifications()).isEmpty();
		assertThat(passport.hasCertifiedProofBadge()).isFalse();
		assertThat(passport.dataSourceLabel()).isEqualTo("Thông tin do AgriTrace ghi nhận");
		assertThat(passport.repurchaseSlug()).isEqualTo(tomato.getSlug());
		assertThat(passport.repurchaseActive()).isTrue();
		assertThat(passport.activeLogs()).extracting(CultivationLog::getId).containsExactly(v2.getId());
		assertThat(passport.logHistoryByGroup().get(v1.getLogGroupId()))
				.extracting(CultivationLog::getId)
				.containsExactly(v1.getId(), v2.getId());
		assertThat(passport.logHistoryByGroup().get(v1.getLogGroupId()).get(0).getDescription())
				.isEqualTo("Bón phân hữu cơ 50kg");

		// Now add a valid ALL_FARM cert for a matching Tomato check
		FarmCertification validAllFarm = farmService.saveCertification(
				new FarmService.CertificationCommand(
						null, farmA.getId(), CertificationType.VIETGAP, "VG-OK-005", "Trung tâm Kiểm nghiệm",
						harvestDate.minusDays(5), harvestDate.plusDays(90),
						CertificationScopeType.ALL_FARM, Set.of(), Set.of(),
						null, "Hợp lệ toàn trại"),
				1L, "admin@agritrace.vn");
		PublicTracePassport updatedPassport = inventoryService.getPublicPassport(batch.getBatchCode());
		assertThat(updatedPassport.validCertifications())
				.extracting(FarmCertification::getId)
				.containsExactly(validAllFarm.getId());
		assertThat(updatedPassport.hasCertifiedProofBadge()).isTrue();
	}

	@Test
	void batchWithIssuedQtyGreaterThanZeroLocksOriginFields() {
		ProductBatch batch = inventoryService.createBatch(
				new InventoryService.CreateBatchCommand(
						"LO-LOCK-01", farmA.getId(), tomatoSku.getId(),
						today.minusDays(1), today.plusDays(5), 10, null, "Ban đầu"),
				1L, "admin@agritrace.vn");

		batch.setIssuedQty(1);
		productBatchRepository.saveAndFlush(batch);

		// Changing farmId -> 400
		assertThatThrownBy(() -> inventoryService.updateBatch(
				batch.getId(),
				new InventoryService.UpdateBatchCommand(farmB.getId(), tomatoSku.getId(),
						batch.getHarvestDate(), batch.getExpiryDate(), "Đổi trại"),
				1L, "admin@agritrace.vn"))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

		// Changing skuId -> 400
		assertThatThrownBy(() -> inventoryService.updateBatch(
				batch.getId(),
				new InventoryService.UpdateBatchCommand(farmA.getId(), dryRiceSku.getId(),
						batch.getHarvestDate(), batch.getExpiryDate(), "Đổi SKU"),
				1L, "admin@agritrace.vn"))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

		// Changing harvestDate -> 400
		assertThatThrownBy(() -> inventoryService.updateBatch(
				batch.getId(),
				new InventoryService.UpdateBatchCommand(farmA.getId(), tomatoSku.getId(),
						batch.getHarvestDate().minusDays(1), batch.getExpiryDate(), "Đổi ngày thu hoạch"),
				1L, "admin@agritrace.vn"))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

		// Changing expiryDate -> 400
		assertThatThrownBy(() -> inventoryService.updateBatch(
				batch.getId(),
				new InventoryService.UpdateBatchCommand(farmA.getId(), tomatoSku.getId(),
						batch.getHarvestDate(), batch.getExpiryDate().plusDays(1), "Đổi HSD"),
				1L, "admin@agritrace.vn"))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

		// Updating only note is allowed
		ProductBatch updated = inventoryService.updateBatch(
				batch.getId(),
				new InventoryService.UpdateBatchCommand(farmA.getId(), tomatoSku.getId(),
						batch.getHarvestDate(), batch.getExpiryDate(), "Cập nhật ghi chú"),
				1L, "admin@agritrace.vn");
		assertThat(updated.getNote()).isEqualTo("Cập nhật ghi chú");
	}

	@Test
	void t24StockAdjustmentsRespectFreeStockAndDisposeExpiredBatch() {
		ProductBatch batchA = inventoryService.createBatch(
				new InventoryService.CreateBatchCommand(
						"LO-ADJ-A", farmA.getId(), tomatoSku.getId(),
						today.minusDays(1), today.plusDays(6), 12, null, "Lô A"),
				1L, "admin@agritrace.vn");
		batchA.setReservedQty(2);
		productBatchRepository.saveAndFlush(batchA);
		// H=12, R=2, F=10

		// DAMAGED -11 exceeds F=10 -> rejected
		assertThatThrownBy(() -> inventoryService.adjustStock(
				new InventoryService.StockAdjustCommand(
						batchA.getId(), AdjustmentReason.DAMAGED, -11, "Hư hỏng vượt F", null),
				1L, "admin@agritrace.vn"))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

		// DAMAGED positive delta -> rejected
		assertThatThrownBy(() -> inventoryService.adjustStock(
				new InventoryService.StockAdjustCommand(
						batchA.getId(), AdjustmentReason.DAMAGED, 2, "Số dương không hợp lệ", null),
				1L, "admin@agritrace.vn"))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

		// DAMAGED -1 -> H=11, F=9
		InventoryAdjustment dmg = inventoryService.adjustStock(
				new InventoryService.StockAdjustCommand(
						batchA.getId(), AdjustmentReason.DAMAGED, -1, "Dập 1 hộp khi kiểm tra", null),
				1L, "admin@agritrace.vn");
		assertThat(dmg.getBeforeOnHandQty()).isEqualTo(12);
		assertThat(dmg.getAfterOnHandQty()).isEqualTo(11);
		assertThat(dmg.getVoucherCode()).isNotBlank();
		ProductBatch afterDmg = productBatchRepository.findById(batchA.getId()).orElseThrow();
		assertThat(afterDmg.getOnHandQty()).isEqualTo(11);
		assertThat(afterDmg.getFreeQty()).isEqualTo(9);

		// STOCKTAKE_ADJUST +3 -> H=14, F=12
		InventoryAdjustment stocktake = inventoryService.adjustStock(
				new InventoryService.StockAdjustCommand(
						batchA.getId(), AdjustmentReason.STOCKTAKE_ADJUST, 3, "Kiểm kê thừa 3 hộp", null),
				1L, "admin@agritrace.vn");
		assertThat(stocktake.getBeforeOnHandQty()).isEqualTo(11);
		assertThat(stocktake.getAfterOnHandQty()).isEqualTo(14);
		assertThat(inventoryService.getRegularAvailableBySku(tomatoSku.getId())).isEqualTo(12);

		// Expired batch B (H=5, R=0) with EXPIRED_DISPOSED -5 -> H=0, status=DISPOSED
		ProductBatch batchB = inventoryService.createBatch(
				new InventoryService.CreateBatchCommand(
						"LO-EXP-B", farmA.getId(), tomatoSku.getId(),
						today.minusDays(10), today.minusDays(1), 5, null, "Lô hết hạn"),
				1L, "admin@agritrace.vn");
		assertThat(batchB.getStatus()).isEqualTo(BatchStatus.EXPIRED);

		// Reject EXPIRED_DISPOSED on SAFE batch A
		assertThatThrownBy(() -> inventoryService.adjustStock(
				new InventoryService.StockAdjustCommand(
						batchA.getId(), AdjustmentReason.EXPIRED_DISPOSED, -12, "Không phải lô hết hạn", null),
				1L, "admin@agritrace.vn"))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

		// Reject EXPIRED_DISPOSED if R > 0
		batchB.setReservedQty(1);
		productBatchRepository.saveAndFlush(batchB);
		assertThatThrownBy(() -> inventoryService.adjustStock(
				new InventoryService.StockAdjustCommand(
						batchB.getId(), AdjustmentReason.EXPIRED_DISPOSED, -4, "Còn đang giữ chỗ", null),
				1L, "admin@agritrace.vn"))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> assertThat(((BusinessException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

		// Release R=0 and dispose full remaining stock
		batchB.setReservedQty(0);
		productBatchRepository.saveAndFlush(batchB);
		InventoryAdjustment disposed = inventoryService.adjustStock(
				new InventoryService.StockAdjustCommand(
						batchB.getId(), AdjustmentReason.EXPIRED_DISPOSED, -5, "Tiêu hủy lô hết hạn", null),
				1L, "admin@agritrace.vn");
		assertThat(disposed.getAfterOnHandQty()).isZero();
		ProductBatch afterDispose = productBatchRepository.findById(batchB.getId()).orElseThrow();
		assertThat(afterDispose.getOnHandQty()).isZero();
		assertThat(afterDispose.getStatus()).isEqualTo(BatchStatus.DISPOSED);
		assertThat(afterDispose.getDisposedAt()).isNotNull();

		// Pessimistic lock query returns ordered by id ASC
		List<ProductBatch> locked = productBatchRepository.findByIdInForUpdateOrderByIdAsc(
				List.of(batchB.getId(), batchA.getId()));
		assertThat(locked).extracting(ProductBatch::getId).containsExactly(batchA.getId(), batchB.getId());
	}

	@Test
	void backdatedLogCorrectionStaysOrderedByVersionAndRejectsDoubleCorrection() {
		LocalDate harvestDate = today.minusDays(1);
		ProductBatch batch = inventoryService.createBatch(
				new InventoryService.CreateBatchCommand(
						"LO-VER-001", farmA.getId(), tomatoSku.getId(),
						harvestDate, today.plusDays(5), 10, null, "Lô kiểm tra version"),
				1L, "admin@agritrace.vn");

		CultivationLog v1 = inventoryService.appendCultivationLog(
				new InventoryService.AppendLogCommand(
						batch.getId(), CultivationStage.WATERING, harvestDate.minusDays(2),
						"Tưới nhỏ giọt (nhầm ngày)", null),
				null, 1L, "staff@agritrace.vn");

		// Backdated v2 (earlier activityDate than v1)
		CultivationLog v2 = inventoryService.correctCultivationLog(
				v1.getId(),
				new InventoryService.AppendLogCommand(
						batch.getId(), CultivationStage.WATERING, harvestDate.minusDays(5),
						"Tưới nhỏ giọt (đính chính lùi ngày)", "Nhập sai ngày tưới"),
				null, 1L, "manager@agritrace.vn");

		// Double-correction on superseded v1 must return 409
		assertThatThrownBy(() -> inventoryService.correctCultivationLog(
				v1.getId(),
				new InventoryService.AppendLogCommand(
						batch.getId(), CultivationStage.WATERING, harvestDate.minusDays(4),
						"Đính chính lần hai trên v1", "Ghi đè"),
				null, 1L, "manager@agritrace.vn"))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> {
					BusinessException be = (BusinessException) ex;
					assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
					assertThat(be.getCode()).isEqualTo("LOG_ALREADY_SUPERSEDED");
				});

		PublicTracePassport passport = inventoryService.getPublicPassport(batch.getQrToken());
		assertThat(passport.logHistoryByGroup().get(v1.getLogGroupId()))
				.extracting(CultivationLog::getId, CultivationLog::getVersion)
				.containsExactly(
						org.assertj.core.groups.Tuple.tuple(v1.getId(), 1),
						org.assertj.core.groups.Tuple.tuple(v2.getId(), 2)
				);
		assertThat(passport.activeLogs())
				.extracting(CultivationLog::getId)
				.containsExactly(v2.getId());
	}

	@Test
	void qrCodeServiceProducesValidNonEmptyPng() {
		byte[] png = qrCodeService.generateQrPng("test-qr-token-123", 256);

		assertThat(png).isNotNull();
		assertThat(png.length).isGreaterThan(100);
		assertThat(png[0]).isEqualTo((byte) 0x89);
		assertThat(png[1]).isEqualTo((byte) 0x50); // 'P'
		assertThat(png[2]).isEqualTo((byte) 0x4E); // 'N'
		assertThat(png[3]).isEqualTo((byte) 0x47); // 'G'
		assertThat(qrCodeService.buildTraceUrl("test-qr-token-123"))
				.endsWith("/truy-xuat/test-qr-token-123");
	}
}
