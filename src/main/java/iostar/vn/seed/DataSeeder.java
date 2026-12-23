package iostar.vn.seed;

import iostar.vn.auth.Role;
import iostar.vn.auth.User;
import iostar.vn.auth.UserRepository;
import iostar.vn.cart.CartItem;
import iostar.vn.cart.SaleType;
import iostar.vn.catalog.Category;
import iostar.vn.catalog.CategoryRepository;
import iostar.vn.catalog.DeliveryGroup;
import iostar.vn.catalog.Product;
import iostar.vn.catalog.ProductImage;
import iostar.vn.catalog.ProductImageRepository;
import iostar.vn.catalog.ProductRepository;
import iostar.vn.catalog.ProductSku;
import iostar.vn.catalog.ProductSkuRepository;
import iostar.vn.catalog.ProductStatus;
import iostar.vn.farm.CertificationScopeType;
import iostar.vn.farm.CertificationStatus;
import iostar.vn.farm.CertificationType;
import iostar.vn.farm.Farm;
import iostar.vn.farm.FarmCertification;
import iostar.vn.farm.FarmCertificationRepository;
import iostar.vn.farm.FarmRepository;
import iostar.vn.flashsale.FlashSaleCampaign;
import iostar.vn.flashsale.FlashSaleCampaignRepository;
import iostar.vn.inventory.AdjustmentReason;
import iostar.vn.inventory.BatchStatus;
import iostar.vn.inventory.CultivationLog;
import iostar.vn.inventory.CultivationLogRepository;
import iostar.vn.inventory.CultivationStage;
import iostar.vn.inventory.InventoryAdjustment;
import iostar.vn.inventory.InventoryAdjustmentRepository;
import iostar.vn.inventory.ProductBatch;
import iostar.vn.inventory.ProductBatchRepository;
import iostar.vn.order.AllocationStatus;
import iostar.vn.order.DeliveryFailReason;
import iostar.vn.order.Order;
import iostar.vn.order.OrderBatchAllocation;
import iostar.vn.order.OrderItem;
import iostar.vn.order.OrderRepository;
import iostar.vn.order.OrderStatus;
import iostar.vn.order.PaymentMethod;
import iostar.vn.order.PaymentStatus;
import iostar.vn.order.ShipmentStatus;
import iostar.vn.payment.PaymentTransaction;
import iostar.vn.payment.PaymentTransactionRepository;
import iostar.vn.payment.PaymentTransactionStatus;
import iostar.vn.settings.SystemSettingsService;
import iostar.vn.shipping.DeliveryMode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

@Slf4j
@Component
@RequiredArgsConstructor
public class DataSeeder {

	public static final String ADMIN_EMAIL = "admin@agritrace.vn";
	public static final String ADMIN_PASSWORD = "Admin@123456";
	public static final String USER_EMAIL = "khachhang@agritrace.vn";
	public static final String USER_PASSWORD = "User@123456";

	public static final String HERO_QR_TOKEN = "QR-DAU-TAY-DALAT-001";
	public static final String HERO_BATCH_CODE = "AT-DT-2026-001";
	public static final String INACTIVE_QR_TOKEN = "QR-CAPHE-INACTIVE-001";
	public static final String INACTIVE_PRODUCT_SLUG = "ca-phe-robusta-mua-cu";
	public static final String ZERO_STOCK_PRODUCT_SLUG = "bap-cai-tim-da-lat";
	public static final String RECALLED_QR_TOKEN = "QR-RECALLED-DEMO-001";
	public static final String RECON_DEMO_TXN_REF = "VNP-RECON-DEMO-001";
	public static final String PENDING_QUERYDR_TXN_REF = "VNP-PENDING-DEMO-001";

	public static final String IMG_STRAWBERRY = "/images/products/agri_strawberry_dalat_1797776545435.jpg";
	public static final String IMG_DRAGONFRUIT = "/images/products/agri_dragonfruit_binhthuan_1797776546396.jpg";
	public static final String IMG_MANGO = "/images/products/agri_mango_caolanh_1797776544924.jpg";
	public static final String IMG_RICE = "/images/products/agri_rice_st25_1797776546878.jpg";
	public static final String IMG_TEA = "/images/products/agri_tea_thainguyen_1797776548214.jpg";

	public static final int LOAD_TARGET_PRODUCTS = 70;
	public static final int LOAD_TARGET_BATCHES = 180;
	public static final int LOAD_TARGET_ORDERS = 400;

	private final SystemSettingsService systemSettingsService;
	private final UserRepository userRepository;
	private final CategoryRepository categoryRepository;
	private final ProductRepository productRepository;
	private final ProductSkuRepository productSkuRepository;
	private final ProductImageRepository productImageRepository;
	private final FarmRepository farmRepository;
	private final FarmCertificationRepository farmCertificationRepository;
	private final ProductBatchRepository productBatchRepository;
	private final CultivationLogRepository cultivationLogRepository;
	private final InventoryAdjustmentRepository inventoryAdjustmentRepository;
	private final FlashSaleCampaignRepository flashSaleCampaignRepository;
	private final OrderRepository orderRepository;
	private final PaymentTransactionRepository paymentTransactionRepository;
	private final PasswordEncoder passwordEncoder;
	private final Clock clock;

	/**
	 * Startup runner gated by {@code agritrace.seed.enabled} (defaults to true so normal
	 * app launches seed automatically; test property files set it to false for isolation).
	 */
	@Component
	@ConditionalOnProperty(prefix = "agritrace.seed", name = "enabled", havingValue = "true", matchIfMissing = true)
	@RequiredArgsConstructor
	static class StartupRunner implements ApplicationRunner {

		private final DataSeeder dataSeeder;
		private final SystemSettingsService systemSettingsService;
		private final Environment environment;

		@Override
		public void run(ApplicationArguments args) {
			systemSettingsService.ensureDefaults();
			dataSeeder.seedIfEmpty();
			if (environment.acceptsProfiles(Profiles.of("load-seed"))) {
				dataSeeder.seedLoadDatasetIfNeeded();
			}
		}
	}

