package iostar.vn.support;

public enum SupportContextType {
	GENERAL("Chung"),
	ORDER("Đơn hàng"),
	PRODUCT("Sản phẩm"),
	BATCH("Lô hàng QR");

	private final String displayName;

	SupportContextType(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
