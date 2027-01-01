package iostar.vn.order;

import iostar.vn.cart.CartItem;
import iostar.vn.cart.SaleType;
import iostar.vn.shipping.DeliveryMode;

import java.util.List;

public final class CheckoutDtos {

	private CheckoutDtos() {
	}

	public record CheckoutLineRequest(
			Long skuId,
			SaleType saleType,
			Long flashSaleId,
			int quantity,
			Long unitPriceSnapshotVnd
	) {
		public String canonicalLineKey() {
			SaleType effectiveType = saleType != null ? saleType : SaleType.REGULAR;
			return CartItem.buildLineKey(effectiveType, skuId, flashSaleId);
		}
	}

	public record CheckoutRequest(
			String idempotencyKey,
			List<CheckoutLineRequest> lines,
			String recipientName,
			String recipientPhone,
			Integer provinceId,
			String provinceName,
			Integer districtId,
			String districtName,
			String wardCode,
			String wardName,
			String addressLine,
			DeliveryMode deliveryMode,
			PaymentMethod paymentMethod,
			String note,
			String voucherCode
	) {
		public CheckoutRequest(
				String idempotencyKey,
				List<CheckoutLineRequest> lines,
				String recipientName,
				String recipientPhone,
				Integer provinceId,
				String provinceName,
				Integer districtId,
				String districtName,
				String wardCode,
				String wardName,
				String addressLine,
				DeliveryMode deliveryMode,
				PaymentMethod paymentMethod,
				String note
		) {
			this(idempotencyKey, lines, recipientName, recipientPhone, provinceId, provinceName,
					districtId, districtName, wardCode, wardName, addressLine, deliveryMode, paymentMethod, note, null);
		}
	}

	public record CheckoutResult(
			Order order,
			boolean idempotentReplay
	) {
	}
}
