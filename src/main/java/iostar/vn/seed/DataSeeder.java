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
import iostar.vn.common.AuditLog;
import iostar.vn.common.AuditLogRepository;
import iostar.vn.common.AuditSeverity;
import iostar.vn.farm.CertificationScopeType;
import iostar.vn.farm.CertificationStatus;
import iostar.vn.farm.CertificationType;
import iostar.vn.farm.Farm;
import iostar.vn.farm.FarmCertification;
import iostar.vn.farm.FarmCertificationRepository;
import iostar.vn.farm.FarmRepository;
import iostar.vn.flashsale.FlashSaleCampaign;
import iostar.vn.flashsale.FlashSaleCampaignRepository;
import iostar.vn.flashsale.FlashSaleService;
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
import iostar.vn.voucher.Voucher;
import iostar.vn.voucher.VoucherDiscountType;
import iostar.vn.voucher.VoucherRepository;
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
	public static final String IMG_PEPPER_BLACK = "/images/products/pepper_black_phuquoc.jpg";
	public static final String IMG_TOMATO_CHOCO = "/images/products/tomato_chocolate_dalat.jpg";
	public static final String IMG_LETTUCE = "/images/products/lettuce_hydroponic_dalat.jpg";
	public static final String IMG_CHILI_FRESH = "/images/products/chili_red_fresh.jpg";
	public static final String IMG_BANANA_GREEN = "/images/products/banana_green_mientay.jpg";
	public static final String IMG_APPLE_RED = "/images/products/apple_red_fuji.png";
	public static final String IMG_MANDARIN = "/images/products/mandarin_orange_fresh.jpg";
	public static final String IMG_LYCHEE = "/images/products/lychee_red_fresh.jpg";
	public static final String IMG_RED_BEANS = "/images/products/red_beans_organic_500g.jpg";
	public static final String IMG_HONEY_BOTTLE = "/images/products/honey_coffee_blossom.png";
	public static final String IMG_CASHEW_JAR = "/images/products/cashew_roasted_skin.jpg";
	public static final String IMG_SQUASH = "/images/products/squash_butternut_caudat.jpg";
	public static final String IMG_AVOCADO = "/images/products/avocado_daklak.jpg";
	public static final String IMG_CABBAGE_PURPLE = "/images/products/cabbage_purple_dalat.jpg";
	public static final String IMG_SPINACH = "/images/products/spinach_caudat.jpg";
	public static final String IMG_RADISH_WHITE = "/images/products/radish_white_dalat.png";
	public static final String IMG_SOYBEAN = "/images/products/soybean_nongmo.jpg";
	public static final String IMG_PEPPER_WHITE = "/images/products/pepper_white_phuquoc.png";
	public static final String IMG_PEAR = "/images/products/pear_green_fresh.png";
	public static final String IMG_KOHLRABI = "/images/products/kohlrabi_caudat.jpg";
	public static final String IMG_OOLONG_BOX = "/images/products/tea_oolong_caudat.png";
	public static final String IMG_GINGER_FRESH = "/images/products/ginger_fresh_caudat.jpg";
	public static final String IMG_LOOFAH = "/images/products/loofah_dongthap.jpg";
	public static final String IMG_WATERMELON = "/images/products/watermelon_longan.jpg";
	public static final String IMG_BANANA_LABA = "/images/products/banana_laba_dalat.jpg";
	public static final String IMG_DURIAN = "/images/products/durian_ri6_tiengiang.jpg";
	public static final String IMG_JACKFRUIT = "/images/products/jackfruit_tiengiang.jpg";

	public static final int LOAD_TARGET_USERS = 30;
	public static final int LOAD_TARGET_PRODUCTS = 88;
	public static final int LOAD_TARGET_BATCHES = 220;
	public static final int LOAD_TARGET_ORDERS = 480;
	public static final String LOAD_CUSTOMER_PASSWORD = "User@123456";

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
	private final AuditLogRepository auditLogRepository;
	private final VoucherRepository voucherRepository;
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
		private final BlogAndPostPurchaseSeeder blogAndPostPurchaseSeeder;
		private final AnalyticsDataSeeder analyticsDataSeeder;
		private final SystemSettingsService systemSettingsService;

		@org.springframework.beans.factory.annotation.Value("${agritrace.seed.load-enabled:true}")
		private boolean loadSeedEnabled;

		@Override
		public void run(ApplicationArguments args) {
			systemSettingsService.ensureDefaults();
			dataSeeder.seedIfEmpty();
			if (loadSeedEnabled) {
				dataSeeder.seedLoadDatasetIfNeeded();
			}
			blogAndPostPurchaseSeeder.seedIfEmpty();
			analyticsDataSeeder.seedIfEmpty();
			dataSeeder.seedVouchersIfNeeded();
			dataSeeder.reconcileSeededFlashSalePricesIfNeeded();
		}
	}

	@Transactional
	public int reconcileSeededFlashSalePricesIfNeeded() {
		LocalDateTime now = LocalDateTime.now(clock);
		List<FlashSaleCampaign> updated = new ArrayList<>();
		for (FlashSaleCampaign c : flashSaleCampaignRepository.findAllWithDetails()) {
			if (!isSeededFlashSaleCampaign(c)) {
				continue;
			}
			long expectedPrice = FlashSaleService.calculateSalePriceVnd(
					c.getBatch().getSku().getPriceVnd(), c.getDiscountPercent());
			if (c.getSalePriceVnd() != expectedPrice) {
				c.setSalePriceVnd(expectedPrice);
				c.setUpdatedAt(now);
				updated.add(c);
			}
		}
		if (!updated.isEmpty()) {
			flashSaleCampaignRepository.saveAll(updated);
			log.info("DataSeeder: reconciled {} seeded Flash Sale campaign prices.", updated.size());
		}
		return updated.size();
	}

	private static boolean isSeededFlashSaleCampaign(FlashSaleCampaign c) {
		if (c == null || c.getBatch() == null) {
			return false;
		}
		String batchCode = c.getBatch().getBatchCode();
		String title = c.getTitle();
		boolean isCuratedSeed = batchCode != null && batchCode.startsWith("AT-") && batchCode.contains("-FS-");
		boolean isLoadSeed = title != null && title.startsWith("[FS-6M]");
		return isCuratedSeed || isLoadSeed;
	}

	@Transactional
	public void seedVouchersIfNeeded() {
		userRepository.findByEmailIgnoreCase(USER_EMAIL).ifPresent(demoUser -> {
			if (demoUser.getRewardPoints() == 0L) {
				demoUser.setRewardPoints(80L);
				userRepository.save(demoUser);
			}
		});
		if (voucherRepository.count() > 0) {
			return;
		}
		LocalDateTime now = LocalDateTime.now(clock);
		voucherRepository.saveAll(List.of(
				Voucher.builder()
						.code("AGRIFRESH15")
						.description("Giảm 15% tối đa 30.000đ cho đơn từ 150.000đ")
						.discountType(VoucherDiscountType.PERCENT)
						.discountValue(15L)
						.maxDiscountVnd(30_000L)
						.minSubtotalVnd(150_000L)
						.totalQuota(500)
						.usedCount(18)
						.maxPerUser(3)
						.startAt(now.minusDays(30))
						.endAt(now.plusDays(90))
						.active(true)
						.createdAt(now)
						.updatedAt(now)
						.build(),
				Voucher.builder()
						.code("GIAM20K")
						.description("Giảm ngay 20.000đ cho đơn từ 120.000đ")
						.discountType(VoucherDiscountType.FIXED)
						.discountValue(20_000L)
						.maxDiscountVnd(null)
						.minSubtotalVnd(120_000L)
						.totalQuota(300)
						.usedCount(24)
						.maxPerUser(2)
						.startAt(now.minusDays(15))
						.endAt(now.plusDays(60))
						.active(true)
						.createdAt(now)
						.updatedAt(now)
						.build(),
				Voucher.builder()
						.code("NONGSAO10")
						.description("Giảm 10% tối đa 25.000đ cho mọi đơn hàng")
						.discountType(VoucherDiscountType.PERCENT)
						.discountValue(10L)
						.maxDiscountVnd(25_000L)
						.minSubtotalVnd(0L)
						.totalQuota(1000)
						.usedCount(42)
						.maxPerUser(5)
						.startAt(now.minusDays(60))
						.endAt(now.plusDays(120))
						.active(true)
						.createdAt(now)
						.updatedAt(now)
						.build()
		));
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
				"Hồ tiêu, gừng, nghệ đặc trưng vùng miền Việt Nam", IMG_PEPPER_BLACK, 4, now);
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
		Farm farmDongthap = saveFarm("FRM-DONGTHAP", "Vườn Trái Cây Cao Lãnh Đồng Tháp", "Đồng Tháp",
				"Xã Mỹ Xương, huyện Cao Lãnh, Đồng Tháp (GPS: 10.4602° N, 105.6329° E)",
				"40 ha vườn trái cây phù sa", "Nguyễn Văn Sơn", "02773881005", "dongthap@agritrace.vn",
				"Vùng trồng xoài cát Chu, thanh long ruột đỏ và trái cây nhiệt đới sông Tiền. Tọa độ GPS: 10.4602° N, 105.6329° E.", now);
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
				"Đà Lạt, Lâm Đồng", farmDalat.getName(), "VietGAP", DeliveryGroup.FRESH, ProductStatus.ACTIVE, true, IMG_LETTUCE, now));
		p.put("ca-chua", saveProduct(catVeg, "Cà chua bi hữu cơ Đà Lạt", "ca-chua-bi-huu-co-da-lat",
				"Vị chua ngọt cân bằng, giàu lycopene, chín mọng tự nhiên.",
				"Cà chua bi socola giống Hà Lan trồng trong nhà màng cách ly côn trùng tại Đà Lạt.",
				"Đà Lạt, Lâm Đồng", farmDalat.getName(), "VietGAP, Organic", DeliveryGroup.FRESH, ProductStatus.ACTIVE, true, IMG_TOMATO_CHOCO, now));
		p.put("cai-bo-xoi", saveProduct(catVeg, "Cải bó xôi Cầu Đất", "cai-bo-xoi-cau-dat",
				"Rau chân vịt lá dày, giàu sắt và vitamin tự nhiên vùng cao.",
				"Thu hoạch từ đồi Cầu Đất khí hậu mát quanh năm, rửa sơ bằng nước ozon thực phẩm.",
				"Cầu Đất, Lâm Đồng", farmCaudat.getName(), "VietGAP", DeliveryGroup.FRESH, ProductStatus.ACTIVE, false, IMG_SPINACH, now));
		p.put("bap-cai", saveProduct(catVeg, "Bắp cải tím Đà Lạt", ZERO_STOCK_PRODUCT_SLUG,
				"Bắp cải tím chắc búp, giàu chất chống oxy hóa anthocyanin.",
				"Sản phẩm tạm hết hàng cho đến đợt thu hoạch cuối tuần này.",
				"Đà Lạt, Lâm Đồng", farmDalat.getName(), "VietGAP", DeliveryGroup.FRESH, ProductStatus.ACTIVE, false, IMG_CABBAGE_PURPLE, now));

		// Trái cây (4, FRESH)
		p.put("dau-tay", saveProduct(catFruit, "Dâu tây Đà Lạt giống Nhật", "dau-tay-da-lat-giong-nhat",
				"Thơm dịu, mọng nước, trồng trên giá thể xơ dừa trong nhà kính.",
				"Dâu tây giống Nhật hái chín trên cây tại Nông trại Cao Nguyên Đà Lạt, có đầy đủ nhật ký tưới nhỏ giọt và chứng nhận VietGAP.",
				"Đà Lạt, Lâm Đồng", farmDalat.getName(), "VietGAP", DeliveryGroup.FRESH, ProductStatus.ACTIVE, true, IMG_STRAWBERRY, now));
		p.put("thanh-long", saveProduct(catFruit, "Thanh long ruột đỏ Đồng Tháp", "thanh-long-ruot-do-binh-thuan",
				"Vị ngọt thanh mát, ruột đỏ đậm giàu vitamin C và chất xơ.",
				"Thanh long ruột đỏ tuyển chọn tại vườn trái cây Cao Lãnh, Đồng Tháp, đóng khay chống va đập và kiểm định dư lượng trước khi xuất kho.",
				"Cao Lãnh, Đồng Tháp", farmDongthap.getName(), "GlobalGAP", DeliveryGroup.FRESH, ProductStatus.ACTIVE, true, IMG_DRAGONFRUIT, now));
		p.put("xoai-cat-chu", saveProduct(catFruit, "Xoài cát Chu Cao Lãnh", "xoai-cat-chu-cao-lanh",
				"Thơm nồng, thịt mịn ít xơ, ngọt đậm đặc trưng vùng sông Tiền.",
				"Xoài bao trái ngay từ nhỏ tại HTX Cao Lãnh Đồng Tháp, thu hoạch đạt chuẩn độ Brix 15–17°.",
				"Cao Lãnh, Đồng Tháp", farmDongthap.getName(), "VietGAP, OCOP", DeliveryGroup.FRESH, ProductStatus.ACTIVE, true, IMG_MANGO, now));
		p.put("bo-sap", saveProduct(catFruit, "Bơ sáp Đắk Lắk", "bo-sap-dak-lak",
				"Cơm vàng dẻo béo, hạt nhỏ, tỷ lệ thịt cao từ đất đỏ bazan.",
				"Bơ sáp tuyển chọn từng trái chín tự nhiên, không nhúng thuốc bảo quản.",
				"Buôn Ma Thuột, Đắk Lắk", farmDaklak.getName(), "VietGAP", DeliveryGroup.FRESH, ProductStatus.ACTIVE, false, IMG_AVOCADO, now));

		// Gạo & ngũ cốc (4, STANDARD)
		p.put("gao-st25", saveProduct(catGrain, "Gạo ST25 Sóc Trăng chính gốc", "gao-st25-soc-trang",
				"Hạt gạo dài trắng trong, cơm dẻo thơm hương lá dứa tự nhiên.",
				"Gạo ST25 trồng theo mô hình lúa - tôm hữu cơ tại Trần Đề, Sóc Trăng, đóng túi hút chân không.",
				"Trần Đề, Sóc Trăng", farmSoctrang.getName(), "OCOP 5*, HACCP", DeliveryGroup.STANDARD, ProductStatus.ACTIVE, true, IMG_RICE, now));
		p.put("gao-lut", saveProduct(catGrain, "Gạo lứt huyết rồng Sóc Trăng", "gao-lut-huyet-rong-soc-trang",
				"Giữ nguyên lớp cám dinh dưỡng, phù hợp thực đơn ăn sạch.",
				"Gạo lứt đỏ giàu chất xơ, không tẩy trắng, sấy nhiệt thấp giữ trọn hương thơm.",
				"Trần Đề, Sóc Trăng", farmSoctrang.getName(), "VietGAP", DeliveryGroup.STANDARD, ProductStatus.ACTIVE, false, pexels(5114289), now));
		p.put("dau-nanh", saveProduct(catGrain, "Đậu nành không biến đổi gen", "dau-nanh-khong-bien-doi-gen",
				"Hạt đều, vị béo bùi tự nhiên, thích hợp nấu sữa hạt tại nhà.",
				"Canh tác luân canh vùng cao nguyên Đắk Lắk, phơi nắng tự nhiên và sàng lọc cơ học.",
				"Buôn Ma Thuột, Đắk Lắk", farmDaklak.getName(), "Organic", DeliveryGroup.STANDARD, ProductStatus.ACTIVE, false, IMG_SOYBEAN, now));
		p.put("hat-dieu", saveProduct(catGrain, "Hạt điều rang củi vỏ lụa Đắk Lắk", "hat-dieu-vo-lua-dak-lak",
				"Hạt điều cỡ lớn W240 rang củi giữ vị giòn béo truyền thống.",
				"Không chất bảo quản, không chiên dầu, đóng hộp thiếc kín khí giữ độ giòn.",
				"Đắk Lắk", farmDaklak.getName(), "HACCP, OCOP", DeliveryGroup.STANDARD, ProductStatus.ACTIVE, false, IMG_CASHEW_JAR, now));

		// Gia vị Việt (4, STANDARD)
		p.put("tieu-den", saveProduct(catSpice, "Tiêu đen Phú Quốc nguyên hạt", "tieu-den-phu-quoc",
				"Hạt tiêu mẩy, cay nồng thơm đặc trưng từ đảo ngọc Phú Quốc.",
				"Thu hoạch thủ công lúc quả vừa chín tới, phơi nắng tự nhiên trên phên tre.",
				"Phú Quốc, Kiên Giang", farmPhuquoc.getName(), "OCOP, VietGAP", DeliveryGroup.STANDARD, ProductStatus.ACTIVE, true, IMG_PEPPER_BLACK, now));
		p.put("tieu-so", saveProduct(catSpice, "Tiêu sọ Phú Quốc thượng hạng", "tieu-so-phu-quoc",
				"Hạt tiêu sọ trắng ngà, vị cay ấm thanh, thơm sâu cho món nước.",
				"Ngâm nước sạch truyền thống tách vỏ, phơi đủ nắng đảo ngọc.",
				"Phú Quốc, Kiên Giang", farmPhuquoc.getName(), "OCOP", DeliveryGroup.STANDARD, ProductStatus.ACTIVE, false, IMG_PEPPER_WHITE, now));
		p.put("gung-say", saveProduct(catSpice, "Gừng ta Cầu Đất sấy lạnh", "gung-ta-cau-dat-say-lanh",
				"Thái lát sấy lạnh giữ trọn tinh dầu cay ấm tự nhiên.",
				"Gừng ta củ nhỏ nhiều tinh dầu trồng trên đất đồi Cầu Đất.",
				"Cầu Đất, Lâm Đồng", farmCaudat.getName(), "VietGAP", DeliveryGroup.STANDARD, ProductStatus.ACTIVE, false, IMG_GINGER_FRESH, now));
		p.put("nghe-vang", saveProduct(catSpice, "Tinh bột nghệ vàng Đắk Lắk", "nghe-vang-dak-lak",
				"Hàm lượng curcumin cao, đã lọc sạch tinh dầu nóng và tạp chất.",
				"Nghệ đỏ nếp trồng trên đất bazan Đắk Lắk, nghiền và tách tinh bột khép kín.",
				"Buôn Ma Thuột, Đắk Lắk", farmDaklak.getName(), "ISO 22000", DeliveryGroup.STANDARD, ProductStatus.ACTIVE, false, pexels(4199060), now));

		// Đặc sản vùng (4, STANDARD)
		p.put("tra-oolong", saveProduct(catSpecialty, "Trà Ô Long Cầu Đất tuyển chọn", "tra-oolong-cau-dat",
				"Búp trà 1 tôm 2 lá cuộn tròn, nước xanh vàng hậu ngọt sâu.",
				"Chế biến theo quy trình lên men bán phần truyền thống ngay tại đồi chè Cầu Đất.",
				"Cầu Đất, Lâm Đồng", farmCaudat.getName(), "VietGAP, OCOP", DeliveryGroup.STANDARD, ProductStatus.ACTIVE, true, IMG_OOLONG_BOX, now));
		p.put("tra-xanh", saveProduct(catSpecialty, "Trà xanh thượng hạng ướp hương", "tra-xanh-tan-cuong-dac-biet",
				"Hương cốm non thanh tao, vị chát dịu dễ uống mỗi sáng.",
				"Sao sấy bằng chảo gang kiểm soát nhiệt độ chuẩn giữ màu nước xanh trong.",
				"Cầu Đất, Lâm Đồng", farmCaudat.getName(), "VietGAP", DeliveryGroup.STANDARD, ProductStatus.ACTIVE, false, IMG_TEA, now));
		p.put("mat-ong", saveProduct(catSpecialty, "Mật ong hoa cà phê Đắk Lắk", "mat-ong-hoa-ca-phe-dak-lak",
				"Mật ong nguyên chất thu hoạch mùa hoa cà phê tháng 3.",
				"Không pha đường, không xử lý nhiệt cao, màu vàng hổ phách sánh mịn.",
				"Đắk Lắk", farmDaklak.getName(), "OCOP, VietGAP", DeliveryGroup.STANDARD, ProductStatus.ACTIVE, false, IMG_HONEY_BOTTLE, now));
		p.put("ca-phe-inactive", saveProduct(catSpecialty, "Cà phê Robusta rang mộc mùa cũ", INACTIVE_PRODUCT_SLUG,
				"Phiên bản mùa vụ cũ đã ngừng kinh doanh (minh họa QR truy xuất).",
				"Lô cà phê mùa cũ đã ngừng bán trên gian hàng nhưng vẫn giữ trang truy xuất QR công khai cho khách hàng cũ.",
				"Đắk Lắk", farmDaklak.getName(), "VietGAP", DeliveryGroup.STANDARD, ProductStatus.INACTIVE, false, pexels(35906874), now));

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
				30, 20, 2, 6, 3, now.minusHours(2), now.plusHours(22), now);
		FlashSaleCampaign fs2 = saveFlashSale(b.get("fs-tl"), "Flash Sale thanh long ruột đỏ ngọt mát",
				25, 18, 0, 5, 3, now.minusHours(2), now.plusHours(22), now);
		FlashSaleCampaign fs3 = saveFlashSale(b.get("fs-xo"), "Ưu đãi xoài cát Chu chín cây trong ngày",
				35, 16, 0, 4, 2, now.minusHours(2), now.plusHours(22), now);
		FlashSaleCampaign fs4 = saveFlashSale(b.get("fs-st25"), "Trợ giá gạo ST25 Sóc Trăng lô cận hạn",
				20, 25, 0, 8, 2, now.minusHours(2), now.plusHours(22), now);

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
		addOrderLine(ordComp3, s.get("xl-250"), b.get("fs-xl"), SaleType.FLASH_SALE, fs1, 2, fs1.getSalePriceVnd(), AllocationStatus.ISSUED, now.minusDays(9));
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
		addOrderLine(ordPendCod, s.get("xl-250"), b.get("fs-xl"), SaleType.FLASH_SALE, fs1, 2, fs1.getSalePriceVnd(), AllocationStatus.RESERVED, now.minusHours(1));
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
	 * Deterministic load-test dataset generator topping up to 30 users (with RBAC roles & locked demo accounts),
	 * 90 realistic Vietnamese organic products (~160 SKUs), 220 batches, historical Flash Sale campaigns,
	 * inventory adjustments, audit logs, and 480 orders across 10 provinces with a clear 6-month upward trend.
	 * Fully idempotent.
	 */
	@Transactional
	public void seedLoadDatasetIfNeeded() {
		systemSettingsService.ensureDefaults();
		boolean hadDataBefore = userRepository.count() > 0
				|| productRepository.count() > 0
				|| productBatchRepository.count() > 0
				|| orderRepository.count() > 0;
		boolean hasDemoMarker = userRepository.findByEmailIgnoreCase(ADMIN_EMAIL).isPresent();
		if (hadDataBefore && !hasDemoMarker) {
			log.warn("DataSeeder: skipping load dataset because existing non-demo data is present.");
			return;
		}
		seedIfEmpty();

		long existingUsers = userRepository.count();
		long existingProducts = productRepository.count();
		long existingBatches = productBatchRepository.count();
		long existingOrders = orderRepository.count();

		if (existingUsers >= LOAD_TARGET_USERS
				&& existingProducts >= LOAD_TARGET_PRODUCTS
				&& existingBatches >= LOAD_TARGET_BATCHES
				&& existingOrders >= LOAD_TARGET_ORDERS) {
			log.debug("DataSeeder: load dataset already present ({}/{}/{}/{}).",
					existingUsers, existingProducts, existingBatches, existingOrders);
			return;
		}

		LocalDateTime now = LocalDateTime.now(clock);
		LocalDate today = now.toLocalDate();
		Random rng = new Random(20260420L);

		List<Category> categories = categoryRepository.findAllByOrderBySortOrderAscNameAsc();
		Map<String, Category> categoryBySlug = new LinkedHashMap<>();
		for (Category category : categories) {
			categoryBySlug.put(category.getSlug(), category);
		}
		List<Farm> farms = farmRepository.findAll();
		Map<String, Farm> farmByCode = new LinkedHashMap<>();
		for (Farm farm : farms) {
			farmByCode.put(farm.getCode(), farm);
		}
		User admin = userRepository.findByEmailIgnoreCase(ADMIN_EMAIL)
				.orElseGet(() -> userRepository.findAll().get(0));
		User defaultCustomer = userRepository.findByEmailIgnoreCase(USER_EMAIL)
				.orElseGet(() -> userRepository.findAll().get(0));

		// 1. Top up users to 30 (additional ROLE_ADMIN operators + realistic ROLE_USER customers, including locked accounts)
		if (existingUsers < LOAD_TARGET_USERS) {
			seedLoadUsers(now, rng);
		}

		List<User> customerPool = new ArrayList<>(userRepository.findAll().stream()
				.filter(u -> u.getRole() == Role.ROLE_USER && !u.isLocked())
				.toList());
		if (customerPool.isEmpty()) {
			customerPool.add(defaultCustomer);
		}

		// 2. Top up products to 90 (70 realistic Vietnamese organic products, 14 per category, 2 SKUs each)
		Map<Long, Farm> loadFarmByProductId = new LinkedHashMap<>();
		if (existingProducts < LOAD_TARGET_PRODUCTS) {
			List<LoadProductSpec> specs = buildLoadProductSpecs();
			int toAdd = (int) (LOAD_TARGET_PRODUCTS - existingProducts);
			List<Product> newProducts = new ArrayList<>(toAdd);
			List<ProductSku> newSkus = new ArrayList<>(toAdd * 2);
			List<ProductImage> newImages = new ArrayList<>(toAdd);

			for (int i = 0; i < toAdd; i++) {
				int idx = (int) existingProducts + i + 1;
				LoadProductSpec spec = (i < specs.size())
						? specs.get(i)
						: new LoadProductSpec(
								categories.get(i % categories.size()).getSlug(),
								farms.get(i % farms.size()).getCode(),
								"Nông sản sạch tuyển chọn #" + idx,
								String.format("load-nong-san-%03d", idx),
								"Việt Nam",
								"VietGAP",
								i % 2 == 0 ? DeliveryGroup.FRESH : DeliveryGroup.STANDARD,
								i % 2 == 0 ? IMG_STRAWBERRY : IMG_RICE,
								45000L + (rng.nextInt(15) * 10000L),
								500, 1000, "Gói"
						);
				if (productRepository.existsBySlug(spec.slug())) {
					continue;
				}
				Category cat = categoryBySlug.getOrDefault(spec.categorySlug(), categories.get(i % categories.size()));
				Farm farm = farmByCode.getOrDefault(spec.farmCode(), farms.get(i % farms.size()));
				LocalDateTime prodCreatedAt = clampToNow(now.minusDays(180 - (i % 75)), now);

				Product prod = productRepository.save(Product.builder()
						.category(cat)
						.name(spec.name())
						.slug(spec.slug())
						.shortDescription(spec.name() + " canh tác sạch tại " + spec.origin() + ", chuẩn " + spec.certifications() + ".")
						.description("Sản phẩm từ " + farm.getName() + " (" + spec.origin() + "), có mã lô và nhật ký canh tác minh bạch trên hệ thống AgriTrace.")
						.origin(spec.origin())
						.deliveryGroup(spec.deliveryGroup())
						.status(ProductStatus.ACTIVE)
						.featured(i % 9 == 0)
						.primaryImageUrl(spec.imageUrl())
						.createdAt(prodCreatedAt)
						.updatedAt(now)
						.build());
				loadFarmByProductId.put(prod.getId(), farm);
				newProducts.add(prod);

				String skuBase = String.format("LOAD-SKU-%03d", idx);
				String primaryVariant = formatWeightLabel(spec.unit(), spec.weightGramsPrimary());
				long comparePrice = spec.pricePrimaryVnd() + Math.max(10000L, Math.round(spec.pricePrimaryVnd() * 0.15 / 1000.0) * 1000L);
				newSkus.add(ProductSku.builder()
						.product(prod)
						.skuCode(skuBase)
						.variantName(primaryVariant)
						.unit(spec.unit())
						.priceVnd(spec.pricePrimaryVnd())
						.compareAtPriceVnd(comparePrice)
						.weightGrams(spec.weightGramsPrimary())
						.active(true)
						.createdAt(prodCreatedAt)
						.updatedAt(now)
						.build());

				if (spec.weightGramsSecondary() != null && spec.weightGramsSecondary() > spec.weightGramsPrimary()) {
					double ratio = (double) spec.weightGramsSecondary() / spec.weightGramsPrimary();
					long secondaryPrice = Math.round((spec.pricePrimaryVnd() * ratio * 0.94) / 1000.0) * 1000L;
					long secondaryCompare = Math.round((spec.pricePrimaryVnd() * ratio * 1.05) / 1000.0) * 1000L;
					newSkus.add(ProductSku.builder()
							.product(prod)
							.skuCode(skuBase + "-L")
							.variantName(formatWeightLabel(spec.unit(), spec.weightGramsSecondary()))
							.unit(spec.unit())
							.priceVnd(secondaryPrice)
							.compareAtPriceVnd(secondaryCompare)
							.weightGrams(spec.weightGramsSecondary())
							.active(true)
							.createdAt(prodCreatedAt)
							.updatedAt(now)
							.build());
				}

				newImages.add(ProductImage.builder()
						.product(prod)
						.imageUrl(spec.imageUrl())
						.altText(prod.getName())
						.primaryImage(true)
						.sortOrder(0)
						.createdAt(prodCreatedAt)
						.build());
			}
			productSkuRepository.saveAll(newSkus);
			productImageRepository.saveAll(newImages);
			log.info("DataSeeder: added {} realistic load-test products and {} SKUs.", newProducts.size(), newSkus.size());
		}

		List<ProductSku> allSkus = productSkuRepository.findAll().stream()
				.filter(ProductSku::isActive)
				.toList();

		// 3. Top up batches to 220 (preserving QR-LOAD-0050/0080/0100/0120/0150)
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
				Farm farm = loadFarmByProductId.getOrDefault(
						sku.getProduct().getId(),
						farms.get(i % farms.size()));
				boolean isFresh = sku.getProduct().getDeliveryGroup() == DeliveryGroup.FRESH;

				BatchStatus status;
				LocalDate harvest;
				LocalDate expiry;
				LocalDateTime disposedAt = null;
				int received = 75 + rng.nextInt(65);
				int onHand;
				int issued;
				if (i % 16 == 0) {
					status = BatchStatus.EXPIRED;
					expiry = today.minusDays(2 + rng.nextInt(14));
					harvest = expiry.minusDays(isFresh ? (5 + rng.nextInt(4)) : (35 + rng.nextInt(60)));
					onHand = 3 + rng.nextInt(8);
					issued = received - onHand;
				} else if (i % 13 == 0) {
					status = BatchStatus.DISPOSED;
					expiry = today.minusDays(10 + rng.nextInt(45));
					harvest = expiry.minusDays(isFresh ? (5 + rng.nextInt(4)) : (35 + rng.nextInt(60)));
					onHand = 0;
					issued = received - (4 + rng.nextInt(5));
					disposedAt = clampToNow(expiry.plusDays(1).atStartOfDay().plusHours(10), now);
				} else if (i % 8 == 0) {
					status = BatchStatus.NEAR_EXPIRY;
					expiry = today.plusDays(isFresh ? 1 : 4);
					harvest = today.minusDays(isFresh ? (3 + rng.nextInt(3)) : (20 + rng.nextInt(60)));
					onHand = 18 + rng.nextInt(22);
					issued = received - onHand;
				} else {
					status = BatchStatus.SAFE;
					expiry = today.plusDays(isFresh ? (5 + rng.nextInt(8)) : (45 + rng.nextInt(200)));
					int ageDays = isFresh ? (1 + rng.nextInt(3)) : (5 + rng.nextInt(140));
					harvest = today.minusDays(ageDays);
					onHand = 22 + rng.nextInt(38);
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
						.note("Lô hàng chuẩn hóa mô phỏng chuỗi thời gian 6 tháng")
						.disposedAt(disposedAt)
						.createdAt(clampToNow(harvest.atStartOfDay().plusHours(8), now))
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

			// Add historical shrinkage & stocktake adjustments distributed across the 6 months
			int adjSeq = 1;
			for (int m = 0; m < 6; m++) {
				for (int j = 0; j < 3; j++) {
					String voucherCode = String.format("ADJ-LOAD-M%d-%02d", m + 1, adjSeq++);
					if (inventoryAdjustmentRepository.existsByVoucherCode(voucherCode)) {
						continue;
					}
					ProductBatch target = savedBatches.get((m * 17 + j * 11) % savedBatches.size());
					int daysAgo = Math.max(2, (5 - m) * 30 + 3 + rng.nextInt(24));
					AdjustmentReason reason = switch ((m + j) % 3) {
						case 0 -> AdjustmentReason.DAMAGED;
						case 1 -> AdjustmentReason.LOST;
						default -> AdjustmentReason.STOCKTAKE_ADJUST;
					};
					int qtyLoss = 1 + rng.nextInt(4);
					int before = Math.max(qtyLoss, target.getOnHandQty() + qtyLoss);
					newAdjustments.add(InventoryAdjustment.builder()
							.voucherCode(voucherCode)
							.batch(target)
							.reason(reason)
							.deltaQty(-qtyLoss)
							.beforeOnHandQty(before)
							.afterOnHandQty(before - qtyLoss)
							.note(switch (reason) {
								case DAMAGED -> "Hư hỏng/dập bao bì khi bốc xếp kho tháng " + (m + 1);
								case LOST -> "Thất thoát kiểm đếm định kỳ tháng " + (m + 1);
								default -> "Điều chỉnh lệch kiểm kê kho cuối tháng " + (m + 1);
							})
							.actorId(admin.getId())
							.actorEmail(admin.getEmail())
							.createdAt(clampToNow(now.minusDays(daysAgo).minusHours(rng.nextInt(8)), now))
							.build());
				}
			}

			if (!newAdjustments.isEmpty()) {
				inventoryAdjustmentRepository.saveAll(newAdjustments);
			}
			log.info("DataSeeder: added {} load-test batches, {} logs, {} inventory adjustments.",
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

		// 4. Add historical + extra active Flash Sale campaigns across 6 months (for KPI-005 trend)
		List<FlashSaleCampaign> loadCampaigns = seedLoadFlashSaleCampaigns(allBatches, now);

		// 5. Top up orders to 480 across 6 months with clear upward growth trend, 10 provinces & multi-user assignment
		existingOrders = orderRepository.count();
		if (existingOrders < LOAD_TARGET_ORDERS) {
			int toAdd = (int) (LOAD_TARGET_ORDERS - existingOrders);
			List<Order> newOrders = new ArrayList<>(toAdd);
			Set<ProductBatch> modifiedBatches = new LinkedHashSet<>();
			Set<FlashSaleCampaign> modifiedCampaigns = new LinkedHashSet<>();
			List<ProvinceProfile> provinces = buildProvinceProfiles();
			String[] bankCodes = { "VNPAYQR", "VCB", "TCB", "MB", "ACB", "BIDV", "VPB", "NCB" };
			DeliveryFailReason[] failReasons = {
					DeliveryFailReason.BUYER_NO_ANSWER,
					DeliveryFailReason.WRONG_ADDRESS,
					DeliveryFailReason.GOODS_DAMAGED,
					DeliveryFailReason.BUYER_REFUSED
			};

			// Generate daysAgo with unmistakable 6-month growth curve:
			// m=0 (oldest 30d): 36 | m=1: 50 | m=2: 66 | m=3: 84 | m=4: 106 | m=5 (newest 30d): 124 (total = 466)
			int[] monthCounts = allocateMonthlyOrderCounts(toAdd);
			List<Integer> daysAgoSchedule = new ArrayList<>(toAdd);
			for (int m = 0; m < 6; m++) {
				int windowStart = (5 - m) * 30; // m=5 -> 0..29, m=0 -> 150..179
				int count = monthCounts[m];
				for (int j = 0; j < count; j++) {
					// Even spread inside each 30-day window with slight randomness & mild weekend boost
					int spreadDay = (int) Math.floor((j + rng.nextDouble() * 0.85) * 30.0 / Math.max(1, count));
					int dayOffset = Math.min(29, Math.max(0, spreadDay));
					daysAgoSchedule.add(windowStart + dayOffset);
				}
			}
			// Sort oldest -> newest so order numbers flow chronologically
			daysAgoSchedule.sort((a, b) -> Integer.compare(b, a));

			int sellableCursor = 0;
			int refundPendingAssigned = 0;
			int refundedAssigned = 0;

			for (int i = 0; i < toAdd; i++) {
				int idx = (int) existingOrders + i + 1;
				String code = String.format("LOAD-ORD-%04d", idx);
				if (orderRepository.existsByOrderCode(code)) {
					continue;
				}
				int daysAgo = daysAgoSchedule.get(i);
				int monthIndex = Math.min(5, Math.max(0, 5 - (daysAgo / 30))); // 0 (oldest) -> 5 (newest)
				LocalDateTime createdAt = clampToNow(
						now.minusDays(daysAgo).minusHours(rng.nextInt(12)).minusMinutes(rng.nextInt(55)),
						now.minusMinutes(2)
				);

				// Assign across active ROLE_USER customers with realistic loyal-customer skew
				User buyer = pickCustomerWeighted(customerPool, rng);
				ProvinceProfile province = pickProvinceWeighted(provinces, rng);
				String district = province.districts()[rng.nextInt(province.districts().length)];
				String street = province.streets()[rng.nextInt(province.streets().length)];

				// Assign in-progress statuses (SHIPPING/CONFIRMED/PACKING) only to recent orders (last 7 days)
				OrderStatus status;
				ShipmentStatus shipStatus;
				PaymentMethod method = (rng.nextInt(100) < 42) ? PaymentMethod.VNPAY : PaymentMethod.COD;
				PaymentStatus payStatus;
				LocalDateTime paidAt = null;
				LocalDateTime confirmedAt = null;
				LocalDateTime packingStartedAt = null;
				LocalDateTime shippedAt = null;
				LocalDateTime deliveredAt = null;
				LocalDateTime completedAt = null;
				LocalDateTime cancelledAt = null;
				LocalDateTime failedAt = null;
				boolean stockDeducted = false;
				boolean stockReleased = false;
				DeliveryFailReason failReason = null;
				String cancelReason = null;
				PaymentTransactionStatus vnpTxnStatusOverride = null;

				if (daysAgo <= 2 && i % 4 == 0) {
					status = OrderStatus.PACKING;
					shipStatus = ShipmentStatus.NOT_CREATED;
					payStatus = (method == PaymentMethod.VNPAY) ? PaymentStatus.PAID : PaymentStatus.UNPAID;
					confirmedAt = clampToNow(createdAt.plusMinutes(12), now);
					packingStartedAt = clampToNow(createdAt.plusHours(1), now);
				} else if (daysAgo <= 4 && i % 4 == 1) {
					status = OrderStatus.CONFIRMED;
					shipStatus = ShipmentStatus.NOT_CREATED;
					payStatus = (method == PaymentMethod.VNPAY) ? PaymentStatus.PAID : PaymentStatus.UNPAID;
					confirmedAt = clampToNow(createdAt.plusMinutes(10), now);
				} else if (daysAgo <= 7 && i % 4 == 2) {
					status = OrderStatus.SHIPPING;
					shipStatus = ShipmentStatus.DELIVERING;
					payStatus = (method == PaymentMethod.VNPAY) ? PaymentStatus.PAID : PaymentStatus.UNPAID;
					confirmedAt = clampToNow(createdAt.plusMinutes(10), now);
					shippedAt = clampToNow(createdAt.plusHours(6), now);
					stockDeducted = true;
				} else {
					int roll = rng.nextInt(100);
					if (roll < 77) {
						status = OrderStatus.COMPLETED;
						shipStatus = ShipmentStatus.DELIVERED;
						payStatus = PaymentStatus.PAID;
						confirmedAt = clampToNow(createdAt.plusMinutes(10), now);
						shippedAt = clampToNow(createdAt.plusHours(5 + rng.nextInt(6)), now);
						int fulfillHours = 16 + rng.nextInt(40);
						completedAt = clampToNow(createdAt.plusHours(fulfillHours), now);
						deliveredAt = completedAt;
						stockDeducted = true;
					} else if (roll < 92) {
						status = OrderStatus.CANCELLED;
						shipStatus = ShipmentStatus.CANCELLED;
						cancelledAt = clampToNow(createdAt.plusHours(1 + rng.nextInt(4)), now);
						cancelReason = switch (i % 4) {
							case 0 -> "Khách thay đổi địa chỉ nhận hàng";
							case 1 -> "Khách đặt nhầm phân loại khối lượng";
							case 2 -> "Chờ giao hàng vượt nhu cầu sử dụng";
							default -> "Khách yêu cầu hủy trước khi đóng gói";
						};
						stockReleased = true;
						if (method == PaymentMethod.VNPAY) {
							if (refundPendingAssigned < 2 && daysAgo <= 14) {
								payStatus = PaymentStatus.REFUND_PENDING;
								vnpTxnStatusOverride = PaymentTransactionStatus.REFUND_PENDING;
								refundPendingAssigned++;
							} else if (refundedAssigned < 6) {
								payStatus = PaymentStatus.REFUNDED;
								vnpTxnStatusOverride = PaymentTransactionStatus.REFUNDED;
								refundedAssigned++;
							} else {
								payStatus = PaymentStatus.FAILED;
								vnpTxnStatusOverride = PaymentTransactionStatus.FAILED;
							}
						} else {
							payStatus = PaymentStatus.UNPAID;
						}
					} else {
						status = OrderStatus.FAILED;
						shipStatus = ShipmentStatus.DELIVERY_FAILED;
						payStatus = (method == PaymentMethod.VNPAY) ? PaymentStatus.PAID : PaymentStatus.UNPAID;
						confirmedAt = clampToNow(createdAt.plusMinutes(10), now);
						shippedAt = clampToNow(createdAt.plusHours(6), now);
						failedAt = clampToNow(createdAt.plusHours(24 + rng.nextInt(24)), now);
						stockDeducted = true;
						failReason = failReasons[rng.nextInt(failReasons.length)];
					}
				}

				if (payStatus == PaymentStatus.PAID || payStatus == PaymentStatus.REFUND_PENDING || payStatus == PaymentStatus.REFUNDED) {
					paidAt = clampToNow(createdAt.plusMinutes(3 + rng.nextInt(8)), now);
				}

				DeliveryMode deliveryMode;
				long shippingFeeVnd;
				String carrierLabel;
				if ("TP. Hồ Chí Minh".equals(province.name()) && rng.nextInt(100) < 10) {
					deliveryMode = DeliveryMode.WAREHOUSE_PICKUP;
					shippingFeeVnd = 0L;
					carrierLabel = "Nhận tại kho AgriTrace";
				} else if (rng.nextInt(100) < 48) {
					deliveryMode = DeliveryMode.FRESH_SAME_DAY;
					shippingFeeVnd = "TP. Hồ Chí Minh".equals(province.name()) ? 20000L : 25000L;
					carrierLabel = "AgriTrace Express";
				} else {
					deliveryMode = DeliveryMode.STANDARD_GHN;
					shippingFeeVnd = province.shippingFeeVnd();
					carrierLabel = "GHN Simulator";
				}

				Order order = Order.builder()
						.orderCode(code)
						.user(buyer)
						.idempotencyKey("IDEM-" + code)
						.cartHash("HASH-" + code)
						.orderStatus(status)
						.paymentMethod(method)
						.paymentStatus(payStatus)
						.deliveryMode(deliveryMode)
						.shipmentStatus(shipStatus)
						.recipientName(buyer.getFullName())
						.recipientPhone(buyer.getPhone() != null ? buyer.getPhone() : "0912000" + String.format("%03d", idx % 1000))
						.provinceId(province.provinceId())
						.provinceName(province.name())
						.districtId(province.districtBaseId() + (idx % 5))
						.districtName(district)
						.wardCode(String.valueOf(province.wardBaseCode() + (idx % 10)))
						.wardName("Phường " + (idx % 12 + 1))
						.addressLine("Số " + (idx % 180 + 1) + " " + street)
						.note(monthIndex >= 4 ? "Đơn cao điểm cuối năm — dữ liệu mô phỏng 6 tháng" : "Đơn dữ liệu mô phỏng chuỗi thời gian 6 tháng")
						.containsFresh(false)
						.totalWeightGrams(0)
						.subtotalVnd(0)
						.shippingFeeVnd(shippingFeeVnd)
						.totalAmountVnd(0)
						.carrierLabel(carrierLabel)
						.paidAt(paidAt)
						.confirmedAt(confirmedAt)
						.packingStartedAt(packingStartedAt)
						.shippedAt(shippedAt)
						.deliveredAt(deliveredAt)
						.completedAt(completedAt)
						.cancelledAt(cancelledAt)
						.cancelReason(cancelReason)
						.failedAt(failedAt)
						.stockDeducted(stockDeducted)
						.stockReleased(stockReleased)
						.deliveryFailReason(failReason)
						.createdAt(createdAt)
						.updatedAt(completedAt != null ? completedAt : (failedAt != null ? failedAt : (cancelledAt != null ? cancelledAt : clampToNow(createdAt.plusHours(1), now))))
						.build();

				// Slightly larger baskets in later months to sharpen revenue growth trend
				int maxLines = (monthIndex >= 3) ? 3 : 2;
				int lineCount = 1 + rng.nextInt(maxLines);
				boolean addedFlashSaleLine = false;
				for (int l = 0; l < lineCount; l++) {
					int qty = 1 + rng.nextInt(monthIndex >= 4 ? 4 : 3);
					AllocationStatus allocStatus;
					ProductBatch batch;
					SaleType saleType = SaleType.REGULAR;
					FlashSaleCampaign flashSale = null;

					if (status == OrderStatus.FAILED && shipStatus == ShipmentStatus.DELIVERY_FAILED) {
						allocStatus = AllocationStatus.DAMAGED_WRITTEN_OFF;
						batch = historicalBatches.get((i * 3 + l * 7) % historicalBatches.size());
					} else if (stockDeducted) {
						allocStatus = AllocationStatus.ISSUED;
						// Attach ~15% of COMPLETED orders to an overlapping historical Flash Sale campaign for KPI-005
						if (status == OrderStatus.COMPLETED && !addedFlashSaleLine && rng.nextInt(100) < 22) {
							FlashSaleCampaign match = findOverlappingCampaign(loadCampaigns, createdAt);
							if (match != null && match.getSoldQty() + qty <= match.getQuotaQty()) {
								saleType = SaleType.FLASH_SALE;
								flashSale = match;
								batch = match.getBatch();
								match.setSoldQty(match.getSoldQty() + qty);
								modifiedCampaigns.add(match);
								addedFlashSaleLine = true;
							} else {
								batch = historicalBatches.get((i * 3 + l * 7) % historicalBatches.size());
							}
						} else {
							batch = historicalBatches.get((i * 3 + l * 7) % historicalBatches.size());
						}
					} else if (stockReleased) {
						allocStatus = AllocationStatus.RELEASED;
						batch = historicalBatches.get((i * 3 + l * 7) % historicalBatches.size());
					} else {
						allocStatus = AllocationStatus.RESERVED;
						batch = pickSellableBatchForReservation(sellableLoadBatches, sellableCursor, qty);
						sellableCursor++;
						batch.setReservedQty(batch.getReservedQty() + qty);
						modifiedBatches.add(batch);
					}
					ProductSku sku = batch.getSku();
					long unitPrice = (flashSale != null) ? flashSale.getSalePriceVnd() : sku.getPriceVnd();
					addOrderLine(order, sku, batch, saleType, flashSale, qty, unitPrice, allocStatus, createdAt);
				}

				if (order.isContainsFresh() && order.getDeliveryMode() == DeliveryMode.STANDARD_GHN) {
					order.setDeliveryMode(DeliveryMode.FRESH_SAME_DAY);
					order.setShippingFeeVnd("TP. Hồ Chí Minh".equals(province.name()) ? 20000L : 25000L);
					order.setCarrierLabel("AgriTrace Express");
				}
				recalculateOrderTotals(order);
				newOrders.add(order);

				// Track per-order intended VNPay txn status via a parallel list? Compute directly from order.paymentStatus below!
				if (vnpTxnStatusOverride == PaymentTransactionStatus.REFUND_PENDING) {
					order.setNote("Chờ hoàn tiền VNPay — khách hủy sau thanh toán");
				} else if (vnpTxnStatusOverride == PaymentTransactionStatus.REFUNDED) {
					order.setNote("Đã hoàn tiền VNPay thành công");
				}
			}

			if (!modifiedBatches.isEmpty()) {
				productBatchRepository.saveAll(modifiedBatches);
			}
			if (!modifiedCampaigns.isEmpty()) {
				flashSaleCampaignRepository.saveAll(modifiedCampaigns);
			}
			List<Order> savedOrders = orderRepository.saveAll(newOrders);
			List<PaymentTransaction> newPaymentTxns = new ArrayList<>();
			for (int k = 0; k < savedOrders.size(); k++) {
				Order savedOrder = savedOrders.get(k);
				if (savedOrder.getPaymentMethod() == PaymentMethod.VNPAY) {
					PaymentTransactionStatus txnStatus = switch (savedOrder.getPaymentStatus()) {
						case PAID -> PaymentTransactionStatus.PAID;
						case REFUND_PENDING -> PaymentTransactionStatus.REFUND_PENDING;
						case REFUNDED -> PaymentTransactionStatus.REFUNDED;
						default -> PaymentTransactionStatus.FAILED;
					};
					boolean settled = txnStatus == PaymentTransactionStatus.PAID
							|| txnStatus == PaymentTransactionStatus.REFUND_PENDING
							|| txnStatus == PaymentTransactionStatus.REFUNDED;
					String bankCode = bankCodes[k % bankCodes.length];
					LocalDateTime refundedAt = (txnStatus == PaymentTransactionStatus.REFUNDED)
							? clampToNow(savedOrder.getUpdatedAt().plusHours(4), now)
							: null;
					newPaymentTxns.add(PaymentTransaction.builder()
							.order(savedOrder)
							.provider("VNPAY")
							.txnRef("VNP-" + savedOrder.getOrderCode())
							.amountVnd(savedOrder.getTotalAmountVnd())
							.status(txnStatus)
							.vnpTransactionNo(settled ? "1490" + String.format("%04d", savedOrder.getId()) : null)
							.vnpBankCode(settled ? bankCode : null)
							.vnpResponseCode(settled ? "00" : "24")
							.vnpTransactionStatus(settled ? "00" : "02")
							.clientIp("127.0.0.1")
							.expireAt(savedOrder.getCreatedAt().plusMinutes(15))
							.querydrAttempts(0)
							.refundReason(txnStatus == PaymentTransactionStatus.REFUND_PENDING || txnStatus == PaymentTransactionStatus.REFUNDED
									? "Khách hủy đơn đã thanh toán VNPay" : null)
							.refundRef(txnStatus == PaymentTransactionStatus.REFUNDED ? "REF-" + savedOrder.getOrderCode() : null)
							.refundedAt(refundedAt)
							.createdAt(savedOrder.getCreatedAt())
							.updatedAt(savedOrder.getUpdatedAt())
							.build());
				}
			}
			if (!newPaymentTxns.isEmpty()) {
				paymentTransactionRepository.saveAll(newPaymentTxns);
			}
			log.info("DataSeeder: added {} load-test orders across 6 months ({} VNPay txns, {} batches reserved, {} Flash Sale campaigns updated).",
					savedOrders.size(), newPaymentTxns.size(), modifiedBatches.size(), modifiedCampaigns.size());
		}

		// 6. Seed baseline monitoring AuditLogs if none exist yet
		if (auditLogRepository.count() == 0) {
			seedLoadAuditLogs(admin, now);
		}
	}

	private void seedLoadUsers(LocalDateTime now, Random rng) {
		String encodedPwd = passwordEncoder.encode(LOAD_CUSTOMER_PASSWORD);
		List<User> toSave = new ArrayList<>();

		// 2 additional RBAC operator admins
		String[][] adminSpecs = {
				{ "Phạm Minh Tuấn", "ops@agritrace.vn", "0901000002" },
				{ "Lê Hoàng Yến", "finance@agritrace.vn", "0901000003" }
		};
		for (int i = 0; i < adminSpecs.length; i++) {
			if (!userRepository.existsByEmailIgnoreCase(adminSpecs[i][1])) {
				toSave.add(User.builder()
						.fullName(adminSpecs[i][0])
						.email(adminSpecs[i][1])
						.passwordHash(encodedPwd)
						.phone(adminSpecs[i][2])
						.role(Role.ROLE_ADMIN)
						.locked(false)
						.sessionVersion(1)
						.createdAt(now.minusDays(175 - i * 10L))
						.updatedAt(now)
						.build());
			}
		}

		// 26 realistic Vietnamese customers (last 2 locked to demonstrate user status control)
		String[][] customerSpecs = {
				{ "Trần Thị Thu Hà", "thuha.tran@gmail.com", "0913100001" },
				{ "Nguyễn Hoàng Nam", "hoangnam.nguyen@gmail.com", "0913100002" },
				{ "Lê Minh Khoa", "minhkhoa.le@gmail.com", "0913100003" },
				{ "Phạm Ngọc Mai", "ngocmai.pham@gmail.com", "0913100004" },
				{ "Vũ Quốc Dũng", "quocdung.vu@gmail.com", "0913100005" },
				{ "Đặng Thanh Tâm", "thanhtam.dang@gmail.com", "0913100006" },
				{ "Bùi Gia Huy", "giahuy.bui@gmail.com", "0913100007" },
				{ "Đỗ Phương Linh", "phuonglinh.do@gmail.com", "0913100008" },
				{ "Hoàng Tuấn Anh", "tuananh.hoang@gmail.com", "0913100009" },
				{ "Hồ Bảo Trâm", "baotram.ho@gmail.com", "0913100010" },
				{ "Ngô Đức Thịnh", "ducthinh.ngo@gmail.com", "0913100011" },
				{ "Dương Khánh Vy", "khanhvy.duong@gmail.com", "0913100012" },
				{ "Lý Văn Phúc", "vanphuc.ly@gmail.com", "0913100013" },
				{ "Phan Mỹ Duyên", "myduyen.phan@gmail.com", "0913100014" },
				{ "Võ Anh Kiệt", "anhkiet.vo@gmail.com", "0913100015" },
				{ "Trương Thảo Nguyên", "thaonguyen.truong@gmail.com", "0913100016" },
				{ "Cao Nhật Minh", "nhatminh.cao@gmail.com", "0913100017" },
				{ "Huỳnh Kim Ngân", "kimngan.huynh@gmail.com", "0913100018" },
				{ "Lương Hải Đăng", "haidang.luong@gmail.com", "0913100019" },
				{ "Mai Quỳnh Anh", "quynhanh.mai@gmail.com", "0913100020" },
				{ "Tạ Văn Hậu", "vanhau.ta@gmail.com", "0913100021" },
				{ "Đinh Thị Lan", "lan.dinh@gmail.com", "0913100022" },
				{ "Nguyễn Tấn Phát", "tanphat.nguyen@gmail.com", "0913100023" },
				{ "Trần Ngọc Bích", "ngocbich.tran@gmail.com", "0913100024" },
				{ "Phùng Văn Sơn", "vanson.phung@gmail.com", "0913100025" },
				{ "Kiều Thúy Hằng", "thuyhang.kieu@gmail.com", "0913100026" }
		};
		for (int i = 0; i < customerSpecs.length; i++) {
			if (!userRepository.existsByEmailIgnoreCase(customerSpecs[i][1])) {
				boolean locked = i >= customerSpecs.length - 2;
				int daysAgo = 15 + (int) Math.round((customerSpecs.length - i) * 6.0) + rng.nextInt(5);
				LocalDateTime createdAt = clampToNow(now.minusDays(Math.min(180, daysAgo)), now);
				toSave.add(User.builder()
						.fullName(customerSpecs[i][0])
						.email(customerSpecs[i][1])
						.passwordHash(encodedPwd)
						.phone(customerSpecs[i][2])
						.role(Role.ROLE_USER)
						.locked(locked)
						.sessionVersion(1)
						.createdAt(createdAt)
						.updatedAt(now)
						.build());
			}
		}
		if (!toSave.isEmpty()) {
			userRepository.saveAll(toSave);
			log.info("DataSeeder: added {} load-test users (admins + customers).", toSave.size());
		}
	}

	private List<FlashSaleCampaign> seedLoadFlashSaleCampaigns(List<ProductBatch> allBatches, LocalDateTime now) {
		List<FlashSaleCampaign> existing = flashSaleCampaignRepository.findAll();
		boolean alreadySeeded = existing.stream()
				.anyMatch(c -> c.getTitle() != null && c.getTitle().startsWith("[FS-6M]"));
		if (alreadySeeded) {
			return existing;
		}
		List<ProductBatch> eligible = allBatches.stream()
				.filter(b -> b.getBatchCode().startsWith("LOAD-LOT-")
						&& (b.getStatus() == BatchStatus.SAFE || b.getStatus() == BatchStatus.NEAR_EXPIRY))
				.toList();
		if (eligible.isEmpty()) {
			return existing;
		}
		List<FlashSaleCampaign> created = new ArrayList<>();
		String[] labels = {
				"[FS-6M] Tuần lễ Nông sản Sạch tháng 7",
				"[FS-6M] Giải cứu Rau củ Đà Lạt tháng 8",
				"[FS-6M] Siêu hội Trái cây Mùa thu tháng 9",
				"[FS-6M] Flash Sale Đặc sản Vùng miền 10.10",
				"[FS-6M] Tuần lễ Hữu cơ Đỉnh cao 11.11",
				"[FS-6M] Ưu đãi Giáng sinh Nông sản Việt 12.12",
				"[FS-6M] Giờ vàng Cuối năm - Đợt 1",
				"[FS-6M] Giờ vàng Cuối năm - Đợt 2"
		};
		int[] startDaysAgo = { 165, 138, 108, 78, 48, 20, 9, 3 };
		int[] durationDays = { 12, 12, 12, 14, 14, 12, 6, 6 };
		for (int i = 0; i < labels.length; i++) {
			ProductBatch batch = eligible.get((i * 7) % eligible.size());
			long basePrice = batch.getSku().getPriceVnd();
			int discount = 20 + (i % 4) * 5;
			long salePrice = FlashSaleService.calculateSalePriceVnd(basePrice, discount);
			LocalDateTime startAt = now.minusDays(startDaysAgo[i]);
			LocalDateTime endAt = startAt.plusDays(durationDays[i]);
			boolean isActive = !endAt.isBefore(now);
			created.add(flashSaleCampaignRepository.save(FlashSaleCampaign.builder()
					.batch(batch)
					.title(labels[i])
					.discountPercent(discount)
					.salePriceVnd(salePrice)
					.quotaQty(35 + (i * 5))
					.reservedQty(0)
					.soldQty(0)
					.maxQtyPerUser(3)
					.startAt(startAt)
					.endAt(endAt)
					.active(isActive)
					.createdBy(ADMIN_EMAIL)
					.createdAt(startAt.minusHours(6))
					.updatedAt(now)
					.build()));
		}
		List<FlashSaleCampaign> combined = new ArrayList<>(existing);
		combined.addAll(created);
		return combined;
	}

	private void seedLoadAuditLogs(User admin, LocalDateTime now) {
		List<AuditLog> entries = new ArrayList<>(List.of(
				AuditLog.builder().actorUserId(admin.getId()).actorEmail(admin.getEmail())
						.module("INVENTORY").action("BATCH_RECALL_ACTIVATED").targetRef("AT-CC-REC-001")
						.severity(AuditSeverity.CRITICAL).details("Kích hoạt thu hồi lô cà chua bi do lệch độ ẩm kho mát")
						.createdAt(now.minusDays(1)).build(),
				AuditLog.builder().actorUserId(admin.getId()).actorEmail(admin.getEmail())
						.module("PAYMENT").action("VNPAY_RECON_ESCALATED").targetRef(RECON_DEMO_TXN_REF)
						.severity(AuditSeverity.WARNING).details("Quá thời gian QueryDR lần 2 — chuyển đối soát thủ công")
						.createdAt(now.minusDays(1).plusMinutes(30)).build(),
				AuditLog.builder().actorUserId(admin.getId()).actorEmail(admin.getEmail())
						.module("SECURITY").action("USER_ACCOUNT_LOCKED").targetRef("vanson.phung@gmail.com")
						.severity(AuditSeverity.WARNING).details("Khóa tạm thời do đăng nhập sai nhiều lần")
						.createdAt(now.minusDays(4)).build(),
				AuditLog.builder().actorUserId(admin.getId()).actorEmail(admin.getEmail())
						.module("SECURITY").action("USER_ACCOUNT_LOCKED").targetRef("thuyhang.kieu@gmail.com")
						.severity(AuditSeverity.WARNING).details("Khóa tài khoản theo yêu cầu rà soát bảo mật")
						.createdAt(now.minusDays(7)).build(),
				AuditLog.builder().actorUserId(admin.getId()).actorEmail(admin.getEmail())
						.module("FLASH_SALE").action("CAMPAIGN_CREATED").targetRef("FS-12-12")
						.severity(AuditSeverity.INFO).details("Khởi tạo chiến dịch Flash Sale cao điểm cuối năm 12.12")
						.createdAt(now.minusDays(20)).build(),
				AuditLog.builder().actorUserId(admin.getId()).actorEmail(admin.getEmail())
						.module("INVENTORY").action("BATCH_DISPOSED").targetRef("AT-CC-DSP-001")
						.severity(AuditSeverity.INFO).details("Lập phiếu tiêu hủy lô quá hạn bảo quản")
						.createdAt(now.minusDays(5)).build(),
				AuditLog.builder().actorUserId(admin.getId()).actorEmail(admin.getEmail())
						.module("PAYMENT").action("VNPAY_REFUND_COMPLETED").targetRef("REF-LOAD-ORD-0200")
						.severity(AuditSeverity.INFO).details("Hoàn tất hoàn tiền VNPay cho đơn hủy trước đóng gói")
						.createdAt(now.minusDays(12)).build(),
				AuditLog.builder().actorUserId(admin.getId()).actorEmail(admin.getEmail())
						.module("SETTINGS").action("THRESHOLD_UPDATED").targetRef("D2_FRESH_NEAR_EXPIRY_DAYS")
						.severity(AuditSeverity.INFO).details("Xác nhận ngưỡng cận hạn nhóm tươi sống là 2 ngày")
						.createdAt(now.minusDays(45)).build(),
				AuditLog.builder().actorUserId(admin.getId()).actorEmail(admin.getEmail())
						.module("SECURITY").action("FAILED_LOGIN_SPIKE").targetRef("103.56.158.12")
						.severity(AuditSeverity.CRITICAL).details("Cảnh báo tăng đột biến đăng nhập sai mật khẩu từ một IP")
						.createdAt(now.minusDays(18)).build(),
				AuditLog.builder().actorUserId(admin.getId()).actorEmail(admin.getEmail())
						.module("CATALOG").action("BULK_IMPORT_VALIDATED").targetRef("LOAD-88-PRODUCTS")
						.severity(AuditSeverity.INFO).details("Đồng bộ 88 sản phẩm nông sản sạch cùng 220 lô truy xuất")
						.createdAt(now.minusDays(2)).build()
		));

		String[][] extraTemplates = {
				{"PAYMENT", "VNPAY_SIGNATURE_INVALID", "CRITICAL", "Từ chối callback VNPay do sai chữ ký HMAC-SHA512"},
				{"PAYMENT", "PAYMENT_AMOUNT_MISMATCH", "CRITICAL", "Số tiền callback VNPay không khớp tổng đơn hàng đã chốt"},
				{"SECURITY", "FAILED_LOGIN_THRESHOLD", "WARNING", "Phát hiện 5 lần đăng nhập thất bại trong 5 phút"},
				{"QR", "ABNORMAL_QR_ACCESS", "WARNING", "Cảnh báo truy cập bất thường 20+ lượt cùng mã QR trong 1 phút"},
				{"ORDER", "ORDER_CANCEL_SPIKE", "WARNING", "Tài khoản khách hàng hủy từ 3 đơn trong 24 giờ"},
				{"ORDER", "FEFO_HANDOVER_VERIFIED", "INFO", "Kiểm tra hạn giao BR-175 và xuất kho FEFO thành công"},
				{"INVENTORY", "NEAR_EXPIRY_ALERT_TRIGGERED", "INFO", "Ghi nhận lô cận hạn đủ điều kiện mở Flash Sale cuối ngày"},
				{"AUTH", "PASSWORD_RESET_REQUESTED", "INFO", "Gửi liên kết đặt lại mật khẩu dùng một lần (15 phút)"},
				{"SECURITY", "ACCESS_DENIED_ADMIN_API", "WARNING", "Từ chối truy cập trái phép API quản trị từ tài khoản thường"},
				{"PAYMENT", "VNPAY_QUERYDR_VERIFIED", "INFO", "Đối soát QueryDR VNPay thành công và cập nhật trạng thái đơn"}
		};
		Random rng = new Random(20270101L);
		for (int i = 1; i <= 35; i++) {
			String[] tpl = extraTemplates[i % extraTemplates.length];
			int daysAgo = (i <= 24) ? rng.nextInt(28) + 1 : (30 + rng.nextInt(120));
			entries.add(AuditLog.builder()
					.actorUserId(admin.getId())
					.actorEmail(admin.getEmail())
					.module(tpl[0])
					.action(tpl[1])
					.targetRef(tpl[0] + "-EVT-" + String.format("%03d", i))
					.severity(AuditSeverity.valueOf(tpl[2]))
					.details(tpl[3])
					.createdAt(now.minusDays(daysAgo).minusHours(rng.nextInt(12)))
					.build());
		}

		auditLogRepository.saveAll(entries);
	}

	private static int[] allocateMonthlyOrderCounts(int total) {
		double[] weights = { 36, 50, 66, 84, 106, 124 };
		double sumWeights = 0;
		for (double w : weights) {
			sumWeights += w;
		}
		int[] counts = new int[6];
		int assigned = 0;
		for (int i = 0; i < 6; i++) {
			counts[i] = (int) Math.floor(total * weights[i] / sumWeights);
			assigned += counts[i];
		}
		int remainder = total - assigned;
		for (int i = 5; remainder > 0; i = (i == 0 ? 5 : i - 1)) {
			counts[i]++;
			remainder--;
		}
		return counts;
	}

	private static LocalDateTime clampToNow(LocalDateTime candidate, LocalDateTime max) {
		return candidate.isAfter(max) ? max : candidate;
	}

	private static User pickCustomerWeighted(List<User> customers, Random rng) {
		int size = customers.size();
		if (size == 1) {
			return customers.get(0);
		}
		// Square random value to concentrate ~50% of orders on repeat loyal buyers
		double r = rng.nextDouble();
		int index = (int) Math.floor(r * r * size);
		return customers.get(Math.min(size - 1, Math.max(0, index)));
	}

	private static ProvinceProfile pickProvinceWeighted(List<ProvinceProfile> provinces, Random rng) {
		int totalWeight = provinces.stream().mapToInt(ProvinceProfile::weight).sum();
		int target = rng.nextInt(totalWeight);
		int acc = 0;
		for (ProvinceProfile p : provinces) {
			acc += p.weight();
			if (target < acc) {
				return p;
			}
		}
		return provinces.get(0);
	}

	private static FlashSaleCampaign findOverlappingCampaign(List<FlashSaleCampaign> campaigns, LocalDateTime timestamp) {
		for (FlashSaleCampaign c : campaigns) {
			if (!timestamp.isBefore(c.getStartAt()) && !timestamp.isAfter(c.getEndAt())) {
				return c;
			}
		}
		return null;
	}

	private static String formatWeightLabel(String unit, int weightGrams) {
		String weightText = (weightGrams >= 1000 && weightGrams % 1000 == 0)
				? (weightGrams / 1000) + "kg"
				: weightGrams + "g";
		return unit + " " + weightText;
	}

	private List<ProvinceProfile> buildProvinceProfiles() {
		return List.of(
				new ProvinceProfile(202, "TP. Hồ Chí Minh", 1442, 20101, 20000L, 34,
						new String[] { "Quận 1", "Quận 3", "Quận 7", "Bình Thạnh", "TP. Thủ Đức" },
						new String[] { "Đường Lê Lợi", "Đường Nguyễn Huệ", "Đường Nguyễn Thị Thập", "Đường Phan Xích Long", "Đường Võ Văn Ngân" }),
				new ProvinceProfile(201, "Hà Nội", 1482, 10101, 32000L, 20,
						new String[] { "Ba Đình", "Cầu Giấy", "Đống Đa", "Hoàn Kiếm" },
						new String[] { "Đường Kim Mã", "Đường Xuân Thủy", "Phố Thái Hà", "Phố Tràng Tiền" }),
				new ProvinceProfile(203, "Đà Nẵng", 1526, 40101, 29000L, 10,
						new String[] { "Hải Châu", "Thanh Khê", "Sơn Trà" },
						new String[] { "Đường Bạch Đằng", "Đường Nguyễn Văn Linh", "Đường Võ Nguyên Giáp" }),
				new ProvinceProfile(220, "Cần Thơ", 1568, 55010, 26000L, 7,
						new String[] { "Ninh Kiều", "Cái Răng" },
						new String[] { "Đại lộ Hòa Bình", "Đường 30 Tháng 4" }),
				new ProvinceProfile(205, "Bình Dương", 1538, 44010, 24000L, 7,
						new String[] { "Thủ Dầu Một", "Dĩ An" },
						new String[] { "Đại lộ Bình Dương", "Đường Nguyễn An Ninh" }),
				new ProvinceProfile(207, "Đồng Nai", 1546, 46010, 24000L, 6,
						new String[] { "Biên Hòa", "Long Thành" },
						new String[] { "Đường Phạm Văn Thuận", "Đường Đồng Khởi" }),
				new ProvinceProfile(208, "Lâm Đồng", 1552, 42010, 26000L, 5,
						new String[] { "TP. Đà Lạt", "TP. Bảo Lộc" },
						new String[] { "Đường Trần Phú", "Đường Phan Đình Phùng" }),
				new ProvinceProfile(224, "Hải Phòng", 1602, 31010, 34000L, 4,
						new String[] { "Lê Chân", "Ngô Quyền" },
						new String[] { "Đường Lạch Tray", "Đường Điện Biên Phủ" }),
				new ProvinceProfile(228, "Khánh Hòa", 1620, 58010, 30000L, 4,
						new String[] { "TP. Nha Trang" },
						new String[] { "Đường Trần Phú", "Đường Lê Thánh Tôn" }),
				new ProvinceProfile(206, "Bà Rịa - Vũng Tàu", 1542, 72010, 25000L, 3,
						new String[] { "TP. Vũng Tàu" },
						new String[] { "Đường Ba Cu", "Đường Thùy Vân" })
		);
	}

	private static String pexels(long photoId) {
		return "https://images.pexels.com/photos/" + photoId + "/pexels-photo-" + photoId + ".jpeg?auto=compress&cs=tinysrgb&w=800";
	}

	private List<LoadProductSpec> buildLoadProductSpecs() {
		return List.of(
				// Rau củ tươi (14 sản phẩm, FRESH) — ảnh thực tế từ Pexels
				new LoadProductSpec("rau-cu-tuoi", "FRM-DALAT", "Cà rốt baby Đà Lạt", "ca-rot-baby-da-lat", "Đà Lạt, Lâm Đồng", "VietGAP", DeliveryGroup.FRESH, pexels(41499025), 36000L, 500, 1000, "Túi"),
				new LoadProductSpec("rau-cu-tuoi", "FRM-DALAT", "Bông cải xanh hữu cơ Đà Lạt", "bong-cai-xanh-huu-co-da-lat", "Đà Lạt, Lâm Đồng", "Organic", DeliveryGroup.FRESH, pexels(30280330), 45000L, 400, 800, "Búp"),
				new LoadProductSpec("rau-cu-tuoi", "FRM-CAUDAT", "Bí đỏ hồ lô Cầu Đất", "bi-do-ho-lo-cau-dat", "Cầu Đất, Lâm Đồng", "VietGAP", DeliveryGroup.FRESH, IMG_SQUASH, 32000L, 1000, 2000, "Quả"),
				new LoadProductSpec("rau-cu-tuoi", "FRM-DALAT", "Khoai tây bi Đà Lạt", "khoai-tay-bi-da-lat", "Đà Lạt, Lâm Đồng", "VietGAP", DeliveryGroup.FRESH, pexels(36400786), 38000L, 500, 1000, "Túi"),
				new LoadProductSpec("rau-cu-tuoi", "FRM-CAUDAT", "Củ cải trắng Đà Lạt", "cu-cai-trang-da-lat", "Cầu Đất, Lâm Đồng", "VietGAP", DeliveryGroup.FRESH, IMG_RADISH_WHITE, 30000L, 500, 1000, "Túi"),
				new LoadProductSpec("rau-cu-tuoi", "FRM-DALAT", "Rau xanh hữu cơ thủy canh Đà Lạt", "rau-xanh-huu-co-thuy-canh", "Đà Lạt, Lâm Đồng", "Organic", DeliveryGroup.FRESH, pexels(38384709), 42000L, 300, 600, "Gói"),
				new LoadProductSpec("rau-cu-tuoi", "FRM-DALAT", "Cà chua bi Berrymato Đà Lạt", "ca-chua-bi-berrymato-da-lat", "Đà Lạt, Lâm Đồng", "VietGAP", DeliveryGroup.FRESH, pexels(38384710), 46000L, 350, 700, "Hộp"),
				new LoadProductSpec("rau-cu-tuoi", "FRM-CAUDAT", "Ớt chuông đỏ Đà Lạt", "ot-chuong-do-da-lat", "Đà Lạt, Lâm Đồng", "GlobalGAP", DeliveryGroup.FRESH, pexels(18640811), 58000L, 500, 1000, "Khay"),
				new LoadProductSpec("rau-cu-tuoi", "FRM-DALAT", "Combo củ dền đỏ & rau củ tươi", "combo-cu-den-rau-cu-tuoi", "Đà Lạt, Lâm Đồng", "Organic", DeliveryGroup.FRESH, pexels(41679955), 69000L, 1000, 2000, "Giỏ"),
				new LoadProductSpec("rau-cu-tuoi", "FRM-CAUDAT", "Su hào xanh Cầu Đất", "su-hao-xanh-cau-dat", "Cầu Đất, Lâm Đồng", "VietGAP", DeliveryGroup.FRESH, IMG_KOHLRABI, 29000L, 500, 1000, "Túi"),
				new LoadProductSpec("rau-cu-tuoi", "FRM-DONGTHAP", "Mướp hương hữu cơ Đồng Tháp", "muop-huong-huu-co-dong-thap", "Đồng Tháp", "VietGAP", DeliveryGroup.FRESH, IMG_LOOFAH, 34000L, 500, 1000, "Túi"),
				new LoadProductSpec("rau-cu-tuoi", "FRM-DALAT", "Hành tây tím Đà Lạt", "hanh-tay-tim-da-lat", "Đà Lạt, Lâm Đồng", "VietGAP", DeliveryGroup.FRESH, pexels(38709102), 33000L, 500, 1000, "Túi"),
				new LoadProductSpec("rau-cu-tuoi", "FRM-CAUDAT", "Bí ngô xanh vàng Cầu Đất", "bi-ngo-xanh-vang-cau-dat", "Cầu Đất, Lâm Đồng", "VietGAP", DeliveryGroup.FRESH, pexels(5641210), 44000L, 1000, 2000, "Quả"),
				new LoadProductSpec("rau-cu-tuoi", "FRM-DAKLAK", "Bí ngòi & cà tím hữu cơ", "bi-ngoi-ca-tim-huu-co", "Đắk Lắk", "Organic", DeliveryGroup.FRESH, pexels(34476509), 52000L, 600, 1200, "Khay"),
				new LoadProductSpec("rau-cu-tuoi", "FRM-DONGTHAP", "Bắp ngô ngọt vàng tươi", "bap-ngo-ngot-vang-tuoi", "Đồng Tháp", "VietGAP", DeliveryGroup.FRESH, pexels(5648605), 34000L, 500, 1000, "Túi"),

				// Trái cây (14 sản phẩm, FRESH) — ảnh thực tế Pexels + ảnh người dùng cung cấp
				new LoadProductSpec("trai-cay", "FRM-DONGTHAP", "Vải thiều tươi tuyển chọn", "vai-thieu-tuoi-tuyen-chon", "Hải Dương / Đồng Tháp", "VietGAP", DeliveryGroup.FRESH, IMG_LYCHEE, 78000L, 1000, 2000, "Hộp"),
				new LoadProductSpec("trai-cay", "FRM-DONGTHAP", "Dứa mật chín cây đóng gói", "dua-mat-chin-cay-dong-goi", "Tiền Giang", "VietGAP", DeliveryGroup.FRESH, pexels(40082914), 48000L, 1000, 2000, "Quả"),
				new LoadProductSpec("trai-cay", "FRM-DONGTHAP", "Cam quýt vàng mọng nước", "cam-quyt-vang-mong-nuoc", "Vĩnh Long", "VietGAP", DeliveryGroup.FRESH, IMG_MANDARIN, 65000L, 1000, 2000, "Túi"),
				new LoadProductSpec("trai-cay", "FRM-DONGTHAP", "Dưa hấu không hạt Long An", "dua-hau-khong-hat-long-an", "Long An", "VietGAP", DeliveryGroup.FRESH, IMG_WATERMELON, 55000L, 2000, 4000, "Quả"),
				new LoadProductSpec("trai-cay", "FRM-DALAT", "Combo dâu tây, cam & mơ Đà Lạt", "combo-dau-tay-cam-mo", "Đà Lạt, Lâm Đồng", "VietGAP", DeliveryGroup.FRESH, pexels(27919295), 138000L, 1000, 2000, "Hộp"),
				new LoadProductSpec("trai-cay", "FRM-DONGTHAP", "Táo đỏ Fuji tươi", "tao-do-fuji-tuoi", "Ninh Thuận", "GlobalGAP", DeliveryGroup.FRESH, IMG_APPLE_RED, 95000L, 1000, 2000, "Khay"),
				new LoadProductSpec("trai-cay", "FRM-DALAT", "Chuối Laba chín cây Đà Lạt", "chuoi-laba-chin-cay-da-lat", "Đà Lạt, Lâm Đồng", "VietGAP", DeliveryGroup.FRESH, IMG_BANANA_LABA, 46000L, 1000, 2000, "Nải"),
				new LoadProductSpec("trai-cay", "FRM-DONGTHAP", "Vải thiều chín mọng loại 1", "vai-thieu-chin-mong-loai-1", "Bắc Giang", "OCOP", DeliveryGroup.FRESH, pexels(41133182), 92000L, 1000, 2000, "Khay"),
				new LoadProductSpec("trai-cay", "FRM-DONGTHAP", "Xoài & dưa hấu tươi chín cây", "xoai-dua-hau-chin-cay", "Đồng Tháp", "VietGAP", DeliveryGroup.FRESH, pexels(35759877), 76000L, 1500, 3000, "Combo"),
				new LoadProductSpec("trai-cay", "FRM-DONGTHAP", "Chuối, nho & táo hữu cơ", "chuoi-nho-tao-huu-co", "Bến Tre", "Organic", DeliveryGroup.FRESH, pexels(28990022), 98000L, 1200, 2400, "Giỏ"),
				new LoadProductSpec("trai-cay", "FRM-DONGTHAP", "Chuối xanh miền Tây", "chuoi-xanh-mien-tay", "Bến Tre", "VietGAP", DeliveryGroup.FRESH, IMG_BANANA_GREEN, 38000L, 1000, 2000, "Nải"),
				new LoadProductSpec("trai-cay", "FRM-CAUDAT", "Cam quýt giống Nhật tuyển chọn", "cam-quyt-giong-nhat", "Lâm Đồng", "GlobalGAP", DeliveryGroup.FRESH, pexels(34996889), 118000L, 1000, 2000, "Hộp"),
				new LoadProductSpec("trai-cay", "FRM-DALAT", "Mâm dưa hấu, dâu tây & cam mật", "mam-dua-hau-dau-tay-cam-mat", "Đà Lạt, Lâm Đồng", "VietGAP", DeliveryGroup.FRESH, pexels(14417917), 159000L, 1500, 3000, "Hộp"),
				new LoadProductSpec("trai-cay", "FRM-DONGTHAP", "Sầu riêng Ri6 Tiền Giang", "sau-rieng-ri6-tien-giang", "Tiền Giang", "OCOP, VietGAP", DeliveryGroup.FRESH, IMG_DURIAN, 185000L, 1500, 3000, "Quả"),
				new LoadProductSpec("trai-cay", "FRM-DONGTHAP", "Mít Thái chín cây Tiền Giang", "mit-thai-chin-cay-tien-giang", "Tiền Giang", "VietGAP", DeliveryGroup.FRESH, IMG_JACKFRUIT, 68000L, 1000, 2000, "Khay"),
				new LoadProductSpec("trai-cay", "FRM-DALAT", "Lê xanh tươi tuyển chọn", "le-xanh-tuoi-tuyen-chon", "Đà Lạt, Lâm Đồng", "GlobalGAP", DeliveryGroup.FRESH, IMG_PEAR, 88000L, 1000, 2000, "Hộp"),

				// Gạo & ngũ cốc (14 sản phẩm, STANDARD) — ảnh thực tế Pexels + ảnh người dùng cung cấp
				new LoadProductSpec("gao-ngu-coc", "FRM-SOCTRANG", "Gạo Jasmine thơm Long An", "gao-jasmine-long-an", "Long An", "VietGAP", DeliveryGroup.STANDARD, pexels(36346840), 72000L, 2000, 5000, "Túi"),
				new LoadProductSpec("gao-ngu-coc", "FRM-SOCTRANG", "Gạo trắng & gạo đỏ Tây Bắc", "gao-trang-gao-do-tay-bac", "Điện Biên", "OCOP", DeliveryGroup.STANDARD, pexels(4110260), 78000L, 1000, 2000, "Túi"),
				new LoadProductSpec("gao-ngu-coc", "FRM-SOCTRANG", "Gạo Japonica hữu cơ giống Nhật", "gao-japonica-huu-co", "Sóc Trăng", "Organic", DeliveryGroup.STANDARD, pexels(4187615), 95000L, 2000, 5000, "Túi"),
				new LoadProductSpec("gao-ngu-coc", "FRM-SOCTRANG", "Gạo Séng Cù Lào Cai đặc sản", "gao-seng-cu-lao-cai", "Lào Cai", "OCOP 4*", DeliveryGroup.STANDARD, pexels(7851798), 112000L, 2000, 5000, "Túi"),
				new LoadProductSpec("gao-ngu-coc", "FRM-SOCTRANG", "Gạo lứt hạt dài phơi nắng", "gao-lut-hat-dai-phoi-nang", "Sóc Trăng", "Organic", DeliveryGroup.STANDARD, pexels(18446086), 68000L, 1000, 2000, "Túi"),
				new LoadProductSpec("gao-ngu-coc", "FRM-SOCTRANG", "Combo tam sắc gạo hữu cơ", "combo-tam-sac-gao-huu-co", "Sóc Trăng", "OCOP", DeliveryGroup.STANDARD, pexels(4110255), 125000L, 1500, 3000, "Hộp"),
				new LoadProductSpec("gao-ngu-coc", "FRM-SOCTRANG", "Gạo thơm phơi nắng khay tre", "gao-thom-phoi-nang-khay-tre", "Sóc Trăng", "VietGAP", DeliveryGroup.STANDARD, pexels(40328787), 86000L, 2000, 5000, "Túi"),
				new LoadProductSpec("gao-ngu-coc", "FRM-DAKLAK", "Đậu xanh nguyên vỏ hữu cơ", "dau-xanh-nguyen-vo", "Đắk Lắk", "Organic", DeliveryGroup.STANDARD, pexels(6596345), 48000L, 500, 1000, "Hũ"),
				new LoadProductSpec("gao-ngu-coc", "FRM-DAKLAK", "Đậu đỏ hữu cơ 500g", "dau-do-huu-co-500g", "Đắk Lắk", "Organic", DeliveryGroup.STANDARD, IMG_RED_BEANS, 54000L, 500, 1000, "Túi"),
				new LoadProductSpec("gao-ngu-coc", "FRM-CAUDAT", "Ngũ cốc nguyên hạt hỗn hợp", "ngu-coc-nguyen-hat-hon-hop", "Lâm Đồng", "Organic", DeliveryGroup.STANDARD, pexels(1192037), 79000L, 500, 1000, "Hộp"),
				new LoadProductSpec("gao-ngu-coc", "FRM-DAKLAK", "Hạt hạnh nhân nguyên vị", "hat-hanh-nhan-nguyen-vi", "Đắk Lắk", "HACCP, OCOP", DeliveryGroup.STANDARD, pexels(6596346), 159000L, 500, 1000, "Hũ"),
				new LoadProductSpec("gao-ngu-coc", "FRM-DAKLAK", "Hạt óc chó nhân tuyển chọn", "hat-oc-cho-nhan-tuyen-chon", "Đắk Lắk", "HACCP", DeliveryGroup.STANDARD, pexels(6660245), 148000L, 300, 600, "Hũ"),
				new LoadProductSpec("gao-ngu-coc", "FRM-SOCTRANG", "Hạt lanh nâu hữu cơ", "hat-lanh-nau-huu-co", "Sóc Trăng", "Organic", DeliveryGroup.STANDARD, pexels(8585153), 84000L, 500, 1000, "Túi"),
				new LoadProductSpec("gao-ngu-coc", "FRM-DONGTHAP", "Hạt hướng dương & diêm mạch", "hat-huong-duong-diem-mach", "Đồng Tháp", "VietGAP", DeliveryGroup.STANDARD, pexels(7421114), 96000L, 300, 600, "Hũ"),

				// Gia vị Việt (14 sản phẩm, STANDARD) — bỏ món nước chấm/sốt, chỉ giữ nông sản gia vị
				new LoadProductSpec("gia-vi-viet", "FRM-PHUQUOC", "Quế thanh Yên Bái tuyển chọn", "que-thanh-yen-bai", "Yên Bái", "OCOP", DeliveryGroup.STANDARD, pexels(6176579), 64000L, 150, 300, "Hộp"),
				new LoadProductSpec("gia-vi-viet", "FRM-PHUQUOC", "Bột quế hữu cơ mịn", "bot-que-huu-co-min", "Yên Bái", "Organic", DeliveryGroup.STANDARD, pexels(6176575), 69000L, 150, 300, "Hũ"),
				new LoadProductSpec("gia-vi-viet", "FRM-PHUQUOC", "Quế ống & đinh hương mộc", "que-ong-dinh-huong-moc", "Yên Bái", "OCOP 4*", DeliveryGroup.STANDARD, pexels(7925819), 78000L, 150, 300, "Túi"),
				new LoadProductSpec("gia-vi-viet", "FRM-DAKLAK", "Hoa hồi & nghệ thảo mộc", "hoa-hoi-nghe-thao-moc", "Lạng Sơn", "OCOP 4*", DeliveryGroup.STANDARD, pexels(678414), 85000L, 150, 300, "Túi"),
				new LoadProductSpec("gia-vi-viet", "FRM-PHUQUOC", "Gia vị quế & thảo mộc khô", "gia-vi-que-thao-moc-kho", "Yên Bái", "HACCP", DeliveryGroup.STANDARD, pexels(6176581), 76000L, 200, 400, "Hũ"),
				new LoadProductSpec("gia-vi-viet", "FRM-PHUQUOC", "Ớt đỏ khô phơi nắng tự nhiên", "ot-do-kho-phoi-nang", "Quảng Ngãi", "VietGAP", DeliveryGroup.STANDARD, pexels(18449977), 46000L, 150, 300, "Túi"),
				new LoadProductSpec("gia-vi-viet", "FRM-PHUQUOC", "Ớt hiểm đỏ tươi", "ot-hiem-do-tuoi", "Quảng Ngãi", "VietGAP", DeliveryGroup.FRESH, IMG_CHILI_FRESH, 38000L, 250, 500, "Túi"),
				new LoadProductSpec("gia-vi-viet", "FRM-SOCTRANG", "Combo tỏi, gừng & hành tím quê", "combo-toi-gung-hanh-tim", "Sóc Trăng", "OCOP", DeliveryGroup.STANDARD, pexels(37175473), 74000L, 500, 1000, "Túi"),
				new LoadProductSpec("gia-vi-viet", "FRM-PHUQUOC", "Chanh tươi & tỏi cô đơn Lý Sơn", "chanh-tuoi-toi-co-don", "Quảng Ngãi", "OCOP", DeliveryGroup.STANDARD, pexels(35590215), 148000L, 300, 600, "Túi"),
				new LoadProductSpec("gia-vi-viet", "FRM-PHUQUOC", "Quế thanh đóng hộp quà biếu", "que-thanh-hop-qua-bieu", "Yên Bái", "OCOP 5*", DeliveryGroup.STANDARD, pexels(6176577), 115000L, 250, 500, "Hộp"),
				new LoadProductSpec("gia-vi-viet", "FRM-PHUQUOC", "Quế thanh đặc sản vùng cao", "que-thanh-dac-san-vung-cao", "Yên Bái", "OCOP 4*", DeliveryGroup.STANDARD, pexels(6176576), 82000L, 200, 400, "Bó"),

				// Đặc sản vùng (14 sản phẩm, STANDARD) — bỏ toàn bộ ảnh ly nước/trà pha/latte, chỉ giữ nông sản thô/lá trà/hạt/mật ong
				new LoadProductSpec("dac-san-vung", "FRM-CAUDAT", "Lá trà hữu cơ chế biến sạch", "la-tra-huu-co-che-bien-sach", "Cầu Đất, Lâm Đồng", "Organic, OCOP", DeliveryGroup.STANDARD, pexels(6875313), 165000L, 200, 400, "Hộp"),
				new LoadProductSpec("dac-san-vung", "FRM-CAUDAT", "Búp trà xanh tươi hái sáng", "bup-tra-xanh-tuoi-hai-sang", "Cầu Đất, Lâm Đồng", "VietGAP", DeliveryGroup.STANDARD, pexels(6870854), 135000L, 150, 300, "Hộp"),
				new LoadProductSpec("dac-san-vung", "FRM-CAUDAT", "Lá trà Shan Tuyết Hà Giang", "la-tra-shan-tuyet-ha-giang", "Hà Giang", "Organic, OCOP", DeliveryGroup.STANDARD, pexels(35141996), 215000L, 200, 400, "Hộp"),
				new LoadProductSpec("dac-san-vung", "FRM-DALAT", "Búp chè non tuyển chọn Cầu Đất", "bup-che-non-tuyen-chon-cau-dat", "Lâm Đồng", "VietGAP", DeliveryGroup.STANDARD, pexels(31756539), 185000L, 150, 300, "Hộp"),
				new LoadProductSpec("dac-san-vung", "FRM-DALAT", "Lá trà xanh đồi chè Cầu Đất", "la-tra-xanh-doi-che-cau-dat", "Đà Lạt, Lâm Đồng", "VietGAP", DeliveryGroup.STANDARD, pexels(6130135), 118000L, 150, 300, "Hộp"),
				new LoadProductSpec("dac-san-vung", "FRM-SOCTRANG", "Mật ong rừng tràm U Minh Hạ", "mat-ong-rung-u-minh", "Cà Mau", "OCOP 5*", DeliveryGroup.STANDARD, pexels(7990478), 210000L, 500, 1000, "Chai"),
				new LoadProductSpec("dac-san-vung", "FRM-DAKLAK", "Mật ong bánh tổ tự nhiên", "mat-ong-banh-to-tu-nhien", "Đắk Lắk", "VietGAP", DeliveryGroup.STANDARD, pexels(4921856), 245000L, 400, 800, "Hũ"),
				new LoadProductSpec("dac-san-vung", "FRM-DAKLAK", "Mật ong chanh gừng nguyên liệu", "mat-ong-chanh-gung-nguyen-lieu", "Đắk Lắk", "HACCP", DeliveryGroup.STANDARD, pexels(9095459), 148000L, 350, 700, "Hũ"),
				new LoadProductSpec("dac-san-vung", "FRM-DAKLAK", "Hạt điều tươi thu hoạch Đắk Lắk", "hat-dieu-tuoi-thu-hoach-dak-lak", "Đắk Lắk", "OCOP, VietGAP", DeliveryGroup.STANDARD, pexels(34449058), 112000L, 500, 1000, "Túi"),
				new LoadProductSpec("dac-san-vung", "FRM-CAUDAT", "Cà phê Arabica Cầu Đất rang mộc", "ca-phe-arabica-cau-dat", "Cầu Đất, Lâm Đồng", "VietGAP", DeliveryGroup.STANDARD, pexels(30649432), 165000L, 250, 500, "Túi"),
				new LoadProductSpec("dac-san-vung", "FRM-DAKLAK", "Cà phê Robusta rang đậm Tây Nguyên", "ca-phe-robusta-tay-nguyen", "Buôn Ma Thuột, Đắk Lắk", "OCOP", DeliveryGroup.STANDARD, pexels(35906872), 138000L, 250, 500, "Túi")
		);
	}

	private record LoadProductSpec(
			String categorySlug,
			String farmCode,
			String name,
			String slug,
			String origin,
			String certifications,
			DeliveryGroup deliveryGroup,
			String imageUrl,
			long pricePrimaryVnd,
			int weightGramsPrimary,
			Integer weightGramsSecondary,
			String unit
	) {
	}

	private record ProvinceProfile(
			int provinceId,
			String name,
			int districtBaseId,
			int wardBaseCode,
			long shippingFeeVnd,
			int weight,
			String[] districts,
			String[] streets
	) {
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
			ProductBatch batch, String title, int discountPercent,
			int quotaQty, int reservedQty, int soldQty, int maxQtyPerUser,
			LocalDateTime startAt, LocalDateTime endAt, LocalDateTime now
	) {
		long salePriceVnd = FlashSaleService.calculateSalePriceVnd(batch.getSku().getPriceVnd(), discountPercent);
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
