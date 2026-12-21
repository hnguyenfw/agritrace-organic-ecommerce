package iostar.vn.order;

public enum ShipmentStatus {
	NOT_CREATED("Chưa tạo vận đơn"),
	READY_TO_PICK("Chờ lấy hàng"),
	PICKING("Đang lấy hàng"),
	IN_TRANSIT("Đang vận chuyển"),
	DELIVERING("Đang giao hàng"),
	DELIVERED("Đã giao hàng"),
	DELIVERY_FAILED("Giao thất bại"),
	RETURNED("Đã hoàn hàng"),
	CANCELLED("Đã hủy");

	private final String displayName;

	ShipmentStatus(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