	@Transactional
	public void seedIfEmpty() {
		systemSettingsService.ensureDefaults();
		if (userRepository.count() > 0
				|| categoryRepository.count() > 0
				|| productRepository.count() > 0
				|| orderRepository.count() > 0) {
			log.debug("DataSeeder: existing data detected, skipping default curated seed to protect real data.");
			return;
		}

		LocalDateTime now = LocalDateTime.now(clock);
		LocalDate today = now.toLocalDate();

		// 1. Demo accounts
		User admin = userRepository.save(User.builder()
				.fullName("Quản trị viên AgriTrace")
				.email(ADMIN_EMAIL)
				.passwordHash(passwordEncoder.encode(ADMIN_PASSWORD))
				.phone("0901000001")
				.role(Role.ROLE_ADMIN)
				.locked(false)
				.sessionVersion(1)
				.createdAt(now.minusDays(180))
				.updatedAt(now)
				.build());

		User customer = userRepository.save(User.builder()
				.fullName("Nguyễn Minh Anh")
				.email(USER_EMAIL)
				.passwordHash(passwordEncoder.encode(USER_PASSWORD))
				.phone("0912345678")
				.role(Role.ROLE_USER)
				.locked(false)
				.sessionVersion(1)
				.createdAt(now.minusDays(90))
				.updatedAt(now)
				.build());

		// 2. Five curated categories
		Category catVeg = saveCategory("Rau củ tươi", "rau-cu-tuoi",
				"Rau ăn lá và củ quả thu hoạch sáng sớm từ cao nguyên", IMG_STRAWBERRY, 1, now);
		Category catFruit = saveCategory("Trái cây", "trai-cay",
				"Trái cây tươi chín cây, giàu dinh dưỡng, chuẩn truy xuất QR", IMG_MANGO, 2, now);
		Category catGrain = saveCategory("Gạo & ngũ cốc", "gao-ngu-coc",
				"Gạo đặc sản và ngũ cốc nguyên cám canh tác bền vững", IMG_RICE, 3, now);
		Category catSpice = saveCategory("Gia vị Việt", "gia-vi-viet",
				"Hồ tiêu, gừng, nghệ đặc trưng vùng miền Việt Nam", IMG_TEA, 4, now);
		Category catSpecialty = saveCategory("Đặc sản vùng", "dac-san-vung",
				"Trà, mật ong và đặc sản thủ công chọn lọc từ hợp tác xã", IMG_TEA, 5, now);

		// 3. Six Vietnamese partner farms with real GPS coordinates
		Farm farmDalat = saveFarm("FRM-DALAT", "Nông trại Cao Nguyên Đà Lạt", "Lâm Đồng",
				"Xã Xuân Trường, TP. Đà Lạt, Lâm Đồng (GPS: 11.9404° N, 108.4583° E)",
				"18 ha nhà kính công nghệ cao", "Trần Quốc Bảo", "02633881001", "dalat@agritrace.vn",
				"Chuyên canh dâu tây giống Nhật và rau củ thủy canh ở độ cao 1.500m. Tọa độ GPS: 11.9404° N, 108.4583° E.", now);
		Farm farmCaudat = saveFarm("FRM-CAUDAT", "Đồi chè & Nông sản Cầu Đất", "Lâm Đồng",
				"Thôn Cầu Đất, xã Trạm Hành, TP. Đà Lạt, Lâm Đồng (GPS: 11.8608° N, 108.5678° E)",
				"25 ha đồi chè và rau ôn đới", "Lê Thị Hồng Nhung", "02633881002", "caudat@agritrace.vn",
				"Nông sản ôn đới và trà Ô Long vùng Cầu Đất độ cao 1.650m. Tọa độ GPS: 11.8608° N, 108.5678° E.", now);
		Farm farmDaklak = saveFarm("FRM-DAKLAK", "Hợp tác xã Cao Nguyên Đắk Lắk", "Đắk Lắk",
				"Xã Ea Tu, TP. Buôn Ma Thuột, Đắk Lắk (GPS: 12.6667° N, 108.0500° E)",
				"32 ha đất đỏ bazan", "Phạm Văn Hùng", "02623881003", "daklak@agritrace.vn",
				"Trồng bơ sáp, điều rang củi, nghệ vàng và mật ong hoa cà phê. Tọa độ GPS: 12.6667° N, 108.0500° E.", now);
		Farm farmSoctrang = saveFarm("FRM-SOCTRANG", "HTX Lúa Gạo ST25 Sóc Trăng", "Sóc Trăng",
				"Huyện Trần Đề, tỉnh Sóc Trăng (GPS: 9.6037° N, 105.9800° E)",
				"120 ha cánh đồng mẫu lớn", "Huỳnh Minh Tâm", "02993881004", "soctrang@agritrace.vn",
				"Canh tác luân canh lúa - tôm giống gạo ST25 chính gốc. Tọa độ GPS: 9.6037° N, 105.9800° E.", now);
		Farm farmDongthap = saveFarm("FRM-DONGTHAP", "Vườn Xoài Cao Lãnh Đồng Tháp", "Đồng Tháp",
				"Xã Mỹ Xương, huyện Cao Lãnh, Đồng Tháp (GPS: 10.4602° N, 105.6329° E)",
				"40 ha vườn trái cây phù sa", "Nguyễn Văn Sơn", "02773881005", "dongthap@agritrace.vn",
				"Vùng trồng xoài cát Chu và trái cây nhiệt đới sông Tiền. Tọa độ GPS: 10.4602° N, 105.6329° E.", now);
		Farm farmPhuquoc = saveFarm("FRM-PHUQUOC", "Vườn Tiêu & Đặc sản Phú Quốc", "Kiên Giang",
				"Xã Khu Tượng, TP. Phú Quốc, Kiên Giang (GPS: 10.2270° N, 103.9632° E)",
				"12 ha vườn tiêu hữu cơ", "Võ Thanh Hải", "02973881006", "phuquoc@agritrace.vn",
				"Vườn hồ tiêu truyền thống ủ phân hữu cơ cá cơm biển đảo. Tọa độ GPS: 10.2270° N, 103.9632° E.", now);

		// 4. Twenty Vietnamese clean-agriculture products (reusing the 5 real local JPGs)
		Map<String, Product> p = new LinkedHashMap<>();
		// Rau củ tươi (4, FRESH)
		p.put("xa-lach", saveProduct(catVeg, "Xà lách thủy canh Đà Lạt", "rau-xa-lach-thuy-canh-da-lat",
				"Lá giòn ngọt, trồng thủy canh khép kín không thuốc bảo vệ thực vật.",
				"Xà lách lô lô xanh thủy canh Đà Lạt thu hoạch lúc 5h sáng, làm mát nhanh ở 4°C giữ nguyên độ giòn.",
				"Đà Lạt, Lâm Đồng", farmDalat.getName(), "VietGAP", DeliveryGroup.FRESH, ProductStatus.ACTIVE, true, IMG_STRAWBERRY, now));
		p.put("ca-chua", saveProduct(catVeg, "Cà chua bi hữu cơ Đà Lạt", "ca-chua-bi-huu-co-da-lat",
				"Vị chua ngọt cân bằng, giàu lycopene, chín mọng tự nhiên.",
				"Cà chua bi đỏ giống Hà Lan trồng trong nhà màng cách ly côn trùng tại Đà Lạt.",
				"Đà Lạt, Lâm Đồng", farmDalat.getName(), "VietGAP, Organic", DeliveryGroup.FRESH, ProductStatus.ACTIVE, true, IMG_DRAGONFRUIT, now));
		p.put("cai-bo-xoi", saveProduct(catVeg, "Cải bó xôi Cầu Đất", "cai-bo-xoi-cau-dat",
				"Rau chân vịt lá dày, giàu sắt và vitamin tự nhiên vùng cao.",
				"Thu hoạch từ đồi Cầu Đất khí hậu mát quanh năm, rửa sơ bằng nước ozon thực phẩm.",
				"Cầu Đất, Lâm Đồng", farmCaudat.getName(), "VietGAP", DeliveryGroup.FRESH, ProductStatus.ACTIVE, false, IMG_TEA, now));
		p.put("bap-cai", saveProduct(catVeg, "Bắp cải tím Đà Lạt", ZERO_STOCK_PRODUCT_SLUG,
				"Bắp cải tím chắc búp, giàu chất chống oxy hóa anthocyanin.",
				"Sản phẩm tạm hết hàng cho đến đợt thu hoạch cuối tuần này.",
				"Đà Lạt, Lâm Đồng", farmDalat.getName(), "VietGAP", DeliveryGroup.FRESH, ProductStatus.ACTIVE, false, IMG_DRAGONFRUIT, now));

		// Trái cây (4, FRESH)
		p.put("dau-tay", saveProduct(catFruit, "Dâu tây Đà Lạt giống Nhật", "dau-tay-da-lat-giong-nhat",
				"Thơm dịu, mọng nước, trồng trên giá thể xơ dừa trong nhà kính.",
				"Dâu tây giống Nhật hái chín trên cây tại Nông trại Cao Nguyên Đà Lạt, có đầy đủ nhật ký tưới nhỏ giọt và chứng nhận VietGAP.",
				"Đà Lạt, Lâm Đồng", farmDalat.getName(), "VietGAP", DeliveryGroup.FRESH, ProductStatus.ACTIVE, true, IMG_STRAWBERRY, now));
		p.put("thanh-long", saveProduct(catFruit, "Thanh long ruột đỏ Bình Thuận", "thanh-long-ruot-do-binh-thuan",
				"Vị ngọt thanh mát, ruột đỏ đậm giàu vitamin C và chất xơ.",
				"Thanh long tuyển chọn trái đều đẹp, đóng khay chống va đập, kiểm định dư lượng trước khi xuất kho.",
				"Bình Thuận / Đồng Tháp", farmDongthap.getName(), "GlobalGAP", DeliveryGroup.FRESH, ProductStatus.ACTIVE, true, IMG_DRAGONFRUIT, now));
		p.put("xoai-cat-chu", saveProduct(catFruit, "Xoài cát Chu Cao Lãnh", "xoai-cat-chu-cao-lanh",
				"Thơm nồng, thịt mịn ít xơ, ngọt đậm đặc trưng vùng sông Tiền.",
				"Xoài bao trái ngay từ nhỏ tại HTX Cao Lãnh Đồng Tháp, thu hoạch đạt chuẩn độ Brix 15–17°.",
				"Cao Lãnh, Đồng Tháp", farmDongthap.getName(), "VietGAP, OCOP", DeliveryGroup.FRESH, ProductStatus.ACTIVE, true, IMG_MANGO, now));
		p.put("bo-sap", saveProduct(catFruit, "Bơ sáp Đắk Lắk", "bo-sap-dak-lak",
				"Cơm vàng dẻo béo, hạt nhỏ, tỷ lệ thịt cao từ đất đỏ bazan.",
				"Bơ sáp tuyển chọn từng trái chín tự nhiên, không nhúng thuốc bảo quản.",
				"Buôn Ma Thuột, Đắk Lắk", farmDaklak.getName(), "VietGAP", DeliveryGroup.FRESH, ProductStatus.ACTIVE, false, IMG_MANGO, now));

		// Gạo & ngũ cốc (4, STANDARD)
		p.put("gao-st25", saveProduct(catGrain, "Gạo ST25 Sóc Trăng chính gốc", "gao-st25-soc-trang",
				"Hạt gạo dài trắng trong, cơm dẻo thơm hương lá dứa tự nhiên.",
				"Gạo ST25 trồng theo mô hình lúa - tôm hữu cơ tại Trần Đề, Sóc Trăng, đóng túi hút chân không.",
				"Trần Đề, Sóc Trăng", farmSoctrang.getName(), "OCOP 5*, HACCP", DeliveryGroup.STANDARD, ProductStatus.ACTIVE, true, IMG_RICE, now));
		p.put("gao-lut", saveProduct(catGrain, "Gạo lứt huyết rồng Sóc Trăng", "gao-lut-huyet-rong-soc-trang",
				"Giữ nguyên lớp cám dinh dưỡng, phù hợp thực đơn ăn sạch.",
				"Gạo lứt đỏ giàu chất xơ, không tẩy trắng, sấy nhiệt thấp giữ trọn hương thơm.",
				"Trần Đề, Sóc Trăng", farmSoctrang.getName(), "VietGAP", DeliveryGroup.STANDARD, ProductStatus.ACTIVE, false, IMG_RICE, now));
		p.put("dau-nanh", saveProduct(catGrain, "Đậu nành không biến đổi gen", "dau-nanh-khong-bien-doi-gen",
				"Hạt đều, vị béo bùi tự nhiên, thích hợp nấu sữa hạt tại nhà.",
				"Canh tác luân canh vùng cao nguyên Đắk Lắk, phơi nắng tự nhiên và sàng lọc cơ học.",
				"Buôn Ma Thuột, Đắk Lắk", farmDaklak.getName(), "Organic", DeliveryGroup.STANDARD, ProductStatus.ACTIVE, false, IMG_RICE, now));
		p.put("hat-dieu", saveProduct(catGrain, "Hạt điều rang củi vỏ lụa Đắk Lắk", "hat-dieu-vo-lua-dak-lak",
				"Hạt điều cỡ lớn W240 rang củi giữ vị giòn béo truyền thống.",
				"Không chất bảo quản, không chiên dầu, đóng hộp thiếc kín khí giữ độ giòn.",
				"Đắk Lắk", farmDaklak.getName(), "HACCP, OCOP", DeliveryGroup.STANDARD, ProductStatus.ACTIVE, false, IMG_MANGO, now));

		// Gia vị Việt (4, STANDARD)
		p.put("tieu-den", saveProduct(catSpice, "Tiêu đen Phú Quốc nguyên hạt", "tieu-den-phu-quoc",
				"Hạt tiêu mẩy, cay nồng thơm đặc trưng từ đảo ngọc Phú Quốc.",
				"Thu hoạch thủ công lúc quả vừa chín tới, phơi nắng tự nhiên trên phên tre.",
				"Phú Quốc, Kiên Giang", farmPhuquoc.getName(), "OCOP, VietGAP", DeliveryGroup.STANDARD, ProductStatus.ACTIVE, true, IMG_TEA, now));
		p.put("tieu-so", saveProduct(catSpice, "Tiêu sọ Phú Quốc thượng hạng", "tieu-so-phu-quoc",
				"Hạt tiêu sọ trắng ngà, vị cay ấm thanh, thơm sâu cho món nước.",
				"Ngâm nước sạch truyền thống tách vỏ, phơi đủ nắng đảo ngọc.",
				"Phú Quốc, Kiên Giang", farmPhuquoc.getName(), "OCOP", DeliveryGroup.STANDARD, ProductStatus.ACTIVE, false, IMG_RICE, now));
		p.put("gung-say", saveProduct(catSpice, "Gừng ta Cầu Đất sấy lạnh", "gung-ta-cau-dat-say-lanh",
				"Thái lát sấy lạnh giữ trọn tinh dầu cay ấm tự nhiên.",
				"Gừng ta củ nhỏ nhiều tinh dầu trồng trên đất đồi Cầu Đất.",
				"Cầu Đất, Lâm Đồng", farmCaudat.getName(), "VietGAP", DeliveryGroup.STANDARD, ProductStatus.ACTIVE, false, IMG_MANGO, now));
		p.put("nghe-vang", saveProduct(catSpice, "Tinh bột nghệ vàng Đắk Lắk", "nghe-vang-dak-lak",
				"Hàm lượng curcumin cao, đã lọc sạch tinh dầu nóng và tạp chất.",
				"Nghệ đỏ nếp trồng trên đất bazan Đắk Lắk, nghiền và tách tinh bột khép kín.",
				"Buôn Ma Thuột, Đắk Lắk", farmDaklak.getName(), "ISO 22000", DeliveryGroup.STANDARD, ProductStatus.ACTIVE, false, IMG_MANGO, now));

		// Đặc sản vùng (4, STANDARD)
		p.put("tra-oolong", saveProduct(catSpecialty, "Trà Ô Long Cầu Đất tuyển chọn", "tra-oolong-cau-dat",
				"Búp trà 1 tôm 2 lá cuộn tròn, nước xanh vàng hậu ngọt sâu.",
				"Chế biến theo quy trình lên men bán phần truyền thống ngay tại đồi chè Cầu Đất.",
				"Cầu Đất, Lâm Đồng", farmCaudat.getName(), "VietGAP, OCOP", DeliveryGroup.STANDARD, ProductStatus.ACTIVE, true, IMG_TEA, now));
		p.put("tra-xanh", saveProduct(catSpecialty, "Trà xanh thượng hạng ướp hương", "tra-xanh-tan-cuong-dac-biet",
				"Hương cốm non thanh tao, vị chát dịu dễ uống mỗi sáng.",
				"Sao sấy bằng chảo gang kiểm soát nhiệt độ chuẩn giữ màu nước xanh trong.",
				"Cầu Đất, Lâm Đồng", farmCaudat.getName(), "VietGAP", DeliveryGroup.STANDARD, ProductStatus.ACTIVE, false, IMG_TEA, now));
		p.put("mat-ong", saveProduct(catSpecialty, "Mật ong hoa cà phê Đắk Lắk", "mat-ong-hoa-ca-phe-dak-lak",
				"Mật ong nguyên chất thu hoạch mùa hoa cà phê tháng 3.",
				"Không pha đường, không xử lý nhiệt cao, màu vàng hổ phách sánh mịn.",
				"Đắk Lắk", farmDaklak.getName(), "OCOP, VietGAP", DeliveryGroup.STANDARD, ProductStatus.ACTIVE, false, IMG_MANGO, now));
		p.put("ca-phe-inactive", saveProduct(catSpecialty, "Cà phê Robusta rang mộc mùa cũ", INACTIVE_PRODUCT_SLUG,
				"Phiên bản mùa vụ cũ đã ngừng kinh doanh (minh họa QR truy xuất).",
				"Lô cà phê mùa cũ đã ngừng bán trên gian hàng nhưng vẫn giữ trang truy xuất QR công khai cho khách hàng cũ.",
				"Đắk Lắk", farmDaklak.getName(), "VietGAP", DeliveryGroup.STANDARD, ProductStatus.INACTIVE, false, IMG_TEA, now));

		// 5. Farm certifications covering ALL 4 T21 states on FRM-DALAT (+ valid certs on other 5 farms)
		// (a) Valid ACTIVE certification covering hero strawberry harvestDate & PRODUCT scope
		saveCert(farmDalat, CertificationType.VIETGAP, "VG-DL-2026-001", "Trung tâm Kiểm nghiệm Nông nghiệp Lâm Đồng",
				today.minusDays(180), today.plusDays(365), CertificationScopeType.PRODUCT, CertificationStatus.ACTIVE,
				Set.of(), Set.of(p.get("dau-tay")), IMG_STRAWBERRY, "Chứng nhận VietGAP hợp lệ cho dâu tây Đà Lạt", null, null, now);
		// (b) Expired certification (expiryDate < harvestDate)
		saveCert(farmDalat, CertificationType.GLOBALGAP, "GG-DL-2024-EXP", "SGS Vietnam",
				today.minusDays(520), today.minusDays(45), CertificationScopeType.ALL_FARM, CertificationStatus.ACTIVE,
				Set.of(), Set.of(), null, "Đã hết hạn trước ngày thu hoạch — không hiển thị trên hộ chiếu T21", null, null, now);
		// (c) Wrong-scope certification (valid dates, scoped to Gia vị Việt instead of Trái cây)
		saveCert(farmDalat, CertificationType.ORGANIC, "ORG-DL-WRONG-SCOPE", "Control Union Vietnam",
				today.minusDays(90), today.plusDays(300), CertificationScopeType.CATEGORY, CertificationStatus.ACTIVE,
				Set.of(catSpice), Set.of(), null, "Phạm vi chỉ áp dụng cho nhóm Gia vị Việt", null, null, now);
		// (d) REVOKED certification
		saveCert(farmDalat, CertificationType.ISO_22000, "ISO-DL-REVOKED", "TUV Rheinland Vietnam",
				today.minusDays(120), today.plusDays(260), CertificationScopeType.ALL_FARM, CertificationStatus.REVOKED,
				Set.of(), Set.of(), null, "Tạm thu hồi để bổ sung hồ sơ định kỳ",
				now.minusDays(10), "Tạm thu hồi chờ tái đánh giá định kỳ", now);

		// Valid certifications for the other 5 farms
		saveCert(farmCaudat, CertificationType.VIETGAP, "VG-CD-2026-011", "Sở NN&PTNT Lâm Đồng",
				today.minusDays(150), today.plusDays(365), CertificationScopeType.ALL_FARM, CertificationStatus.ACTIVE,
				Set.of(), Set.of(), IMG_TEA, "Chứng nhận toàn vùng trồng Cầu Đất", null, null, now);
		saveCert(farmDaklak, CertificationType.ORGANIC, "ORG-DLK-2026-022", "NHOQCert",
				today.minusDays(120), today.plusDays(400), CertificationScopeType.ALL_FARM, CertificationStatus.ACTIVE,
				Set.of(), Set.of(), IMG_MANGO, "Chứng nhận hữu cơ đất đỏ bazan Đắk Lắk", null, null, now);
		saveCert(farmSoctrang, CertificationType.OCOP, "OCOP-ST-2026-033", "UBND Tỉnh Sóc Trăng",
				today.minusDays(200), today.plusDays(500), CertificationScopeType.ALL_FARM, CertificationStatus.ACTIVE,
				Set.of(), Set.of(), IMG_RICE, "Chứng nhận OCOP 5 sao gạo ST25", null, null, now);
		saveCert(farmDongthap, CertificationType.GLOBALGAP, "GG-DT-2026-044", "Bureau Veritas Vietnam",
				today.minusDays(100), today.plusDays(365), CertificationScopeType.ALL_FARM, CertificationStatus.ACTIVE,
				Set.of(), Set.of(), IMG_DRAGONFRUIT, "Chứng nhận GlobalGAP vùng trồng xoài & thanh long", null, null, now);
		saveCert(farmPhuquoc, CertificationType.HACCP, "HACCP-PQ-2026-055", "Quacert",
				today.minusDays(110), today.plusDays(365), CertificationScopeType.ALL_FARM, CertificationStatus.ACTIVE,
				Set.of(), Set.of(), IMG_TEA, "Chứng nhận HACCP chế biến hồ tiêu Phú Quốc", null, null, now);

		// 6. Exactly 36 fixed-weight SKUs (150g - 5kg)
		Map<String, ProductSku> s = new LinkedHashMap<>();
		s.put("xl-250", saveSku(p.get("xa-lach"), "XL-250G", "Gói 250g", "Gói", 29000, 35000, 250, now));
		s.put("xl-500", saveSku(p.get("xa-lach"), "XL-500G", "Gói 500g", "Gói", 54000, 65000, 500, now));
		s.put("cc-300", saveSku(p.get("ca-chua"), "CC-300G", "Hộp 300g", "Hộp", 39000, 45000, 300, now));
		s.put("cc-500", saveSku(p.get("ca-chua"), "CC-500G", "Hộp 500g", "Hộp", 62000, 72000, 500, now));
		s.put("cbx-300", saveSku(p.get("cai-bo-xoi"), "CBX-300G", "Gói 300g", "Gói", 26000, null, 300, now));
		s.put("cbx-500", saveSku(p.get("cai-bo-xoi"), "CBX-500G", "Gói 500g", "Gói", 42000, null, 500, now));
		s.put("bc-500", saveSku(p.get("bap-cai"), "BC-500G", "Bắp 500g", "Bắp", 32000, null, 500, now));
		s.put("bc-1000", saveSku(p.get("bap-cai"), "BC-1KG", "Combo 1kg", "Túi", 59000, null, 1000, now));

		s.put("dt-250", saveSku(p.get("dau-tay"), "DT-250G", "Hộp 250g", "Hộp", 99000, 120000, 250, now));
		s.put("dt-500", saveSku(p.get("dau-tay"), "DT-500G", "Hộp 500g", "Hộp", 189000, 225000, 500, now));
		s.put("tl-1000", saveSku(p.get("thanh-long"), "TL-1KG", "Khay 1kg", "Khay", 49000, 59000, 1000, now));
		s.put("tl-2000", saveSku(p.get("thanh-long"), "TL-2KG", "Thùng 2kg", "Thùng", 92000, 110000, 2000, now));
		s.put("xo-1000", saveSku(p.get("xoai-cat-chu"), "XO-1KG", "Túi 1kg", "Túi", 68000, 82000, 1000, now));
		s.put("xo-2000", saveSku(p.get("xoai-cat-chu"), "XO-2KG", "Hộp quà 2kg", "Hộp", 129000, 155000, 2000, now));
		s.put("bo-1000", saveSku(p.get("bo-sap"), "BO-1KG", "Túi 1kg", "Túi", 75000, 89000, 1000, now));
		s.put("bo-2000", saveSku(p.get("bo-sap"), "BO-2KG", "Thùng 2kg", "Thùng", 142000, 169000, 2000, now));

		s.put("st25-2000", saveSku(p.get("gao-st25"), "ST25-2KG", "Túi 2kg", "Túi", 89000, 105000, 2000, now));
		s.put("st25-5000", saveSku(p.get("gao-st25"), "ST25-5KG", "Túi 5kg", "Túi", 215000, 245000, 5000, now));
		s.put("gl-1000", saveSku(p.get("gao-lut"), "GL-1KG", "Túi 1kg", "Túi", 56000, null, 1000, now));
		s.put("gl-2000", saveSku(p.get("gao-lut"), "GL-2KG", "Túi 2kg", "Túi", 106000, 118000, 2000, now));
		s.put("dn-500", saveSku(p.get("dau-nanh"), "DN-500G", "Túi 500g", "Túi", 45000, null, 500, now));
		s.put("dn-1000", saveSku(p.get("dau-nanh"), "DN-1KG", "Túi 1kg", "Túi", 85000, null, 1000, now));
		s.put("hd-250", saveSku(p.get("hat-dieu"), "HD-250G", "Hũ 250g", "Hũ", 89000, 105000, 250, now));
		s.put("hd-500", saveSku(p.get("hat-dieu"), "HD-500G", "Hộp 500g", "Hộp", 169000, 195000, 500, now));

		s.put("td-150", saveSku(p.get("tieu-den"), "TD-150G", "Hũ 150g", "Hũ", 59000, 69000, 150, now));
		s.put("td-500", saveSku(p.get("tieu-den"), "TD-500G", "Túi 500g", "Túi", 165000, 189000, 500, now));
		s.put("ts-150", saveSku(p.get("tieu-so"), "TS-150G", "Hũ 150g", "Hũ", 79000, 92000, 150, now));
		s.put("ts-300", saveSku(p.get("tieu-so"), "TS-300G", "Túi 300g", "Túi", 149000, null, 300, now));
		s.put("gs-150", saveSku(p.get("gung-say"), "GS-150G", "Túi 150g", "Túi", 49000, null, 150, now));
		s.put("gs-300", saveSku(p.get("gung-say"), "GS-300G", "Hũ 300g", "Hũ", 92000, null, 300, now));
		s.put("nv-250", saveSku(p.get("nghe-vang"), "NV-250G", "Hũ 250g", "Hũ", 119000, 139000, 250, now));
		s.put("nv-500", saveSku(p.get("nghe-vang"), "NV-500G", "Hũ 500g", "Hũ", 225000, 259000, 500, now));

		s.put("tol-200", saveSku(p.get("tra-oolong"), "TOL-200G", "Hộp 200g", "Hộp", 149000, 175000, 200, now));
		s.put("tx-200", saveSku(p.get("tra-xanh"), "TX-200G", "Hộp 200g", "Hộp", 115000, null, 200, now));
		s.put("mo-500", saveSku(p.get("mat-ong"), "MO-500G", "Chai 500g", "Chai", 135000, 159000, 500, now));
		s.put("cp-500", saveSku(p.get("ca-phe-inactive"), "CP-500G-OLD", "Túi 500g", "Túi", 125000, null, 500, now));

		// 7. Exactly 45 batches across SAFE, NEAR_EXPIRY, EXPIRED, DISPOSED, SOLD_OUT, RECALLED
		Map<String, ProductBatch> b = new LinkedHashMap<>();
		// Hero T21 batch (SAFE)
		b.put("hero-dt", saveBatch(HERO_BATCH_CODE, HERO_QR_TOKEN, farmDalat, s.get("dt-250"),
				today.minusDays(1), today.plusDays(6), 80, 62, 2, 16, BatchStatus.SAFE,
				"Lô dâu tây mẫu cho truy xuất QR T21 (có đính chính nhật ký v1 -> v2)", null, null, now.minusDays(1)));
		// Inactive product QR demo batch (SAFE, 0 reserved)
		b.put("inactive-cp", saveBatch("AT-CP-2026-INA", INACTIVE_QR_TOKEN, farmDaklak, s.get("cp-500"),
				today.minusDays(20), today.plusDays(160), 30, 15, 0, 15, BatchStatus.SAFE,
				"Lô sản phẩm ngừng kinh doanh vẫn giữ truy xuất QR công khai", null, null, now.minusDays(20)));
		// Recalled batch demo
		b.put("recalled-cc", saveBatch("AT-CC-REC-001", RECALLED_QR_TOKEN, farmDalat, s.get("cc-300"),
				today.minusDays(4), today.plusDays(3), 40, 12, 0, 28, BatchStatus.RECALLED,
				"Lô cà chua bi minh họa cảnh báo thu hồi khẩn cấp",
				"Kiểm nghiệm độ ẩm vượt ngưỡng bảo quản nội bộ", now.minusDays(1), now.minusDays(4)));
		// Zero-stock ACTIVE product batches (SOLD_OUT)
		b.put("bc-so-1", saveBatch("AT-BC-SO-001", "QR-BAPCAI-SOLDOUT-001", farmDalat, s.get("bc-500"),
				today.minusDays(3), today.plusDays(4), 30, 0, 0, 30, BatchStatus.SOLD_OUT,
				"Đã bán hết lô bắp cải tím 500g", null, null, now.minusDays(3)));
		b.put("bc-so-2", saveBatch("AT-BC-SO-002", "QR-BAPCAI-SOLDOUT-002", farmDalat, s.get("bc-1000"),
				today.minusDays(3), today.plusDays(4), 20, 0, 0, 20, BatchStatus.SOLD_OUT,
				"Đã bán hết lô bắp cải tím 1kg", null, null, now.minusDays(3)));

		// 4 NEAR_EXPIRY batches with active Flash Sales
		b.put("fs-xl", saveBatch("AT-XL-FS-001", "QR-XALACH-FS-001", farmDalat, s.get("xl-250"),
				today.minusDays(3), today.plusDays(1), 60, 40, 2, 18, BatchStatus.NEAR_EXPIRY,
				"Lô cận hạn chạy Flash Sale rau xanh", null, null, now.minusDays(3)));
		b.put("fs-tl", saveBatch("AT-TL-FS-002", "QR-THANHLONG-FS-002", farmDongthap, s.get("tl-1000"),
				today.minusDays(4), today.plusDays(2), 55, 35, 0, 20, BatchStatus.NEAR_EXPIRY,
				"Lô cận hạn chạy Flash Sale thanh long", null, null, now.minusDays(4)));
		b.put("fs-xo", saveBatch("AT-XO-FS-003", "QR-XOAI-FS-003", farmDongthap, s.get("xo-1000"),
				today.minusDays(5), today.plusDays(1), 50, 30, 0, 20, BatchStatus.NEAR_EXPIRY,
				"Lô cận hạn chạy Flash Sale xoài cát Chu", null, null, now.minusDays(5)));
		b.put("fs-st25", saveBatch("AT-ST25-FS-004", "QR-ST25-FS-004", farmSoctrang, s.get("st25-2000"),
				today.minusDays(40), today.plusDays(5), 70, 50, 0, 20, BatchStatus.NEAR_EXPIRY,
				"Lô gạo ST25 cận hạn chạy Flash Sale", null, null, now.minusDays(40)));

		// 2 NEAR_EXPIRY batches WITHOUT Flash Sale (shows in Dashboard alerts!)
		b.put("ne-no-fs-1", saveBatch("AT-CBX-NE-001", "QR-CAIBOXOI-NE-001", farmCaudat, s.get("cbx-300"),
				today.minusDays(3), today.plusDays(1), 40, 24, 0, 16, BatchStatus.NEAR_EXPIRY,
				"Lô cải bó xôi cận hạn chưa mở Flash Sale", null, null, now.minusDays(3)));
		b.put("ne-no-fs-2", saveBatch("AT-BO-NE-002", "QR-BOSAP-NE-002", farmDaklak, s.get("bo-1000"),
				today.minusDays(4), today.plusDays(2), 35, 18, 0, 17, BatchStatus.NEAR_EXPIRY,
				"Lô bơ sáp cận hạn chưa mở Flash Sale", null, null, now.minusDays(4)));

		// 2 EXPIRED undisposed batches (shows in Dashboard alerts!)
		b.put("exp-1", saveBatch("AT-XL-EXP-001", "QR-XALACH-EXP-001", farmDalat, s.get("xl-500"),
				today.minusDays(10), today.minusDays(2), 25, 6, 0, 19, BatchStatus.EXPIRED,
				"Lô hết hạn chờ lập phiếu tiêu hủy", null, null, now.minusDays(10)));
		b.put("exp-2", saveBatch("AT-DT-EXP-002", "QR-DAUTAY-EXP-002", farmDalat, s.get("dt-500"),
				today.minusDays(12), today.minusDays(3), 20, 4, 0, 16, BatchStatus.EXPIRED,
				"Lô dâu tây hết hạn chờ xử lý", null, null, now.minusDays(12)));

		// 2 DISPOSED batches
		ProductBatch disp1 = saveBatch("AT-CC-DSP-001", "QR-CACHUA-DSP-001", farmDalat, s.get("cc-500"),
				today.minusDays(18), today.minusDays(6), 30, 0, 0, 25, BatchStatus.DISPOSED,
				"Đã tiêu hủy phần tồn hết hạn", null, null, now.minusDays(18));
		disp1.setDisposedAt(now.minusDays(5));
		productBatchRepository.save(disp1);
		b.put("disp-1", disp1);

		ProductBatch disp2 = saveBatch("AT-TL-DSP-002", "QR-THANHLONG-DSP-002", farmDongthap, s.get("tl-2000"),
				today.minusDays(22), today.minusDays(8), 24, 0, 0, 20, BatchStatus.DISPOSED,
				"Đã tiêu hủy phần dập nát sau kiểm kê", null, null, now.minusDays(22));
		disp2.setDisposedAt(now.minusDays(3));
		productBatchRepository.save(disp2);
		b.put("disp-2", disp2);

		// 30 SAFE batches covering every other active SKU (total = 15 + 30 = 45 batches!)
		b.put("safe-xl250", saveBatch("AT-XL-2026-01", "QR-XALACH-250-01", farmDalat, s.get("xl-250"),
				today.minusDays(1), today.plusDays(6), 90, 72, 1, 17, BatchStatus.SAFE, null, null, null, now.minusDays(1)));
		b.put("safe-xl500", saveBatch("AT-XL-2026-02", "QR-XALACH-500-01", farmDalat, s.get("xl-500"),
				today.minusDays(1), today.plusDays(7), 70, 58, 0, 12, BatchStatus.SAFE, null, null, null, now.minusDays(1)));
		b.put("safe-cc300", saveBatch("AT-CC-2026-01", "QR-CACHUA-300-01", farmDalat, s.get("cc-300"),
				today.minusDays(1), today.plusDays(8), 85, 68, 0, 17, BatchStatus.SAFE, null, null, null, now.minusDays(1)));
		b.put("safe-cc500", saveBatch("AT-CC-2026-02", "QR-CACHUA-500-01", farmDalat, s.get("cc-500"),
				today.minusDays(1), today.plusDays(9), 65, 52, 0, 13, BatchStatus.SAFE, null, null, null, now.minusDays(1)));
		b.put("safe-cbx300", saveBatch("AT-CBX-2026-01", "QR-CBX-300-01", farmCaudat, s.get("cbx-300"),
				today.minusDays(1), today.plusDays(6), 60, 48, 0, 12, BatchStatus.SAFE, null, null, null, now.minusDays(1)));
		b.put("safe-cbx500", saveBatch("AT-CBX-2026-02", "QR-CBX-500-01", farmCaudat, s.get("cbx-500"),
				today.minusDays(1), today.plusDays(6), 55, 45, 0, 10, BatchStatus.SAFE, null, null, null, now.minusDays(1)));
		b.put("safe-dt500", saveBatch("AT-DT-2026-02", "QR-DAUTAY-500-01", farmDalat, s.get("dt-500"),
				today.minusDays(1), today.plusDays(6), 60, 46, 0, 14, BatchStatus.SAFE, null, null, null, now.minusDays(1)));
		b.put("safe-tl1", saveBatch("AT-TL-2026-01", "QR-THANHLONG-1K-01", farmDongthap, s.get("tl-1000"),
				today.minusDays(2), today.plusDays(9), 90, 74, 0, 16, BatchStatus.SAFE, null, null, null, now.minusDays(2)));
		b.put("safe-tl2", saveBatch("AT-TL-2026-02", "QR-THANHLONG-2K-01", farmDongthap, s.get("tl-2000"),
				today.minusDays(2), today.plusDays(10), 60, 49, 0, 11, BatchStatus.SAFE, null, null, null, now.minusDays(2)));
		b.put("safe-xo1", saveBatch("AT-XO-2026-01", "QR-XOAI-1K-01", farmDongthap, s.get("xo-1000"),
				today.minusDays(2), today.plusDays(8), 80, 65, 1, 14, BatchStatus.SAFE, null, null, null, now.minusDays(2)));
		b.put("safe-xo2", saveBatch("AT-XO-2026-02", "QR-XOAI-2K-01", farmDongthap, s.get("xo-2000"),
				today.minusDays(2), today.plusDays(9), 50, 40, 0, 10, BatchStatus.SAFE, null, null, null, now.minusDays(2)));
		b.put("safe-bo1", saveBatch("AT-BO-2026-01", "QR-BO-1K-01", farmDaklak, s.get("bo-1000"),
				today.minusDays(2), today.plusDays(7), 70, 56, 0, 14, BatchStatus.SAFE, null, null, null, now.minusDays(2)));
		b.put("safe-bo2", saveBatch("AT-BO-2026-02", "QR-BO-2K-01", farmDaklak, s.get("bo-2000"),
				today.minusDays(2), today.plusDays(7), 45, 36, 0, 9, BatchStatus.SAFE, null, null, null, now.minusDays(2)));
		b.put("safe-st25-2", saveBatch("AT-ST25-2026-01", "QR-ST25-2K-01", farmSoctrang, s.get("st25-2000"),
				today.minusDays(10), today.plusDays(170), 120, 98, 1, 21, BatchStatus.SAFE, null, null, null, now.minusDays(10)));
		b.put("safe-st25-5", saveBatch("AT-ST25-2026-02", "QR-ST25-5K-01", farmSoctrang, s.get("st25-5000"),
				today.minusDays(10), today.plusDays(170), 80, 66, 0, 14, BatchStatus.SAFE, null, null, null, now.minusDays(10)));
		b.put("safe-gl1", saveBatch("AT-GL-2026-01", "QR-GAOLUT-1K-01", farmSoctrang, s.get("gl-1000"),
				today.minusDays(12), today.plusDays(160), 90, 75, 0, 15, BatchStatus.SAFE, null, null, null, now.minusDays(12)));
		b.put("safe-gl2", saveBatch("AT-GL-2026-02", "QR-GAOLUT-2K-01", farmSoctrang, s.get("gl-2000"),
				today.minusDays(12), today.plusDays(160), 60, 50, 0, 10, BatchStatus.SAFE, null, null, null, now.minusDays(12)));
		b.put("safe-dn500", saveBatch("AT-DN-2026-01", "QR-DAUNANH-500-01", farmDaklak, s.get("dn-500"),
				today.minusDays(14), today.plusDays(200), 80, 68, 0, 12, BatchStatus.SAFE, null, null, null, now.minusDays(14)));
		b.put("safe-dn1000", saveBatch("AT-DN-2026-02", "QR-DAUNANH-1K-01", farmDaklak, s.get("dn-1000"),
				today.minusDays(14), today.plusDays(200), 60, 49, 0, 11, BatchStatus.SAFE, null, null, null, now.minusDays(14)));
		b.put("safe-hd250", saveBatch("AT-HD-2026-01", "QR-HATDIEU-250-01", farmDaklak, s.get("hd-250"),
				today.minusDays(8), today.plusDays(150), 90, 77, 0, 13, BatchStatus.SAFE, null, null, null, now.minusDays(8)));
		b.put("safe-hd500", saveBatch("AT-HD-2026-02", "QR-HATDIEU-500-01", farmDaklak, s.get("hd-500"),
				today.minusDays(8), today.plusDays(150), 60, 51, 0, 9, BatchStatus.SAFE, null, null, null, now.minusDays(8)));
		b.put("safe-td150", saveBatch("AT-TD-2026-01", "QR-TIEUDEN-150-01", farmPhuquoc, s.get("td-150"),
				today.minusDays(15), today.plusDays(300), 110, 92, 0, 18, BatchStatus.SAFE, null, null, null, now.minusDays(15)));
		b.put("safe-td500", saveBatch("AT-TD-2026-02", "QR-TIEUDEN-500-01", farmPhuquoc, s.get("td-500"),
				today.minusDays(15), today.plusDays(300), 70, 59, 0, 11, BatchStatus.SAFE, null, null, null, now.minusDays(15)));
		b.put("safe-ts150", saveBatch("AT-TS-2026-01", "QR-TIEUSO-150-01", farmPhuquoc, s.get("ts-150"),
				today.minusDays(18), today.plusDays(280), 80, 67, 0, 13, BatchStatus.SAFE, null, null, null, now.minusDays(18)));
		b.put("safe-ts300", saveBatch("AT-TS-2026-02", "QR-TIEUSO-300-01", farmPhuquoc, s.get("ts-300"),
				today.minusDays(18), today.plusDays(280), 55, 46, 0, 9, BatchStatus.SAFE, null, null, null, now.minusDays(18)));
		b.put("safe-gs150", saveBatch("AT-GS-2026-01", "QR-GUNG-150-01", farmCaudat, s.get("gs-150"),
				today.minusDays(10), today.plusDays(220), 75, 64, 0, 11, BatchStatus.SAFE, null, null, null, now.minusDays(10)));
		b.put("safe-gs300", saveBatch("AT-GS-2026-02", "QR-GUNG-300-01", farmCaudat, s.get("gs-300"),
				today.minusDays(10), today.plusDays(220), 50, 42, 0, 8, BatchStatus.SAFE, null, null, null, now.minusDays(10)));
		b.put("safe-nv250", saveBatch("AT-NV-2026-01", "QR-NGHE-250-01", farmDaklak, s.get("nv-250"),
				today.minusDays(11), today.plusDays(260), 80, 68, 0, 12, BatchStatus.SAFE, null, null, null, now.minusDays(11)));
		b.put("safe-tol", saveBatch("AT-TOL-2026-01", "QR-TRAOOLONG-200-01", farmCaudat, s.get("tol-200"),
				today.minusDays(9), today.plusDays(320), 95, 79, 0, 16, BatchStatus.SAFE, null, null, null, now.minusDays(9)));
		b.put("safe-tx", saveBatch("AT-TX-2026-01", "QR-TRAXANH-200-01", farmCaudat, s.get("tx-200"),
				today.minusDays(9), today.plusDays(300), 80, 67, 0, 13, BatchStatus.SAFE, null, null, null, now.minusDays(9)));

		// 8. Append-only cultivation logs including a v1 -> v2 correction on hero T21 batch
		ProductBatch heroBatch = b.get("hero-dt");
		saveLog(heroBatch, "LOG-DT-001-SEED", 1, CultivationStage.SEEDING, today.minusDays(45),
				"Gieo trồng giống dâu tây Nhật trên giá thể xơ dừa đã xử lý sạch trong nhà kính khu A2.", null, null, null, admin, now.minusDays(45));
		CultivationLog v1 = saveLog(heroBatch, "LOG-DT-001-WATER", 1, CultivationStage.WATERING, today.minusDays(20),
				"Tưới nhỏ giọt 300ml/gốc lúc 06:30 sáng.", null, null, null, admin, now.minusDays(20));
		CultivationLog v2 = saveLog(heroBatch, "LOG-DT-001-WATER", 2, CultivationStage.WATERING, today.minusDays(20),
				"Tưới nhỏ giọt 250ml/gốc lúc 06:30 sáng theo cảm biến độ ẩm.",
				"Đính chính lưu lượng tưới nhỏ giọt theo nhật ký cảm biến", null, null, admin, now.minusDays(19));
		v1.setSupersededById(v2.getId());
		cultivationLogRepository.save(v1);
		saveLog(heroBatch, "LOG-DT-001-HARVEST", 1, CultivationStage.HARVESTING, today.minusDays(1),
				"Thu hoạch thủ công lúc 05:30 sáng khi quả đạt độ chín 90%, loại bỏ quả dập.", null, null, null, admin, now.minusDays(1));
		saveLog(heroBatch, "LOG-DT-001-PACK", 1, CultivationStage.PACKAGING, today,
				"Đóng hộp PET thông khí 250g, làm lạnh sơ bộ ở 4°C và dán tem QR lô AT-DT-2026-001.", null, null, null, admin, now);

		// Supporting cultivation logs on other key batches
		saveLog(b.get("safe-st25-2"), "LOG-ST25-01-SEED", 1, CultivationStage.SEEDING, today.minusDays(120),
				"Xuống giống lúa ST25 nguyên chủng trên ruộng luân canh tôm sinh thái.", null, null, null, admin, now.minusDays(120));
		saveLog(b.get("safe-st25-2"), "LOG-ST25-01-HARV", 1, CultivationStage.HARVESTING, today.minusDays(10),
				"Thu hoạch và sấy mát giữ mùi thơm lá dứa đặc trưng, đóng túi hút chân không.", null, null, null, admin, now.minusDays(10));
		saveLog(b.get("safe-xo1"), "LOG-XO-01-FERT", 1, CultivationStage.FERTILIZING, today.minusDays(35),
				"Bón phân hữu cơ vi sinh và bao trái chống ruồi vàng.", null, null, null, admin, now.minusDays(35));
		saveLog(b.get("safe-xo1"), "LOG-XO-01-HARV", 1, CultivationStage.HARVESTING, today.minusDays(2),
				"Thu hoạch xoài đạt độ đường chuẩn 16° Brix.", null, null, null, admin, now.minusDays(2));
		saveLog(b.get("safe-tol"), "LOG-TOL-01-PACK", 1, CultivationStage.PACKAGING, today.minusDays(9),
				"Sao diệt men, vo viên sấy khô và hút chân không giữ hương Ô Long.", null, null, null, admin, now.minusDays(9));
		saveLog(b.get("safe-td150"), "LOG-TD-01-HARV", 1, CultivationStage.HARVESTING, today.minusDays(15),
				"Hái tiêu chín đỏ rải rác, phơi nắng tự nhiên 5 ngày trên phên tre.", null, null, null, admin, now.minusDays(15));
		saveLog(b.get("inactive-cp"), "LOG-CP-01-STOR", 1, CultivationStage.STORAGE, today.minusDays(20),
				"Lưu kho mẫu mùa cũ phục vụ tra cứu QR lịch sử cho khách hàng.", null, null, null, admin, now.minusDays(20));
		saveLog(b.get("recalled-cc"), "LOG-CC-REC-01", 1, CultivationStage.STORAGE, today.minusDays(2),
				"Phát hiện độ ẩm kho mát lệch ngưỡng trong ca đêm — kích hoạt thu hồi lô.", null, null, null, admin, now.minusDays(2));

		// Ensure every remaining curated batch also has a baseline harvesting cultivation log
		Set<String> batchesWithCustomLogs = Set.of(
				"hero-dt", "safe-st25-2", "safe-xo1", "safe-tol", "safe-td150", "inactive-cp", "recalled-cc"
		);
		List<CultivationLog> defaultBatchLogs = new ArrayList<>();
		for (Map.Entry<String, ProductBatch> entry : b.entrySet()) {
			if (batchesWithCustomLogs.contains(entry.getKey())) {
				continue;
			}
			ProductBatch batch = entry.getValue();
			defaultBatchLogs.add(CultivationLog.builder()
					.batch(batch)
					.logGroupId("LOG-" + batch.getBatchCode() + "-HARV")
					.version(1)
					.stage(CultivationStage.HARVESTING)
					.activityDate(batch.getHarvestDate())
					.description("Thu hoạch và nhập kho lô " + batch.getBatchCode() + " theo quy trình AgriTrace.")
					.recordedById(admin.getId())
					.recordedByEmail(admin.getEmail())
					.createdAt(batch.getCreatedAt())
					.build());
		}
		cultivationLogRepository.saveAll(defaultBatchLogs);

		// 9. Four active Flash Sale campaigns on NEAR_EXPIRY batches
		FlashSaleCampaign fs1 = saveFlashSale(b.get("fs-xl"), "Giải cứu xà lách thủy canh tươi sáng",
				30, 20000, 20, 2, 6, 3, now.minusHours(2), now.plusHours(22), now);
		FlashSaleCampaign fs2 = saveFlashSale(b.get("fs-tl"), "Flash Sale thanh long ruột đỏ ngọt mát",
				25, 36000, 18, 0, 5, 3, now.minusHours(2), now.plusHours(22), now);
		FlashSaleCampaign fs3 = saveFlashSale(b.get("fs-xo"), "Ưu đãi xoài cát Chu chín cây trong ngày",
				35, 44000, 16, 0, 4, 2, now.minusHours(2), now.plusHours(22), now);
		FlashSaleCampaign fs4 = saveFlashSale(b.get("fs-st25"), "Trợ giá gạo ST25 Sóc Trăng lô cận hạn",
				20, 71000, 25, 0, 8, 2, now.minusHours(2), now.plusHours(22), now);

		// 10. Two InventoryAdjustments (DAMAGED + EXPIRED_DISPOSED for KPI-006)
		saveAdjustment("ADJ-SEED-001", b.get("disp-2"), AdjustmentReason.DAMAGED, -4, 4, 0,
				"4 thùng thanh long dập nát khi vận chuyển nội bộ", null, admin, now.minusDays(3));
		saveAdjustment("ADJ-SEED-002", b.get("disp-1"), AdjustmentReason.EXPIRED_DISPOSED, -5, 5, 0,
				"Tiêu hủy 5 hộp cà chua bi quá hạn bảo quản", null, admin, now.minusDays(5));

		// 11. Sample orders across ALL lifecycle states (14 orders)
		// 4 COMPLETED (including 1 FLASH_SALE order for KPI-005)
		Order ordComp1 = createOrder(customer, "ORD-DEMO-001", OrderStatus.COMPLETED, PaymentMethod.COD, PaymentStatus.PAID,
				DeliveryMode.FRESH_SAME_DAY, ShipmentStatus.DELIVERED, 25000, now.minusDays(22), now.minusDays(21),
				true, false, null, "Giao giờ hành chính");
		addOrderLine(ordComp1, s.get("dt-250"), b.get("hero-dt"), SaleType.REGULAR, null, 2, 99000, AllocationStatus.ISSUED, now.minusDays(22));
		addOrderLine(ordComp1, s.get("st25-2000"), b.get("safe-st25-2"), SaleType.REGULAR, null, 1, 89000, AllocationStatus.ISSUED, now.minusDays(22));
		finalizeAndSaveOrder(ordComp1);

		Order ordComp2 = createOrder(customer, "ORD-DEMO-002", OrderStatus.COMPLETED, PaymentMethod.VNPAY, PaymentStatus.PAID,
				DeliveryMode.STANDARD_GHN, ShipmentStatus.DELIVERED, 30000, now.minusDays(16), now.minusDays(15),
				true, false, null, "Khách nhận hàng tại cổng");
		addOrderLine(ordComp2, s.get("tol-200"), b.get("safe-tol"), SaleType.REGULAR, null, 1, 149000, AllocationStatus.ISSUED, now.minusDays(16));
		addOrderLine(ordComp2, s.get("td-150"), b.get("safe-td150"), SaleType.REGULAR, null, 2, 59000, AllocationStatus.ISSUED, now.minusDays(16));
		finalizeAndSaveOrder(ordComp2);
		savePaymentTxn(ordComp2, "VNP-PAID-DEMO-001", PaymentTransactionStatus.PAID, "14820911", "NCB", "00", "00",
				0, null, now.minusDays(16), now.minusDays(16));

		Order ordComp3 = createOrder(customer, "ORD-DEMO-003", OrderStatus.COMPLETED, PaymentMethod.COD, PaymentStatus.PAID,
				DeliveryMode.FRESH_SAME_DAY, ShipmentStatus.DELIVERED, 0, now.minusDays(9), now.minusDays(8),
				true, false, null, "Đơn có sản phẩm Flash Sale");
		addOrderLine(ordComp3, s.get("xl-250"), b.get("fs-xl"), SaleType.FLASH_SALE, fs1, 2, 20000, AllocationStatus.ISSUED, now.minusDays(9));
		addOrderLine(ordComp3, s.get("st25-5000"), b.get("safe-st25-5"), SaleType.REGULAR, null, 2, 215000, AllocationStatus.ISSUED, now.minusDays(9));
		finalizeAndSaveOrder(ordComp3);

		Order ordComp4 = createOrder(customer, "ORD-DEMO-004", OrderStatus.COMPLETED, PaymentMethod.VNPAY, PaymentStatus.PAID,
				DeliveryMode.WAREHOUSE_PICKUP, ShipmentStatus.DELIVERED, 0, now.minusDays(4), now.minusDays(4),
				true, false, null, "Khách nhận trực tiếp tại kho TP.HCM");
		addOrderLine(ordComp4, s.get("xo-1000"), b.get("safe-xo1"), SaleType.REGULAR, null, 2, 68000, AllocationStatus.ISSUED, now.minusDays(4));
		addOrderLine(ordComp4, s.get("tl-1000"), b.get("safe-tl1"), SaleType.REGULAR, null, 1, 49000, AllocationStatus.ISSUED, now.minusDays(4));
		finalizeAndSaveOrder(ordComp4);
		savePaymentTxn(ordComp4, "VNP-PAID-DEMO-002", PaymentTransactionStatus.PAID, "14820912", "VNPAYQR", "00", "00",
				0, null, now.minusDays(4), now.minusDays(4));

		// SHIPPING
		Order ordShip = createOrder(customer, "ORD-DEMO-005", OrderStatus.SHIPPING, PaymentMethod.VNPAY, PaymentStatus.PAID,
				DeliveryMode.STANDARD_GHN, ShipmentStatus.DELIVERING, 28000, now.minusDays(2), null,
				true, false, null, "Đang giao bởi GHN");
		addOrderLine(ordShip, s.get("hd-500"), b.get("safe-hd500"), SaleType.REGULAR, null, 1, 169000, AllocationStatus.ISSUED, now.minusDays(2));
		ordShip.setShippedAt(now.minusHours(12));
		finalizeAndSaveOrder(ordShip);
		savePaymentTxn(ordShip, "VNP-PAID-DEMO-003", PaymentTransactionStatus.PAID, "14820913", "NCB", "00", "00",
				0, null, now.minusDays(2), now.minusDays(2));

		// PACKED
		Order ordPacked = createOrder(customer, "ORD-DEMO-006", OrderStatus.PACKED, PaymentMethod.COD, PaymentStatus.UNPAID,
				DeliveryMode.FRESH_SAME_DAY, ShipmentStatus.READY_TO_PICK, 25000, now.minusDays(1), null,
				false, false, null, "Đã đóng gói chờ lấy hàng");
		addOrderLine(ordPacked, s.get("xl-250"), b.get("safe-xl250"), SaleType.REGULAR, null, 1, 29000, AllocationStatus.RESERVED, now.minusDays(1));
		ordPacked.setPackedAt(now.minusHours(4));
		finalizeAndSaveOrder(ordPacked);

		// PACKING
		Order ordPacking = createOrder(customer, "ORD-DEMO-007", OrderStatus.PACKING, PaymentMethod.VNPAY, PaymentStatus.PAID,
				DeliveryMode.FRESH_SAME_DAY, ShipmentStatus.NOT_CREATED, 20000, now.minusHours(10), null,
				false, false, null, "Đang soạn lô tươi sống");
		addOrderLine(ordPacking, s.get("xo-1000"), b.get("safe-xo1"), SaleType.REGULAR, null, 1, 68000, AllocationStatus.RESERVED, now.minusHours(10));
		ordPacking.setPackingStartedAt(now.minusHours(2));
		finalizeAndSaveOrder(ordPacking);
		savePaymentTxn(ordPacking, "VNP-PAID-DEMO-004", PaymentTransactionStatus.PAID, "14820914", "NCB", "00", "00",
				0, null, now.minusHours(10), now.minusHours(10));

		// 2 CONFIRMED
		Order ordConf1 = createOrder(customer, "ORD-DEMO-008", OrderStatus.CONFIRMED, PaymentMethod.VNPAY, PaymentStatus.PAID,
				DeliveryMode.FRESH_SAME_DAY, ShipmentStatus.NOT_CREATED, 20000, now.minusHours(6), null,
				false, false, null, "Đã thanh toán VNPay");
		addOrderLine(ordConf1, s.get("dt-250"), b.get("hero-dt"), SaleType.REGULAR, null, 1, 99000, AllocationStatus.RESERVED, now.minusHours(6));
		ordConf1.setConfirmedAt(now.minusHours(5));
		finalizeAndSaveOrder(ordConf1);
		savePaymentTxn(ordConf1, "VNP-PAID-DEMO-005", PaymentTransactionStatus.PAID, "14820915", "NCB", "00", "00",
				0, null, now.minusHours(6), now.minusHours(6));

		Order ordConf2 = createOrder(customer, "ORD-DEMO-009", OrderStatus.CONFIRMED, PaymentMethod.COD, PaymentStatus.UNPAID,
				DeliveryMode.STANDARD_GHN, ShipmentStatus.NOT_CREATED, 28000, now.minusHours(5), null,
				false, false, null, "Chờ đóng gói");
		addOrderLine(ordConf2, s.get("st25-2000"), b.get("safe-st25-2"), SaleType.REGULAR, null, 1, 89000, AllocationStatus.RESERVED, now.minusHours(5));
		ordConf2.setConfirmedAt(now.minusHours(4));
		finalizeAndSaveOrder(ordConf2);

		// 2 PENDING (1 COD + 1 VNPay with INITIATED txn SIM_PAID for T22 QueryDR sweep demo)
		Order ordPendCod = createOrder(customer, "ORD-DEMO-010", OrderStatus.PENDING, PaymentMethod.COD, PaymentStatus.UNPAID,
				DeliveryMode.WAREHOUSE_PICKUP, ShipmentStatus.NOT_CREATED, 0, now.minusHours(1), null,
				false, false, null, "Chờ xác nhận đơn COD");
		addOrderLine(ordPendCod, s.get("xl-250"), b.get("fs-xl"), SaleType.FLASH_SALE, fs1, 2, 20000, AllocationStatus.RESERVED, now.minusHours(1));
		finalizeAndSaveOrder(ordPendCod);

		Order ordPendVnp = createOrder(customer, "ORD-DEMO-011", OrderStatus.PENDING, PaymentMethod.VNPAY, PaymentStatus.PENDING,
				DeliveryMode.FRESH_SAME_DAY, ShipmentStatus.NOT_CREATED, 20000, now.minusMinutes(30), null,
				false, false, null, "SIM_PAID - Đơn chờ đối soát QueryDR T22");
		ordPendVnp.setPaymentExpiresAt(now.minusMinutes(15));
		addOrderLine(ordPendVnp, s.get("dt-250"), b.get("hero-dt"), SaleType.REGULAR, null, 1, 99000, AllocationStatus.RESERVED, now.minusMinutes(30));
		finalizeAndSaveOrder(ordPendVnp);
		savePaymentTxn(ordPendVnp, PENDING_QUERYDR_TXN_REF, PaymentTransactionStatus.INITIATED, null, null, null, null,
				0, "SIM_PAID", now.minusMinutes(30), now.minusMinutes(30));

		// CANCELLED
		Order ordCancel = createOrder(customer, "ORD-DEMO-012", OrderStatus.CANCELLED, PaymentMethod.COD, PaymentStatus.UNPAID,
				DeliveryMode.STANDARD_GHN, ShipmentStatus.CANCELLED, 28000, now.minusDays(7), null,
				false, true, null, "Khách đổi ý trước khi đóng gói");
		ordCancel.setCancelledAt(now.minusDays(7).plusHours(1));
		ordCancel.setCancelReason("Khách yêu cầu đổi sản phẩm khác");
		addOrderLine(ordCancel, s.get("tx-200"), b.get("safe-tx"), SaleType.REGULAR, null, 1, 115000, AllocationStatus.RELEASED, now.minusDays(7));
		finalizeAndSaveOrder(ordCancel);

		// FAILED (DELIVERY_FAILED with stockDeducted=true for KPI-006)
		Order ordFailDeliv = createOrder(customer, "ORD-DEMO-013", OrderStatus.FAILED, PaymentMethod.COD, PaymentStatus.UNPAID,
				DeliveryMode.FRESH_SAME_DAY, ShipmentStatus.DELIVERY_FAILED, 25000, now.minusDays(3), null,
				true, false, DeliveryFailReason.GOODS_DAMAGED, "Hàng tươi sống bị dập khi giao");
		ordFailDeliv.setFailedAt(now.minusDays(2));
		ordFailDeliv.setDeliveryFailNote("Thùng giữ nhiệt va đập mạnh trên tuyến giao");
		addOrderLine(ordFailDeliv, s.get("cc-300"), b.get("safe-cc300"), SaleType.REGULAR, null, 2, 39000, AllocationStatus.DAMAGED_WRITTEN_OFF, now.minusDays(3));
		finalizeAndSaveOrder(ordFailDeliv);

		// FAILED (VNPay NEEDS_RECONCILIATION — immediately visible on /admin/doi-soat & Dashboard Alerts)
		Order ordRecon = createOrder(customer, "ORD-DEMO-014", OrderStatus.FAILED, PaymentMethod.VNPAY, PaymentStatus.FAILED,
				DeliveryMode.STANDARD_GHN, ShipmentStatus.CANCELLED, 30000, now.minusDays(1), null,
				false, true, null, "SIM_NETWORK_ERROR - Quá thời gian QueryDR lần 2");
		ordRecon.setFailedAt(now.minusDays(1).plusMinutes(30));
		addOrderLine(ordRecon, s.get("nv-250"), b.get("safe-nv250"), SaleType.REGULAR, null, 1, 119000, AllocationStatus.RELEASED, now.minusDays(1));
		finalizeAndSaveOrder(ordRecon);
		savePaymentTxn(ordRecon, RECON_DEMO_TXN_REF, PaymentTransactionStatus.NEEDS_RECONCILIATION, null, null, null, null,
				2, "SIM_NETWORK_ERROR: Quá thời gian chờ phản hồi QueryDR sau 2 lần thử", now.minusDays(1), now.minusDays(1).plusMinutes(26));

		log.info("DataSeeder: seeded curated default dataset (2 users, 5 categories, 6 farms, {} products, {} SKUs, {} batches, {} orders).",
				productRepository.count(), productSkuRepository.count(), productBatchRepository.count(), orderRepository.count());
	}

