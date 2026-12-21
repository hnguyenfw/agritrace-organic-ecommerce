package iostar.vn.payment;

import iostar.vn.order.Order;

public interface VnpayGateway {

	String buildPaymentUrl(PaymentTransaction txn, Order order, String clientIp);

	QueryDrResult queryTransaction(PaymentTransaction txn);

	record QueryDrResult(
			boolean signatureValid,
			String responseCode,
			String transactionStatus,
			Long vnpAmountMinor,
			String transactionNo,
			String bankCode,
			String payDate,
			String message,
			String rawPayload
	) {
		public boolean isPaid() {
			return "00".equals(responseCode) && "00".equals(transactionStatus);
		}
	}
}
