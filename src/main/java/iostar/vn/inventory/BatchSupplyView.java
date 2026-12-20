package iostar.vn.inventory;

import java.time.LocalDate;

public record BatchSupplyView(
		Long batchId,
		String batchCode,
		String qrToken,
		Long skuId,
		String skuCode,
		String variantName,
		String unit,
		long priceVnd,
		Long farmId,
		String farmName,
		LocalDate harvestDate,
		LocalDate expiryDate,
		int onHandQty,
		int reservedQty,
		int freeQty,
		int issuedQty,
		BatchStatus status,
		long daysRemaining
) {
}
