package iostar.vn.shipping;

public enum DeliveryMode {
	FRESH_SAME_DAY("Giao nhanh trong ngày (Nội thành TP.HCM)"),
	WAREHOUSE_PICKUP("Nhận tại kho trung tâm TP.HCM"),
	STANDARD_GHN("Giao tiêu chuẩn GHN");

	private final String displayName;

	DeliveryMode(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
