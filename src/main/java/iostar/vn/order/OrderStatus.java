package iostar.vn.order;

public enum OrderStatus {
	PENDING("Chờ xử lý"),
	CONFIRMED("Đã xác nhận"),
	PACKING("Đang đóng gói"),
	PACKED("Đã đóng gói"),
	SHIPPING("Đang giao hàng"),
	COMPLETED("Hoàn thành"),
	CANCELLED("Đã hủy"),
	FAILED("Thất bại");

	private final String displayName;

	OrderStatus(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
