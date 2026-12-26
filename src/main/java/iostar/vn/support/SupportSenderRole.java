package iostar.vn.support;

public enum SupportSenderRole {
	CUSTOMER("Khách hàng"),
	ADMIN("Quản trị viên"),
	SYSTEM("Hệ thống");

	private final String displayName;

	SupportSenderRole(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