	/**
	 * Deterministic load-test dataset generator topping up to 70 products, 180 batches,
	 * and 400 orders spread across the last 6 months. Fully idempotent.
	 */
	@Transactional
	public void seedLoadDatasetIfNeeded() {
		systemSettingsService.ensureDefaults();
		seedIfEmpty();

		long existingProducts = productRepository.count();
		long existingBatches = productBatchRepository.count();
		long existingOrders = orderRepository.count();

		if (existingProducts >= LOAD_TARGET_PRODUCTS
				&& existingBatches >= LOAD_TARGET_BATCHES
				&& existingOrders >= LOAD_TARGET_ORDERS) {
			log.debug("DataSeeder: load dataset already present ({}/{}/{}).",
					existingProducts, existingBatches, existingOrders);
			return;
		}

		LocalDateTime now = LocalDateTime.now(clock);
		LocalDate today = now.toLocalDate();
		Random rng = new Random(20260420L);

		List<Category> categories = categoryRepository.findAll();
		List<Farm> farms = farmRepository.findAll();
		User admin = userRepository.findByEmailIgnoreCase(ADMIN_EMAIL)
				.orElseGet(() -> userRepository.findAll().get(0));
		User customer = userRepository.findByEmailIgnoreCase(USER_EMAIL)
				.orElseGet(() -> userRepository.findAll().get(0));
		String[] images = { IMG_STRAWBERRY, IMG_DRAGONFRUIT, IMG_MANGO, IMG_RICE, IMG_TEA };
		String[] regions = { "Đà Lạt", "Cầu Đất", "Đắk Lắk", "Sóc Trăng", "Đồng Tháp", "Phú Quốc" };

		// Top up products to 70 (1 SKU per added product)
		if (existingProducts < LOAD_TARGET_PRODUCTS) {
			int toAdd = (int) (LOAD_TARGET_PRODUCTS - existingProducts);
			List<Product> newProducts = new ArrayList<>(toAdd);
			List<ProductSku> newSkus = new ArrayList<>(toAdd);
			List<ProductImage> newImages = new ArrayList<>(toAdd);

			for (int i = 0; i < toAdd; i++) {
				int idx = (int) existingProducts + i + 1;
				Category cat = categories.get(i % categories.size());
				Farm farm = farms.get(i % farms.size());
				DeliveryGroup group = (i % 2 == 0) ? DeliveryGroup.FRESH : DeliveryGroup.STANDARD;
				String img = images[i % images.length];
				String slug = String.format("load-nong-san-%03d", idx);
				if (productRepository.existsBySlug(slug)) {
					continue;
				}
				Product prod = productRepository.save(Product.builder()
						.category(cat)
						.name("Nông sản sạch tuyển chọn #" + idx + " " + regions[i % regions.length])
						.slug(slug)
						.shortDescription("Sản phẩm dữ liệu kiểm thử tải NFR lô " + idx)
						.description("Sản phẩm nông nghiệp sạch chuẩn hóa cho kiểm thử hiệu năng catalog và dashboard.")
						.origin(regions[i % regions.length])
						.farmName(farm.getName())
						.certifications(i % 3 == 0 ? "VietGAP" : "OCOP")
						.deliveryGroup(group)
						.status(ProductStatus.ACTIVE)
						.featured(false)
						.primaryImageUrl(img)
						.createdAt(now.minusDays(180 - (i % 90)))
						.updatedAt(now)
						.build());
				newProducts.add(prod);

				int weight = (i % 3 == 0) ? 500 : ((i % 3 == 1) ? 1000 : 250);
				long price = 35000L + (rng.nextInt(18) * 10000L);
				newSkus.add(ProductSku.builder()
						.product(prod)
						.skuCode(String.format("LOAD-SKU-%03d", idx))
						.variantName("Gói " + weight + "g")
						.unit("Gói")
						.priceVnd(price)
						.compareAtPriceVnd(price + 10000L)
						.weightGrams(weight)
						.active(true)
						.createdAt(now.minusDays(180 - (i % 90)))
						.updatedAt(now)
						.build());
				newImages.add(ProductImage.builder()
						.product(prod)
						.imageUrl(img)
						.altText(prod.getName())
						.primaryImage(true)
						.sortOrder(0)
						.createdAt(now)
						.build());
			}
			productSkuRepository.saveAll(newSkus);
			productImageRepository.saveAll(newImages);
			log.info("DataSeeder: added {} load-test products.", newProducts.size());
		}

		List<ProductSku> allSkus = productSkuRepository.findAll().stream()
				.filter(ProductSku::isActive)
				.toList();

		// Top up batches to 180
		existingBatches = productBatchRepository.count();
		if (existingBatches < LOAD_TARGET_BATCHES) {
			int toAdd = (int) (LOAD_TARGET_BATCHES - existingBatches);
			List<ProductBatch> newBatches = new ArrayList<>(toAdd);
			for (int i = 0; i < toAdd; i++) {
				int idx = (int) existingBatches + i + 1;
				String code = String.format("LOAD-LOT-%04d", idx);
				if (productBatchRepository.existsByBatchCode(code)) {
					continue;
				}
				ProductSku sku = allSkus.get(i % allSkus.size());
				Farm farm = farms.get(i % farms.size());
				boolean isFresh = sku.getProduct().getDeliveryGroup() == DeliveryGroup.FRESH;

				BatchStatus status;
				LocalDate harvest;
				LocalDate expiry;
				LocalDateTime disposedAt = null;
				int received = 60 + rng.nextInt(60);
				int onHand;
				int issued;
				if (i % 15 == 0) {
					status = BatchStatus.EXPIRED;
					expiry = today.minusDays(2 + rng.nextInt(10));
					harvest = expiry.minusDays(isFresh ? (5 + rng.nextInt(4)) : (30 + rng.nextInt(60)));
					onHand = 3 + rng.nextInt(8);
					issued = received - onHand;
				} else if (i % 12 == 0) {
					status = BatchStatus.DISPOSED;
					expiry = today.minusDays(10 + rng.nextInt(20));
					harvest = expiry.minusDays(isFresh ? (5 + rng.nextInt(4)) : (30 + rng.nextInt(60)));
					onHand = 0;
					issued = received - 5;
					LocalDateTime candidateDisposed = expiry.plusDays(1).atStartOfDay().plusHours(10);
					disposedAt = candidateDisposed.isAfter(now) ? now : candidateDisposed;
				} else if (i % 8 == 0) {
					status = BatchStatus.NEAR_EXPIRY;
					expiry = today.plusDays(isFresh ? 1 : 4);
					harvest = today.minusDays(isFresh ? (3 + rng.nextInt(3)) : (20 + rng.nextInt(60)));
					onHand = 15 + rng.nextInt(20);
					issued = received - onHand;
				} else {
					status = BatchStatus.SAFE;
					expiry = today.plusDays(isFresh ? (5 + rng.nextInt(7)) : (45 + rng.nextInt(200)));
					harvest = today.minusDays(1 + rng.nextInt(isFresh ? 3 : 30));
					onHand = 20 + rng.nextInt(35);
					issued = received - onHand;
				}

				newBatches.add(ProductBatch.builder()
						.batchCode(code)
						.qrToken(String.format("QR-LOAD-%04d", idx))
						.farm(farm)
						.sku(sku)
						.harvestDate(harvest)
						.expiryDate(expiry)
						.receivedQty(received)
						.onHandQty(onHand)
						.reservedQty(0)
						.issuedQty(issued)
						.status(status)
						.dataSourceLabel(ProductBatch.DEFAULT_DATA_SOURCE_LABEL)
						.note("Lô dữ liệu kiểm thử tải NFR")
						.disposedAt(disposedAt)
						.createdAt(harvest.atStartOfDay().plusHours(8))
						.updatedAt(now)
						.build());
			}
			List<ProductBatch> savedBatches = productBatchRepository.saveAll(newBatches);
			List<CultivationLog> newLogs = new ArrayList<>(savedBatches.size());
			List<InventoryAdjustment> newAdjustments = new ArrayList<>();
			for (ProductBatch batch : savedBatches) {
				newLogs.add(CultivationLog.builder()
						.batch(batch)
						.logGroupId("LOG-" + batch.getBatchCode() + "-HARV")
						.version(1)
						.stage(CultivationStage.HARVESTING)
						.activityDate(batch.getHarvestDate())
						.description("Thu hoạch và nhập kho lô " + batch.getBatchCode() + " đạt chuẩn truy xuất.")
						.recordedById(admin.getId())
						.recordedByEmail(admin.getEmail())
						.createdAt(batch.getCreatedAt())
						.build());
				if (batch.getStatus() == BatchStatus.DISPOSED) {
					int disposedQty = batch.getReceivedQty() - batch.getOnHandQty() - batch.getIssuedQty();
					if (disposedQty > 0) {
						newAdjustments.add(InventoryAdjustment.builder()
								.voucherCode("ADJ-" + batch.getBatchCode())
								.batch(batch)
								.reason(AdjustmentReason.EXPIRED_DISPOSED)
								.deltaQty(-disposedQty)
								.beforeOnHandQty(disposedQty)
								.afterOnHandQty(0)
								.note("Tiêu hủy phần tồn quá hạn của lô " + batch.getBatchCode())
								.actorId(admin.getId())
								.actorEmail(admin.getEmail())
								.createdAt(batch.getDisposedAt() != null ? batch.getDisposedAt() : now.minusDays(5))
								.build());
					}
				}
			}
			cultivationLogRepository.saveAll(newLogs);
			if (!newAdjustments.isEmpty()) {
				inventoryAdjustmentRepository.saveAll(newAdjustments);
			}
			log.info("DataSeeder: added {} load-test batches, {} logs, {} disposal adjustments.",
					savedBatches.size(), newLogs.size(), newAdjustments.size());
		}

		List<ProductBatch> allBatches = productBatchRepository.findAll();
		List<ProductBatch> historicalBatches = allBatches.stream()
				.filter(batch -> batch.getStatus() != BatchStatus.RECALLED)
				.toList();
		List<ProductBatch> sellableLoadBatches = new ArrayList<>(allBatches.stream()
				.filter(batch -> batch.getBatchCode().startsWith("LOAD-LOT-")
						&& (batch.getStatus() == BatchStatus.SAFE || batch.getStatus() == BatchStatus.NEAR_EXPIRY)
						&& batch.getFreeQty() > 0)
				.toList());
		Set<ProductBatch> modifiedBatches = new LinkedHashSet<>();

		// Top up orders to 400 spread across the last 6 months (180 days)
		existingOrders = orderRepository.count();
		if (existingOrders < LOAD_TARGET_ORDERS) {
			int toAdd = (int) (LOAD_TARGET_ORDERS - existingOrders);
			List<Order> newOrders = new ArrayList<>(toAdd);
			int sellableCursor = 0;
			for (int i = 0; i < toAdd; i++) {
				int idx = (int) existingOrders + i + 1;
				String code = String.format("LOAD-ORD-%04d", idx);
				if (orderRepository.existsByOrderCode(code)) {
					continue;
				}
				int daysAgo = rng.nextInt(180);
				LocalDateTime createdAt = now.minusDays(daysAgo).minusHours(rng.nextInt(12));
				// Avoid adding PENDING orders to demo customer so pending cap stays clear
				int bucket = i % 20;
				OrderStatus status;
				ShipmentStatus shipStatus;
				PaymentMethod method = (i % 3 == 0) ? PaymentMethod.VNPAY : PaymentMethod.COD;
				PaymentStatus payStatus;
				LocalDateTime shippedAt = null;
				LocalDateTime deliveredAt = null;
				LocalDateTime completedAt = null;
				LocalDateTime packingStartedAt = null;
				boolean stockDeducted = false;
				boolean stockReleased = false;
				DeliveryFailReason failReason = null;

				if (bucket < 14) {
					status = OrderStatus.COMPLETED;
					shipStatus = ShipmentStatus.DELIVERED;
					payStatus = PaymentStatus.PAID;
					LocalDateTime candidateShippedAt = createdAt.plusHours(6);
					shippedAt = candidateShippedAt.isAfter(now) ? now : candidateShippedAt;
					LocalDateTime candidateCompletedAt = createdAt.plusDays(1);
					completedAt = candidateCompletedAt.isAfter(now) ? now : candidateCompletedAt;
					deliveredAt = completedAt;
					stockDeducted = true;
				} else if (bucket < 16) {
					status = OrderStatus.CANCELLED;
					shipStatus = ShipmentStatus.CANCELLED;
					payStatus = (method == PaymentMethod.VNPAY) ? PaymentStatus.FAILED : PaymentStatus.UNPAID;
					stockReleased = true;
				} else if (bucket == 16) {
					status = OrderStatus.FAILED;
					shipStatus = ShipmentStatus.DELIVERY_FAILED;
					payStatus = PaymentStatus.UNPAID;
					LocalDateTime candidateShippedAt = createdAt.plusHours(6);
					shippedAt = candidateShippedAt.isAfter(now) ? now : candidateShippedAt;
					stockDeducted = true;
					failReason = DeliveryFailReason.BUYER_NO_ANSWER;
				} else if (bucket == 17) {
					status = OrderStatus.SHIPPING;
					shipStatus = ShipmentStatus.DELIVERING;
					payStatus = (method == PaymentMethod.VNPAY) ? PaymentStatus.PAID : PaymentStatus.UNPAID;
					LocalDateTime candidateShippedAt = createdAt.plusHours(6);
					shippedAt = candidateShippedAt.isAfter(now) ? now : candidateShippedAt;
					stockDeducted = true;
				} else if (bucket == 18) {
					status = OrderStatus.CONFIRMED;
					shipStatus = ShipmentStatus.NOT_CREATED;
					payStatus = (method == PaymentMethod.VNPAY) ? PaymentStatus.PAID : PaymentStatus.UNPAID;
				} else {
					status = OrderStatus.PACKING;
					shipStatus = ShipmentStatus.NOT_CREATED;
					payStatus = (method == PaymentMethod.VNPAY) ? PaymentStatus.PAID : PaymentStatus.UNPAID;
					LocalDateTime candidatePacking = createdAt.plusHours(1);
					packingStartedAt = candidatePacking.isAfter(now) ? now : candidatePacking;
				}

				Order order = Order.builder()
						.orderCode(code)
						.user(customer)
						.idempotencyKey("IDEM-" + code)
						.cartHash("HASH-" + code)
						.orderStatus(status)
						.paymentMethod(method)
						.paymentStatus(payStatus)
						.deliveryMode(i % 2 == 0 ? DeliveryMode.STANDARD_GHN : DeliveryMode.FRESH_SAME_DAY)
						.shipmentStatus(shipStatus)
						.recipientName("Khách hàng kiểm thử #" + idx)
						.recipientPhone("0912000" + String.format("%03d", idx % 1000))
						.provinceId(202)
						.provinceName("TP. Hồ Chí Minh")
						.districtId(1442)
						.districtName("Quận 1")
						.wardCode("20101")
						.wardName("Phường Bến Nghé")
						.addressLine("Số " + (idx % 120 + 1) + " Đường Nguyễn Huệ")
						.note("Đơn dữ liệu kiểm thử tải 6 tháng")
						.containsFresh(false)
						.totalWeightGrams(0)
						.subtotalVnd(0)
						.shippingFeeVnd(i % 2 == 0 ? 28000L : 20000L)
						.totalAmountVnd(0)
						.carrierLabel(i % 2 == 0 ? "GHN Simulator" : "AgriTrace Express")
						.paidAt(payStatus == PaymentStatus.PAID ? createdAt.plusMinutes(5) : null)
						.confirmedAt(status != OrderStatus.CANCELLED ? createdAt.plusMinutes(10) : null)
						.packingStartedAt(packingStartedAt)
						.shippedAt(shippedAt)
						.deliveredAt(deliveredAt)
						.completedAt(completedAt)
						.cancelledAt(status == OrderStatus.CANCELLED ? createdAt.plusHours(2) : null)
						.failedAt(status == OrderStatus.FAILED ? createdAt.plusDays(1) : null)
						.stockDeducted(stockDeducted)
						.stockReleased(stockReleased)
						.deliveryFailReason(failReason)
						.createdAt(createdAt)
						.updatedAt(completedAt != null ? completedAt : createdAt.plusHours(1))
						.build();

				int lineCount = 1 + (i % 2);
				for (int l = 0; l < lineCount; l++) {
					int qty = 1 + rng.nextInt(3);
					AllocationStatus allocStatus;
					ProductBatch batch;
					if (status == OrderStatus.FAILED && shipStatus == ShipmentStatus.DELIVERY_FAILED) {
						allocStatus = AllocationStatus.DAMAGED_WRITTEN_OFF;
						batch = historicalBatches.get((i + l * 7) % historicalBatches.size());
					} else if (stockDeducted) {
						allocStatus = AllocationStatus.ISSUED;
						batch = historicalBatches.get((i + l * 7) % historicalBatches.size());
					} else if (stockReleased) {
						allocStatus = AllocationStatus.RELEASED;
						batch = historicalBatches.get((i + l * 7) % historicalBatches.size());
					} else {
						allocStatus = AllocationStatus.RESERVED;
						batch = pickSellableBatchForReservation(sellableLoadBatches, sellableCursor, qty);
						sellableCursor++;
						batch.setReservedQty(batch.getReservedQty() + qty);
						modifiedBatches.add(batch);
					}
					ProductSku sku = batch.getSku();
					addOrderLine(order, sku, batch, SaleType.REGULAR, null, qty, sku.getPriceVnd(), allocStatus, createdAt);
				}
				if (order.isContainsFresh() && order.getDeliveryMode() == DeliveryMode.STANDARD_GHN) {
					order.setDeliveryMode(DeliveryMode.FRESH_SAME_DAY);
					order.setShippingFeeVnd(20000L);
					order.setCarrierLabel("AgriTrace Express");
				}
				recalculateOrderTotals(order);
				newOrders.add(order);
			}
			if (!modifiedBatches.isEmpty()) {
				productBatchRepository.saveAll(modifiedBatches);
			}
			List<Order> savedOrders = orderRepository.saveAll(newOrders);
			List<PaymentTransaction> newPaymentTxns = new ArrayList<>();
			for (Order savedOrder : savedOrders) {
				if (savedOrder.getPaymentMethod() == PaymentMethod.VNPAY) {
					boolean isPaid = savedOrder.getPaymentStatus() == PaymentStatus.PAID;
					newPaymentTxns.add(PaymentTransaction.builder()
							.order(savedOrder)
							.provider("VNPAY")
							.txnRef("VNP-" + savedOrder.getOrderCode())
							.amountVnd(savedOrder.getTotalAmountVnd())
							.status(isPaid ? PaymentTransactionStatus.PAID : PaymentTransactionStatus.FAILED)
							.vnpTransactionNo(isPaid ? "LOAD" + savedOrder.getId() : null)
							.vnpBankCode(isPaid ? "NCB" : null)
							.vnpResponseCode(isPaid ? "00" : "24")
							.vnpTransactionStatus(isPaid ? "00" : "02")
							.clientIp("127.0.0.1")
							.expireAt(savedOrder.getCreatedAt().plusMinutes(15))
							.querydrAttempts(0)
							.createdAt(savedOrder.getCreatedAt())
							.updatedAt(savedOrder.getUpdatedAt())
							.build());
				}
			}
			if (!newPaymentTxns.isEmpty()) {
				paymentTransactionRepository.saveAll(newPaymentTxns);
			}
			log.info("DataSeeder: added {} load-test orders across last 6 months ({} VNPay txns, {} batches reserved).",
					savedOrders.size(), newPaymentTxns.size(), modifiedBatches.size());
		}
	}

