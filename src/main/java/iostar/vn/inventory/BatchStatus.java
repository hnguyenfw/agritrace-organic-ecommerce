package iostar.vn.inventory;

public enum BatchStatus {
	SAFE("An toàn"),
	NEAR_EXPIRY("Cận hạn"),
	EXPIRED("Hết hạn"),
	SOLD_OUT("Hết hàng"),
	DISPOSED("Đã tiêu hủy"),
	RECALLED("Thu hồi");

	private final String displayName;

	BatchStatus(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
