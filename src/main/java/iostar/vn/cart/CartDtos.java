package iostar.vn.cart;

import iostar.vn.catalog.DeliveryGroup;

import java.time.LocalDateTime;
import java.util.List;

public final class CartDtos {

	private CartDtos() {
	}

	public record GuestCartItem(
			Long skuId,
			SaleType saleType,
			Long flashSaleId,
			int qty,
			Long unitPriceSnapshotVnd
	) {
	}

	public record CartLineView(
			Long id,
			String lineKey,
			Long skuId,
			String skuCode,
			Long productId,
			String productName,
			String productSlug,
			String variantName,
			String unit,
			String primaryImageUrl,
			DeliveryGroup deliveryGroup,
			int weightGrams,
			SaleType saleType,
			Long flashSaleId,
			String flashSaleTitle,
			int quantity,
			boolean selected,
			long unitPriceSnapshotVnd,
			long liveUnitPriceVnd,
			long lineTotalVnd,
			int availableQty,
			Integer maxQtyPerUser,
			int maxSelectableQty,
			int maxSelectableMore,
			CartLineStatus status,
			String statusMessage,
			boolean priceChangeAcknowledged,
			boolean selectable,
			LocalDateTime flashSaleEndAt
	) {
	}

	public record CartView(
			List<CartLineView> items,
			int totalItems,
			int totalQuantity,
			int selectedCount,
			long subtotalVnd,
			int totalWeightGrams,
			boolean containsFresh,
			boolean hasExceptions,
			int maxSelectableMore
	) {
	}
}
