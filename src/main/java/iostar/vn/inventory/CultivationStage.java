package iostar.vn.inventory;

public enum CultivationStage {
	SEEDING("Gieo trồng"),
	GROWING("Chăm sóc"),
	WATERING("Tưới tiêu"),
	FERTILIZING("Bón phân"),
	PEST_CONTROL("Phòng trừ sâu bệnh"),
	HARVESTING("Thu hoạch"),
	PACKAGING("Đóng gói"),
	STORAGE("Bảo quản"),
	TRANSPORT("Vận chuyển"),
	OTHER("Khác");

	private final String displayName;

	CultivationStage(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
