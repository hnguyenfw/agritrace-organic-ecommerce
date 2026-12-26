package iostar.vn.support;

public enum SupportConversationStatus {
	OPEN("Đang mở"),
	WAITING_CUSTOMER("Chờ khách phản hồi"),
	RESOLVED("Đã giải quyết");

	private final String displayName;

	SupportConversationStatus(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
