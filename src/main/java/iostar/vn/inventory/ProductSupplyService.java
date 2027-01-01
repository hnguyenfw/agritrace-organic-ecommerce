package iostar.vn.inventory;

import iostar.vn.catalog.Product;
import iostar.vn.farm.Farm;
import iostar.vn.farm.FarmCertification;
import iostar.vn.farm.FarmService;
import iostar.vn.flashsale.FlashSaleCampaign;
import iostar.vn.flashsale.FlashSaleService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Resolves real supplying farms and valid certifications for products from currently
 * sellable batches (regular SAFE batches + active near-expiry Flash Sale batches).
 * Certifications are always validated against each batch's harvestDate and kept scoped
 * to each farm and batch (never merged into a single generic product certification list).
 */
@Service
@RequiredArgsConstructor
public class ProductSupplyService {

	private final ProductBatchRepository productBatchRepository;
	private final FlashSaleService flashSaleService;
	private final FarmService farmService;

	@Transactional(readOnly = true)
	public Map<Long, String> getSupplyFarmLabelMap(Collection<Long> productIds) {
		Map<Long, String> result = new LinkedHashMap<>();
		if (productIds == null || productIds.isEmpty()) {
			return result;
		}

		Set<Long> targetIds = new LinkedHashSet<>(productIds);
		Map<Long, LinkedHashSet<String>> farmsByProduct = new LinkedHashMap<>();

		// 1. Regular sellable batches (SAFE, active SKU, active farm, freeQty > 0)
		List<ProductBatch> regularBatches = productBatchRepository
				.findSellableRegularBatchesByProductIds(targetIds, BatchStatus.SAFE);
		for (ProductBatch batch : regularBatches) {
			Long prodId = batch.getSku().getProduct().getId();
			farmsByProduct.computeIfAbsent(prodId, ignored -> new LinkedHashSet<>())
					.add(batch.getFarm().getName());
		}

		// 2. Active near-expiry Flash Sale batches with remaining sale quota
		List<FlashSaleCampaign> activeFlash = flashSaleService.findActiveCampaignsForStorefront();
		for (FlashSaleCampaign campaign : activeFlash) {
			ProductBatch batch = campaign.getBatch();
			if (batch == null || batch.getSku() == null || !batch.getSku().isActive()) {
				continue;
			}
			Long prodId = batch.getSku().getProduct().getId();
			if (!targetIds.contains(prodId)) {
				continue;
			}
			if (!batch.getFarm().isActive()) {
				continue;
			}
			if (flashSaleService.getSaleAvailable(campaign, batch) > 0) {
				farmsByProduct.computeIfAbsent(prodId, ignored -> new LinkedHashSet<>())
						.add(batch.getFarm().getName());
			}
		}

		for (Map.Entry<Long, LinkedHashSet<String>> entry : farmsByProduct.entrySet()) {
			result.put(entry.getKey(), formatFarmLabel(entry.getValue()));
		}
		return result;
	}

	@Transactional(readOnly = true)
	public String getSupplyFarmLabel(Long productId) {
		if (productId == null) {
			return null;
		}
		return getSupplyFarmLabelMap(List.of(productId)).get(productId);
	}

