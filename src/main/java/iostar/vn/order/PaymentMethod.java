package iostar.vn.order;

public enum PaymentMethod {
	COD("Thanh toán khi nhận hàng (COD)"),
	VNPAY("Thanh toán qua VNPay");

	private final String displayName;

	PaymentMethod(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
