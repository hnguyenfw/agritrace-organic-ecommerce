package iostar.vn.farm;

public enum CertificationScopeType {
	ALL_FARM("Toàn nông trại"),
	CATEGORY("Theo danh mục"),
	PRODUCT("Theo sản phẩm");

	private final String displayName;

	CertificationScopeType(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
