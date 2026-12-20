package iostar.vn.order;

public enum DeliveryFailReason {
	BUYER_NO_ANSWER("Khách không nghe máy"),
	WRONG_ADDRESS("Sai địa chỉ"),
	BUYER_REFUSED("Khách từ chối nhận hàng"),
	GOODS_DAMAGED("Hàng hóa hư hỏng khi vận chuyển"),
	BUYER_NO_SHOW("Khách không đến nhận tại kho"),
	OTHER("Lý do khác");

	private final String displayName;

	DeliveryFailReason(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
