package iostar.vn.inventory;

public enum AdjustmentReason {
	DAMAGED("Hư hỏng"),
	EXPIRED_DISPOSED("Tiêu hủy hết hạn"),
	LOST("Thất thoát"),
	STOCKTAKE_ADJUST("Điều chỉnh kiểm kê");

	private final String displayName;

	AdjustmentReason(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
