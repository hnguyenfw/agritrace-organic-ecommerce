package iostar.vn.support;

public enum SupportIssueCategory {
	GENERAL("Tư vấn chung"),
	ORDER_PAYMENT("Đơn hàng & Thanh toán VNPay"),
	DELIVERY_FRESH("Giao hàng & Vùng FRESH"),
	QUALITY_DAMAGE("Chất lượng / Hàng dập hỏng"),
	TRACE_QR("Truy xuất QR & Hạn sử dụng");

	private final String displayName;

	SupportIssueCategory(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}

	public static SupportIssueCategory defaultFor(SupportContextType type) {
		if (type == null) {
			return GENERAL;
		}
		return switch (type) {
			case ORDER -> ORDER_PAYMENT;
			case BATCH -> TRACE_QR;
			case PRODUCT, GENERAL -> GENERAL;
		};
	}
}