	private ProductBatch pickSellableBatchForReservation(List<ProductBatch> candidates, int startCursor, int qty) {
		if (candidates.isEmpty()) {
			throw new IllegalStateException("No sellable load-test batches available for reservation");
		}
		int size = candidates.size();
		for (int offset = 0; offset < size; offset++) {
			ProductBatch candidate = candidates.get((startCursor + offset) % size);
			if (candidate.getFreeQty() >= qty) {
				return candidate;
			}
		}
		throw new IllegalStateException("Insufficient free stock across sellable load-test batches for qty=" + qty);
	}

	private Category saveCategory(String name, String slug, String desc, String img, int sortOrder, LocalDateTime now) {
		return categoryRepository.save(Category.builder()
				.name(name)
				.slug(slug)
				.description(desc)
				.imageUrl(img)
				.sortOrder(sortOrder)
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());
	}

	private Farm saveFarm(
			String code, String name, String province, String address, String area,
			String contactName, String phone, String email, String desc, LocalDateTime now
	) {
		return farmRepository.save(Farm.builder()
				.code(code)
				.name(name)
				.province(province)
				.address(address)
				.farmingArea(area)
				.contactName(contactName)
				.contactPhone(phone)
				.contactEmail(email)
				.description(desc)
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());
	}

	private Product saveProduct(
			Category category, String name, String slug, String shortDesc, String desc,
			String origin, String farmName, String certs, DeliveryGroup group,
			ProductStatus status, boolean featured, String imageUrl, LocalDateTime now
	) {
		Product product = productRepository.save(Product.builder()
				.category(category)
				.name(name)
				.slug(slug)
				.shortDescription(shortDesc)
				.description(desc)
				.origin(origin)
				.farmName(farmName)
				.certifications(certs)
				.deliveryGroup(group)
				.status(status)
				.featured(featured)
				.primaryImageUrl(imageUrl)
				.createdAt(now)
				.updatedAt(now)
				.build());
		productImageRepository.save(ProductImage.builder()
				.product(product)
				.imageUrl(imageUrl)
				.altText(name)
				.primaryImage(true)
				.sortOrder(0)
				.createdAt(now)
				.build());
		return product;
	}

