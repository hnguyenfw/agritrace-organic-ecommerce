package iostar.vn.cart;

public enum SaleType {
	REGULAR("Giá thường"),
	FLASH_SALE("Flash Sale");

	private final String displayName;

	SaleType(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
