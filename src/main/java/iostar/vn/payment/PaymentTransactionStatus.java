package iostar.vn.payment;

public enum PaymentTransactionStatus {
	INITIATED("Đã khởi tạo"),
	PAID("Đã thanh toán"),
	FAILED("Thanh toán thất bại"),
	EXPIRED("Hết hạn thanh toán"),
	NEEDS_RECONCILIATION("Cần đối soát"),
	REFUND_PENDING("Chờ hoàn tiền"),
	REFUNDED("Đã hoàn tiền");

	private final String displayName;

	PaymentTransactionStatus(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