	private ProductSku saveSku(
			Product product, String code, String variantName, String unit,
			long priceVnd, Integer compareAtPriceVnd, int weightGrams, LocalDateTime now
	) {
		return productSkuRepository.save(ProductSku.builder()
				.product(product)
				.skuCode(code)
				.variantName(variantName)
				.unit(unit)
				.priceVnd(priceVnd)
				.compareAtPriceVnd(compareAtPriceVnd != null ? compareAtPriceVnd.longValue() : null)
				.weightGrams(weightGrams)
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());
	}

	private void saveCert(
			Farm farm, CertificationType type, String number, String issuer,
			LocalDate issueDate, LocalDate expiryDate, CertificationScopeType scopeType,
			CertificationStatus status, Set<Category> categories, Set<Product> products,
			String docUrl, String note, LocalDateTime revokedAt, String revokedReason, LocalDateTime now
	) {
		farmCertificationRepository.save(FarmCertification.builder()
				.farm(farm)
				.type(type)
				.certificateNumber(number)
				.issuer(issuer)
				.issueDate(issueDate)
				.expiryDate(expiryDate)
				.scopeType(scopeType)
				.status(status)
				.scopedCategories(new LinkedHashSet<>(categories))
				.scopedProducts(new LinkedHashSet<>(products))
				.documentUrl(docUrl)
				.note(note)
				.revokedAt(revokedAt)
				.revokedReason(revokedReason)
				.createdAt(now)
				.updatedAt(now)
				.build());
	}

