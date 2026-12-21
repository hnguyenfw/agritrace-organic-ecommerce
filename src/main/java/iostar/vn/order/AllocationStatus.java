package iostar.vn.order;

public enum AllocationStatus {
	RESERVED("Đang giữ chỗ"),
	ISSUED("Đã xuất kho"),
	SWAPPED("Đã đổi lô"),
	RELEASED("Đã giải phóng"),
	RETURNED_TO_STOCK("Đã hoàn kho"),
	DAMAGED_WRITTEN_OFF("Đã hủy do hư hỏng");

	private final String displayName;

	AllocationStatus(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
