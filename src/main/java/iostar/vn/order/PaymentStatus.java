package iostar.vn.order;

public enum PaymentStatus {
	UNPAID("Chưa thanh toán"),
	PENDING("Đang chờ thanh toán"),
	PAID("Đã thanh toán"),
	FAILED("Thanh toán thất bại"),
	EXPIRED("Hết hạn thanh toán"),
	REFUND_PENDING("Chờ hoàn tiền"),
	REFUNDED("Đã hoàn tiền");

	private final String displayName;

	PaymentStatus(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