	@Transactional(readOnly = true)
	public List<FarmSupplyView> getDetailedSupplyForProduct(Product product) {
		if (product == null || product.getId() == null) {
			return List.of();
		}

		// Collect sellable batches: regular SAFE + active near-expiry Flash Sale
		Map<Long, BatchEntry> sellableByBatchId = new LinkedHashMap<>();

		List<ProductBatch> regularBatches = productBatchRepository
				.findSellableRegularBatchesByProductIds(List.of(product.getId()), BatchStatus.SAFE);
		for (ProductBatch batch : regularBatches) {
			sellableByBatchId.put(batch.getId(), new BatchEntry(batch, false));
		}

		List<FlashSaleCampaign> activeFlash = flashSaleService.findActiveCampaignsForProduct(product.getId());
		for (FlashSaleCampaign campaign : activeFlash) {
			ProductBatch batch = campaign.getBatch();
			if (batch == null || !batch.getFarm().isActive()) {
				continue;
			}
			if (flashSaleService.getSaleAvailable(campaign, batch) > 0) {
				sellableByBatchId.putIfAbsent(batch.getId(), new BatchEntry(batch, true));
			}
		}

		if (sellableByBatchId.isEmpty()) {
			return List.of();
		}

		// Group per farm, keeping certifications strictly tied to each farm and batch harvestDate
		Map<Long, FarmAccumulator> byFarm = new LinkedHashMap<>();
		for (BatchEntry entry : sellableByBatchId.values()) {
			ProductBatch batch = entry.batch();
			Farm farm = batch.getFarm();
			List<FarmCertification> validCerts = farmService.findValidCertificationsForBatch(
					farm, product, batch.getHarvestDate());

			List<String> certLabels = new ArrayList<>();
			for (FarmCertification cert : validCerts) {
				String label = cert.getType().getDisplayName();
				if (!certLabels.contains(label)) {
					certLabels.add(label);
				}
			}

			BatchCertView batchView = new BatchCertView(
					batch.getBatchCode(),
					batch.getQrToken(),
					batch.getHarvestDate(),
					entry.flashSale(),
					certLabels
			);

			FarmAccumulator acc = byFarm.computeIfAbsent(
					farm.getId(),
					ignored -> new FarmAccumulator(farm.getId(), farm.getName(), farm.getProvince()));
			acc.batches.add(batchView);
		}

		List<FarmSupplyView> result = new ArrayList<>();
		for (FarmAccumulator acc : byFarm.values()) {
			result.add(new FarmSupplyView(acc.farmId, acc.farmName, acc.farmProvince, acc.batches));
		}
		return result;
	}

	@Transactional(readOnly = true)
	public Map<Long, List<SkuFarmSupplyView>> getSupplyBySkuForProduct(Product product) {
		Map<Long, List<SkuFarmSupplyView>> result = new LinkedHashMap<>();
		if (product == null || product.getId() == null) {
			return result;
		}

		Map<Long, ProductBatch> sellableByBatchId = collectSellableBatchesForProduct(product.getId());
		if (sellableByBatchId.isEmpty()) {
			return result;
		}

		// Group per SKU -> per Farm (no duplicate farm names per SKU, certs validated by each batch's harvestDate)
		Map<Long, Map<Long, SkuFarmAccumulator>> bySkuThenFarm = new LinkedHashMap<>();
		for (ProductBatch batch : sellableByBatchId.values()) {
			Long skuId = batch.getSku().getId();
			Farm farm = batch.getFarm();
			List<FarmCertification> validCerts = farmService.findValidCertificationsForBatch(
					farm, product, batch.getHarvestDate());

			Map<Long, SkuFarmAccumulator> farmMap = bySkuThenFarm.computeIfAbsent(skuId, ignored -> new LinkedHashMap<>());
			SkuFarmAccumulator acc = farmMap.computeIfAbsent(
					farm.getId(),
					ignored -> new SkuFarmAccumulator(farm.getId(), farm.getName(), farm.getProvince()));
			for (FarmCertification cert : validCerts) {
				acc.certLabels.add(cert.getType().getDisplayName());
			}
		}

		for (Map.Entry<Long, Map<Long, SkuFarmAccumulator>> entry : bySkuThenFarm.entrySet()) {
			List<SkuFarmSupplyView> farms = new ArrayList<>();
			for (SkuFarmAccumulator acc : entry.getValue().values()) {
				farms.add(new SkuFarmSupplyView(
						acc.farmId,
						acc.farmName,
						acc.farmProvince,
						new ArrayList<>(acc.certLabels)
				));
			}
			result.put(entry.getKey(), farms);
		}
		return result;
	}

