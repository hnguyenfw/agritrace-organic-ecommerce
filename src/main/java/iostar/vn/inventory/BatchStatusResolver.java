package iostar.vn.inventory;

import iostar.vn.catalog.DeliveryGroup;
import iostar.vn.catalog.Product;
import iostar.vn.catalog.ProductSku;
import iostar.vn.settings.SystemSettingsService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

@Component
@RequiredArgsConstructor
public class BatchStatusResolver {

	private final SystemSettingsService systemSettingsService;

	public BatchStatus resolveStatus(
			ProductBatch batch,
			ProductSku sku,
			Product product,
			LocalDate todayUtc7
	) {
		if (batch.getStatus() == BatchStatus.DISPOSED || batch.getStatus() == BatchStatus.RECALLED) {
			return batch.getStatus();
		}
		if (batch.getOnHandQty() <= 0) {
			return BatchStatus.SOLD_OUT;
		}
		long daysRemaining = ChronoUnit.DAYS.between(todayUtc7, batch.getExpiryDate());
		if (daysRemaining < 0) {
			return BatchStatus.EXPIRED;
		}

		DeliveryGroup group = resolveDeliveryGroup(sku, product);
		int thresholdDays = group == DeliveryGroup.FRESH
				? systemSettingsService.getInt("D2_FRESH_NEAR_EXPIRY_DAYS")
				: systemSettingsService.getInt("D2_STANDARD_NEAR_EXPIRY_DAYS");

		if (daysRemaining <= thresholdDays) {
			return BatchStatus.NEAR_EXPIRY;
		}
		return BatchStatus.SAFE;
	}

	private static DeliveryGroup resolveDeliveryGroup(ProductSku sku, Product product) {
		if (product != null && product.getDeliveryGroup() != null) {
			return product.getDeliveryGroup();
		}
		if (sku != null && sku.getProduct() != null && sku.getProduct().getDeliveryGroup() != null) {
			return sku.getProduct().getDeliveryGroup();
		}
		return DeliveryGroup.STANDARD;
	}
}
