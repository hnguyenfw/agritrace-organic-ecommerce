package iostar.vn.inventory;

import iostar.vn.catalog.DeliveryGroup;
import iostar.vn.farm.FarmCertification;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public record PublicTracePassport(
		Long batchId,
		String batchCode,
		String qrToken,
		BatchStatus status,
		LocalDate harvestDate,
		LocalDate expiryDate,
		String dataSourceLabel,
		boolean hasCertifiedProofBadge,
		String recallReason,
		Long farmId,
		String farmCode,
		String farmName,
		String farmProvince,
		String farmAddress,
		Long productId,
		String productName,
		String productSlug,
		String productImageUrl,
		String categoryName,
		DeliveryGroup deliveryGroup,
		Long skuId,
		String skuCode,
		String variantName,
		String unit,
		String repurchaseSlug,
		boolean repurchaseActive,
		List<FarmCertification> validCertifications,
		List<CultivationLog> activeLogs,
		Map<String, List<CultivationLog>> logHistoryByGroup
) {
}
