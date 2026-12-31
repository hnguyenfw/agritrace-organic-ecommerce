package iostar.vn.inventory;

import iostar.vn.catalog.Category;
import iostar.vn.catalog.CategoryRepository;
import iostar.vn.catalog.DeliveryGroup;
import iostar.vn.catalog.Product;
import iostar.vn.catalog.ProductRepository;
import iostar.vn.catalog.ProductSku;
import iostar.vn.catalog.ProductSkuRepository;
import iostar.vn.catalog.ProductStatus;
import iostar.vn.farm.CertificationScopeType;
import iostar.vn.farm.CertificationStatus;
import iostar.vn.farm.CertificationType;
import iostar.vn.farm.Farm;
import iostar.vn.farm.FarmCertification;
import iostar.vn.farm.FarmCertificationRepository;
import iostar.vn.farm.FarmRepository;
import iostar.vn.flashsale.FlashSaleCampaign;
import iostar.vn.flashsale.FlashSaleCampaignRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ProductSupplyServiceTests {

	@Autowired
	private ProductSupplyService productSupplyService;
	@Autowired
	private CategoryRepository categoryRepository;
	@Autowired
	private ProductRepository productRepository;
	@Autowired
	private ProductSkuRepository skuRepository;
	@Autowired
	private FarmRepository farmRepository;
	@Autowired
	private FarmCertificationRepository certRepository;
	@Autowired
	private ProductBatchRepository batchRepository;
	@Autowired
	private FlashSaleCampaignRepository flashSaleRepository;
	@Autowired
	private Clock clock;

	@Test
	void resolvesPerFarmBatchCertsByHarvestDateAndIncludesActiveFlashSaleSupply() {
		String s = UUID.randomUUID().toString().substring(0, 8);
		LocalDateTime now = LocalDateTime.now(clock);
		LocalDate today = now.toLocalDate();

		Category category = categoryRepository.save(Category.builder()
				.name("Trái cây " + s)
				.slug("trai-cay-" + s)
				.active(true)
				.sortOrder(1)
				.createdAt(now)
				.updatedAt(now)
				.build());

		Product product = productRepository.save(Product.builder()
				.category(category)
				.name("Thanh long " + s)
				.slug("thanh-long-" + s)
				.origin("Bình Thuận")
				.deliveryGroup(DeliveryGroup.FRESH)
				.status(ProductStatus.ACTIVE)
				.createdAt(now)
				.updatedAt(now)
				.build());

		ProductSku sku = skuRepository.save(ProductSku.builder()
				.product(product)
				.skuCode("TL-" + s)
				.variantName("Khay 1kg")
				.unit("khay")
				.priceVnd(49_000L)
				.weightGrams(1000)
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());

		Farm farmA = farmRepository.save(Farm.builder()
				.code("FRM-A-" + s)
				.name("Nông trại A")
				.province("Bình Thuận")
				.address("Hàm Thuận Nam")
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());

		Farm farmB = farmRepository.save(Farm.builder()
				.code("FRM-B-" + s)
				.name("Nông trại B")
				.province("Long An")
				.address("Châu Thành")
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());

		// Farm A has VietGAP valid around today's harvestDate, plus an expired GlobalGAP
		certRepository.save(FarmCertification.builder()
				.farm(farmA)
				.type(CertificationType.VIETGAP)
				.certificateNumber("VG-" + s)
				.issuer("Bộ NN&PTNT")
				.issueDate(today.minusMonths(2))
				.expiryDate(today.plusMonths(6))
				.scopeType(CertificationScopeType.ALL_FARM)
				.status(CertificationStatus.ACTIVE)
				.createdAt(now)
				.updatedAt(now)
				.build());

		certRepository.save(FarmCertification.builder()
				.farm(farmA)
				.type(CertificationType.GLOBALGAP)
				.certificateNumber("GG-OLD-" + s)
				.issuer("GlobalGAP")
				.issueDate(today.minusYears(2))
				.expiryDate(today.minusMonths(1))
				.scopeType(CertificationScopeType.ALL_FARM)
				.status(CertificationStatus.ACTIVE)
				.createdAt(now)
				.updatedAt(now)
				.build());

		// Farm B has NO valid certification; only a near-expiry batch sold via active Flash Sale
		ProductBatch batchA = batchRepository.save(ProductBatch.builder()
				.batchCode("LOT-A-" + s)
				.qrToken("QR-A-" + s)
				.farm(farmA)
				.sku(sku)
				.harvestDate(today.minusDays(1))
				.expiryDate(today.plusDays(10))
				.receivedQty(20)
				.onHandQty(15)
				.reservedQty(0)
				.issuedQty(5)
				.status(BatchStatus.SAFE)
				.createdAt(now)
				.updatedAt(now)
				.build());

		ProductBatch batchBFlash = batchRepository.save(ProductBatch.builder()
				.batchCode("LOT-B-FS-" + s)
				.qrToken("QR-B-FS-" + s)
				.farm(farmB)
				.sku(sku)
				.harvestDate(today.minusDays(2))
				.expiryDate(today.plusDays(1))
				.receivedQty(15)
				.onHandQty(8)
				.reservedQty(0)
				.issuedQty(7)
				.status(BatchStatus.NEAR_EXPIRY)
				.createdAt(now)
				.updatedAt(now)
				.build());

		flashSaleRepository.save(FlashSaleCampaign.builder()
				.batch(batchBFlash)
				.title("Flash Sale Thanh long cận hạn")
				.discountPercent(30)
				.salePriceVnd(34_000L)
				.quotaQty(8)
				.soldQty(0)
				.maxQtyPerUser(3)
				.startAt(now.minusHours(1))
				.endAt(now.plusHours(12))
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());

		// Bulk label map includes both Farm A (regular SAFE) and Farm B (active Flash Sale)
		Map<Long, String> labelMap = productSupplyService.getSupplyFarmLabelMap(List.of(product.getId()));
		assertThat(labelMap.get(product.getId())).isEqualTo("Nông trại A +1 nông trại");

		// Detailed supply keeps certifications per-farm and per-batch (never merged across farms)
		List<ProductSupplyService.FarmSupplyView> supplyFarms = productSupplyService.getDetailedSupplyForProduct(product);
		assertThat(supplyFarms).hasSize(2);

		ProductSupplyService.FarmSupplyView viewA = supplyFarms.stream()
				.filter(f -> f.farmId().equals(farmA.getId())).findFirst().orElseThrow();
		assertThat(viewA.batches()).hasSize(1);
		assertThat(viewA.batches().get(0).batchCode()).isEqualTo(batchA.getBatchCode());
		assertThat(viewA.batches().get(0).flashSale()).isFalse();
		assertThat(viewA.batches().get(0).certificationLabels()).containsExactly("VietGAP");

		ProductSupplyService.FarmSupplyView viewB = supplyFarms.stream()
				.filter(f -> f.farmId().equals(farmB.getId())).findFirst().orElseThrow();
		assertThat(viewB.batches()).hasSize(1);
		assertThat(viewB.batches().get(0).batchCode()).isEqualTo(batchBFlash.getBatchCode());
		assertThat(viewB.batches().get(0).flashSale()).isTrue();
		assertThat(viewB.batches().get(0).certificationLabels()).isEmpty();

		// Per-SKU supply map deduplicates farms per SKU and preserves per-farm certifications
		Map<Long, List<ProductSupplyService.SkuFarmSupplyView>> bySku =
				productSupplyService.getSupplyBySkuForProduct(product);
		assertThat(bySku.get(sku.getId())).hasSize(2);
		assertThat(bySku.get(sku.getId()))
				.extracting(ProductSupplyService.SkuFarmSupplyView::farmName)
				.containsExactlyInAnyOrder("Nông trại A", "Nông trại B");
		ProductSupplyService.SkuFarmSupplyView skuFarmA = bySku.get(sku.getId()).stream()
				.filter(f -> f.farmId().equals(farmA.getId())).findFirst().orElseThrow();
		ProductSupplyService.SkuFarmSupplyView skuFarmB = bySku.get(sku.getId()).stream()
				.filter(f -> f.farmId().equals(farmB.getId())).findFirst().orElseThrow();
		assertThat(skuFarmA.certificationLabels()).containsExactly("VietGAP");
		assertThat(skuFarmB.certificationLabels()).isEmpty();
	}
}