	@Transactional(readOnly = true)
	public Map<Long, List<BatchCertView>> getTraceBatchesBySkuForProduct(Product product) {
		Map<Long, List<BatchCertView>> result = new LinkedHashMap<>();
		if (product == null || product.getId() == null) {
			return result;
		}

		Map<Long, ProductBatch> sellableByBatchId = collectSellableBatchesForProduct(product.getId());
		if (sellableByBatchId.isEmpty()) {
			return result;
		}

		Set<Long> flashBatchIds = new LinkedHashSet<>();
		for (FlashSaleCampaign campaign : flashSaleService.findActiveCampaignsForProduct(product.getId())) {
			if (campaign.getBatch() != null && flashSaleService.getSaleAvailable(campaign, campaign.getBatch()) > 0) {
				flashBatchIds.add(campaign.getBatch().getId());
			}
		}

		for (ProductBatch batch : sellableByBatchId.values()) {
			Long skuId = batch.getSku().getId();
			List<String> certLabels = farmService.findValidCertificationsForBatch(
							batch.getFarm(), product, batch.getHarvestDate())
					.stream()
					.map(c -> c.getType().getDisplayName())
					.distinct()
					.toList();
			result.computeIfAbsent(skuId, ignored -> new ArrayList<>())
					.add(new BatchCertView(
							batch.getBatchCode(),
							batch.getQrToken(),
							batch.getHarvestDate(),
							flashBatchIds.contains(batch.getId()),
							certLabels
					));
		}
		return result;
	}

	private Map<Long, ProductBatch> collectSellableBatchesForProduct(Long productId) {
		Map<Long, ProductBatch> sellableByBatchId = new LinkedHashMap<>();

		List<ProductBatch> regularBatches = productBatchRepository
				.findSellableRegularBatchesByProductIds(List.of(productId), BatchStatus.SAFE);
		for (ProductBatch batch : regularBatches) {
			sellableByBatchId.put(batch.getId(), batch);
		}

		List<FlashSaleCampaign> activeFlash = flashSaleService.findActiveCampaignsForProduct(productId);
		for (FlashSaleCampaign campaign : activeFlash) {
			ProductBatch batch = campaign.getBatch();
			if (batch == null || batch.getSku() == null || !batch.getSku().isActive() || !batch.getFarm().isActive()) {
				continue;
			}
			if (flashSaleService.getSaleAvailable(campaign, batch) > 0) {
				sellableByBatchId.putIfAbsent(batch.getId(), batch);
			}
		}
		return sellableByBatchId;
	}

	private String formatFarmLabel(Collection<String> farmNames) {
		if (farmNames == null || farmNames.isEmpty()) {
			return null;
		}
		List<String> list = new ArrayList<>(farmNames);
		if (list.size() == 1) {
			return list.get(0);
		}
		return list.get(0) + " +" + (list.size() - 1) + " nông trại";
	}

	private record BatchEntry(ProductBatch batch, boolean flashSale) {
	}

	private static final class FarmAccumulator {
		final Long farmId;
		final String farmName;
		final String farmProvince;
		final List<BatchCertView> batches = new ArrayList<>();

		FarmAccumulator(Long farmId, String farmName, String farmProvince) {
			this.farmId = farmId;
			this.farmName = farmName;
			this.farmProvince = farmProvince;
		}
	}

	private static final class SkuFarmAccumulator {
		final Long farmId;
		final String farmName;
		final String farmProvince;
		final Set<String> certLabels = new LinkedHashSet<>();

		SkuFarmAccumulator(Long farmId, String farmName, String farmProvince) {
			this.farmId = farmId;
			this.farmName = farmName;
			this.farmProvince = farmProvince;
		}
	}

	public record BatchCertView(
			String batchCode,
			String qrToken,
			LocalDate harvestDate,
			boolean flashSale,
			List<String> certificationLabels
	) {
	}

	public record FarmSupplyView(
			Long farmId,
			String farmName,
			String farmProvince,
			List<BatchCertView> batches
	) {
	}

	public record SkuFarmSupplyView(
			Long farmId,
			String farmName,
			String farmProvince,
			List<String> certificationLabels
	) {
	}
}