	private ProductBatch saveBatch(
			String batchCode, String qrToken, Farm farm, ProductSku sku,
			LocalDate harvestDate, LocalDate expiryDate,
			int receivedQty, int onHandQty, int reservedQty, int issuedQty,
			BatchStatus status, String note, String recallReason,
			LocalDateTime recalledAt, LocalDateTime createdAt
	) {
		return productBatchRepository.save(ProductBatch.builder()
				.batchCode(batchCode)
				.qrToken(qrToken)
				.farm(farm)
				.sku(sku)
				.harvestDate(harvestDate)
				.expiryDate(expiryDate)
				.receivedQty(receivedQty)
				.onHandQty(onHandQty)
				.reservedQty(reservedQty)
				.issuedQty(issuedQty)
				.status(status)
				.dataSourceLabel(ProductBatch.DEFAULT_DATA_SOURCE_LABEL)
				.note(note)
				.recallReason(recallReason)
				.recalledAt(recalledAt)
				.createdAt(createdAt)
				.updatedAt(createdAt)
				.build());
	}

	private CultivationLog saveLog(
			ProductBatch batch, String groupId, int version, CultivationStage stage,
			LocalDate activityDate, String description, String correctionReason,
			Long supersededById, String evidenceUrl, User actor, LocalDateTime createdAt
	) {
		return cultivationLogRepository.save(CultivationLog.builder()
				.batch(batch)
				.logGroupId(groupId)
				.version(version)
				.stage(stage)
				.activityDate(activityDate)
				.description(description)
				.correctionReason(correctionReason)
				.supersededById(supersededById)
				.evidenceUrl(evidenceUrl)
				.recordedById(actor.getId())
				.recordedByEmail(actor.getEmail())
				.createdAt(createdAt)
				.build());
	}

