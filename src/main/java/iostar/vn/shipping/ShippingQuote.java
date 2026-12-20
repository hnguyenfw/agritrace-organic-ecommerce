package iostar.vn.shipping;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record ShippingQuote(
		DeliveryMode mode,
		long feeVnd,
		long originalFeeVnd,
		boolean freeShipApplied,
		LocalDate ghnExpectedDate,
		LocalDateTime expectedDeliveryUtc7,
		String carrierLabel,
		String note
) {
}
