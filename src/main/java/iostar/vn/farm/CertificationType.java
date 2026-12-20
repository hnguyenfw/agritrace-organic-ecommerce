package iostar.vn.farm;

public enum CertificationType {
	VIETGAP("VietGAP"),
	GLOBALGAP("GlobalGAP"),
	ORGANIC("Hữu cơ (Organic)"),
	OCOP("OCOP"),
	ISO_22000("ISO 22000"),
	HACCP("HACCP"),
	OTHER("Khác");

	private final String displayName;

	CertificationType(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