	private FlashSaleCampaign saveFlashSale(
			ProductBatch batch, String title, int discountPercent, long salePriceVnd,
			int quotaQty, int reservedQty, int soldQty, int maxQtyPerUser,
			LocalDateTime startAt, LocalDateTime endAt, LocalDateTime now
	) {
		return flashSaleCampaignRepository.save(FlashSaleCampaign.builder()
				.batch(batch)
				.title(title)
				.discountPercent(discountPercent)
				.salePriceVnd(salePriceVnd)
				.quotaQty(quotaQty)
				.reservedQty(reservedQty)
				.soldQty(soldQty)
				.maxQtyPerUser(maxQtyPerUser)
				.startAt(startAt)
				.endAt(endAt)
				.active(true)
				.createdBy(ADMIN_EMAIL)
				.createdAt(now)
				.updatedAt(now)
				.build());
	}

	private void saveAdjustment(
			String voucherCode, ProductBatch batch, AdjustmentReason reason,
			int deltaQty, int beforeQty, int afterQty, String note,
			Long relatedOrderId, User actor, LocalDateTime createdAt
	) {
		inventoryAdjustmentRepository.save(InventoryAdjustment.builder()
				.voucherCode(voucherCode)
				.batch(batch)
				.reason(reason)
				.deltaQty(deltaQty)
				.beforeOnHandQty(beforeQty)
				.afterOnHandQty(afterQty)
				.note(note)
				.relatedOrderId(relatedOrderId)
				.actorId(actor.getId())
				.actorEmail(actor.getEmail())
				.createdAt(createdAt)
				.build());
	}

