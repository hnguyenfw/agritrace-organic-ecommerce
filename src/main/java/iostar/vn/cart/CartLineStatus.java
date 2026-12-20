package iostar.vn.cart;

public enum CartLineStatus {
	OK("Hợp lệ"),
	OUT_OF_STOCK("Tạm hết hàng"),
	FLASH_SALE_ENDED("Flash Sale đã kết thúc"),
	PRICE_CHANGED("Giá đã thay đổi"),
	QUOTA_EXCEEDED("Vượt quá số lượng cho phép");

	private final String displayName;

	CartLineStatus(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
