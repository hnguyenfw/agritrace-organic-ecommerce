package iostar.vn.catalog;

public enum DeliveryGroup {
	FRESH("Tươi sống (FRESH)"),
	STANDARD("Tiêu chuẩn (STANDARD)");

	private final String displayName;

	DeliveryGroup(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