	private Order createOrder(
			User user, String orderCode, OrderStatus status, PaymentMethod paymentMethod,
			PaymentStatus paymentStatus, DeliveryMode deliveryMode, ShipmentStatus shipmentStatus,
			long shippingFeeVnd, LocalDateTime createdAt, LocalDateTime completedAt,
			boolean stockDeducted, boolean stockReleased, DeliveryFailReason failReason, String note
	) {
		return Order.builder()
				.orderCode(orderCode)
				.user(user)
				.idempotencyKey("IDEM-" + orderCode)
				.cartHash("HASH-" + orderCode)
				.orderStatus(status)
				.paymentMethod(paymentMethod)
				.paymentStatus(paymentStatus)
				.deliveryMode(deliveryMode)
				.shipmentStatus(shipmentStatus)
				.recipientName("Nguyễn Minh Anh")
				.recipientPhone("0912345678")
				.provinceId(202)
				.provinceName("TP. Hồ Chí Minh")
				.districtId(1442)
				.districtName("Quận 1")
				.wardCode("20101")
				.wardName("Phường Bến Nghé")
				.addressLine("123 Đường Lê Lợi")
				.note(note)
				.containsFresh(false)
				.totalWeightGrams(0)
				.subtotalVnd(0)
				.shippingFeeVnd(shippingFeeVnd)
				.totalAmountVnd(0)
				.carrierLabel(deliveryMode == DeliveryMode.STANDARD_GHN ? "GHN Simulator" : "AgriTrace Express")
				.paidAt(paymentStatus == PaymentStatus.PAID ? createdAt.plusMinutes(5) : null)
				.completedAt(completedAt)
				.stockDeducted(stockDeducted)
				.stockReleased(stockReleased)
				.deliveryFailReason(failReason)
				.createdAt(createdAt)
				.updatedAt(completedAt != null ? completedAt : createdAt)
				.build();
	}

	private void addOrderLine(
			Order order, ProductSku sku, ProductBatch batch, SaleType saleType,
			FlashSaleCampaign flashSale, int qty, long unitPriceVnd,
			AllocationStatus allocationStatus, LocalDateTime now
	) {
		Product product = sku.getProduct();
		long lineTotal = unitPriceVnd * qty;
		String lineKey = CartItem.buildLineKey(saleType, sku.getId(), flashSale != null ? flashSale.getId() : null);

		OrderItem item = OrderItem.builder()
				.sku(sku)
				.saleType(saleType)
				.flashSaleCampaign(flashSale)
				.lineKey(lineKey)
				.productNameSnapshot(product.getName())
				.skuCodeSnapshot(sku.getSkuCode())
				.variantNameSnapshot(sku.getVariantName())
				.unitSnapshot(sku.getUnit())
				.deliveryGroupSnapshot(product.getDeliveryGroup())
				.weightGramsSnapshot(sku.getWeightGrams())
				.quantity(qty)
				.unitPriceVnd(unitPriceVnd)
				.lineTotalVnd(lineTotal)
				.build();
		OrderBatchAllocation alloc = OrderBatchAllocation.builder()
				.batch(batch)
				.batchCodeSnapshot(batch.getBatchCode())
				.expiryDateSnapshot(batch.getExpiryDate())
				.allocatedQty(qty)
				.status(allocationStatus)
				.createdAt(now)
				.updatedAt(now)
				.build();
		item.addAllocation(alloc);
		order.addItem(item);

		if (product.getDeliveryGroup() == DeliveryGroup.FRESH) {
			order.setContainsFresh(true);
		}
	}

	private void recalculateOrderTotals(Order order) {
		long subtotal = 0L;
		int weight = 0;
		for (OrderItem item : order.getItems()) {
			subtotal += item.getLineTotalVnd();
			weight += item.getWeightGramsSnapshot() * item.getQuantity();
		}
		order.setSubtotalVnd(subtotal);
		order.setTotalWeightGrams(weight);
		order.setTotalAmountVnd(subtotal + order.getShippingFeeVnd());
	}

	private Order finalizeAndSaveOrder(Order order) {
		recalculateOrderTotals(order);
		return orderRepository.save(order);
	}

	private void savePaymentTxn(
			Order order, String txnRef, PaymentTransactionStatus status,
			String vnpTxnNo, String bankCode, String responseCode, String txnStatus,
			int querydrAttempts, String reconciliationNote, LocalDateTime createdAt, LocalDateTime updatedAt
	) {
		paymentTransactionRepository.save(PaymentTransaction.builder()
				.order(order)
				.provider("VNPAY")
				.txnRef(txnRef)
				.amountVnd(order.getTotalAmountVnd())
				.status(status)
				.vnpTransactionNo(vnpTxnNo)
				.vnpBankCode(bankCode)
				.vnpResponseCode(responseCode)
				.vnpTransactionStatus(txnStatus)
				.clientIp("127.0.0.1")
				.expireAt(createdAt.plusMinutes(15))
				.querydrAttempts(querydrAttempts)
				.lastQuerydrAt(querydrAttempts > 0 ? updatedAt : null)
				.reconciliationNote(reconciliationNote)
				.createdAt(createdAt)
				.updatedAt(updatedAt)
				.build());
	}
}
