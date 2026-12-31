package iostar.vn.dashboard;

import iostar.vn.auth.Role;
import iostar.vn.auth.User;
import iostar.vn.auth.UserRepository;
import iostar.vn.cart.SaleType;
import iostar.vn.catalog.Category;
import iostar.vn.catalog.CategoryRepository;
import iostar.vn.catalog.DeliveryGroup;
import iostar.vn.catalog.Product;
import iostar.vn.catalog.ProductRepository;
import iostar.vn.catalog.ProductSku;
import iostar.vn.catalog.ProductSkuRepository;
import iostar.vn.catalog.ProductStatus;
import iostar.vn.farm.Farm;
import iostar.vn.farm.FarmRepository;
import iostar.vn.inventory.BatchStatus;
import iostar.vn.inventory.ProductBatch;
import iostar.vn.inventory.ProductBatchRepository;
import iostar.vn.order.Order;
import iostar.vn.order.OrderItem;
import iostar.vn.order.OrderRepository;
import iostar.vn.order.OrderStatus;
import iostar.vn.order.PaymentMethod;
import iostar.vn.order.PaymentStatus;
import iostar.vn.order.ShipmentStatus;
import iostar.vn.shipping.DeliveryMode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class DashboardGeoConsistencyTests {

	@Autowired
	private AdminDashboardService dashboardService;
	@Autowired
	private UserRepository userRepository;
	@Autowired
	private CategoryRepository categoryRepository;
	@Autowired
	private ProductRepository productRepository;
	@Autowired
	private ProductSkuRepository skuRepository;
	@Autowired
	private OrderRepository orderRepository;
	@Autowired
	private FarmRepository farmRepository;
	@Autowired
	private ProductBatchRepository batchRepository;
	@Autowired
	private Clock clock;

	@Test
	void summaryChartsAndGeographyStayConsistentAcrossDateCategoryAndProvinceFilters() {
		String s = UUID.randomUUID().toString().substring(0, 8);
		LocalDateTime now = LocalDateTime.now(clock);
		LocalDate today = now.toLocalDate();
		LocalDate from = today.minusDays(5);
		LocalDate to = today;

		User customer = userRepository.save(User.builder()
				.email("dash-sync-" + s + "@agritrace.vn")
				.passwordHash("hashed")
				.fullName("Khách Dashboard")
				.role(Role.ROLE_USER)
				.locked(false)
				.sessionVersion(1)
				.createdAt(now)
				.updatedAt(now)
				.build());

		Category catFruit = categoryRepository.save(Category.builder()
				.name("Trái cây " + s)
				.slug("trai-cay-dash-" + s)
				.active(true)
				.sortOrder(1)
				.createdAt(now)
				.updatedAt(now)
				.build());
		Category catGrain = categoryRepository.save(Category.builder()
				.name("Gạo " + s)
				.slug("gao-dash-" + s)
				.active(true)
				.sortOrder(2)
				.createdAt(now)
				.updatedAt(now)
				.build());

		Product fruitProd = productRepository.save(Product.builder()
				.category(catFruit).name("Xoài " + s).slug("xoai-dash-" + s)
				.origin("Đồng Tháp").deliveryGroup(DeliveryGroup.FRESH)
				.status(ProductStatus.ACTIVE).createdAt(now).updatedAt(now).build());
		Product grainProd = productRepository.save(Product.builder()
				.category(catGrain).name("Gạo ST25 " + s).slug("gao-st25-dash-" + s)
				.origin("Sóc Trăng").deliveryGroup(DeliveryGroup.STANDARD)
				.status(ProductStatus.ACTIVE).createdAt(now).updatedAt(now).build());

		ProductSku fruitSku = skuRepository.save(ProductSku.builder()
				.product(fruitProd).skuCode("XO-" + s).variantName("1kg").unit("kg")
				.priceVnd(100_000L).weightGrams(1000).active(true).createdAt(now).updatedAt(now).build());
		ProductSku grainSku = skuRepository.save(ProductSku.builder()
				.product(grainProd).skuCode("ST-" + s).variantName("5kg").unit("túi")
				.priceVnd(200_000L).weightGrams(5000).active(true).createdAt(now).updatedAt(now).build());

		// Order 1 (TP. Hồ Chí Minh, COMPLETED): 2 items from 2 different categories (100k + 200k = 300k)
		Order hcmOrder = buildOrder(customer, "ORD-HCM-" + s, "TP. Hồ Chí Minh", OrderStatus.COMPLETED,
				now.minusDays(2), now.minusDays(1), 300_000L);
		hcmOrder.addItem(buildItem(hcmOrder, fruitSku, 1, 100_000L));
		hcmOrder.addItem(buildItem(hcmOrder, grainSku, 1, 200_000L));
		orderRepository.saveAndFlush(hcmOrder);

		// Order 2 (Hà Nội, COMPLETED): 1 item in catFruit (100k)
		Order hnOrder = buildOrder(customer, "ORD-HN-" + s, "Hà Nội", OrderStatus.COMPLETED,
				now.minusDays(1), now.minusHours(2), 100_000L);
		hnOrder.addItem(buildItem(hnOrder, fruitSku, 1, 100_000L));
		orderRepository.saveAndFlush(hnOrder);

		// Order 3 (TP. Hồ Chí Minh, CANCELLED): 1 item in catFruit
		Order hcmCancelled = buildOrder(customer, "ORD-HCM-C-" + s, "TP. Hồ Chí Minh", OrderStatus.CANCELLED,
				now.minusHours(5), null, 100_000L);
		hcmCancelled.addItem(buildItem(hcmCancelled, fruitSku, 1, 100_000L));
		orderRepository.saveAndFlush(hcmCancelled);

		// 1. Category-filtered consistency (catFruit): multi-category order counts once, only fruit line revenue (100k)
		DashboardDtos.SummaryDto fruitSummary = dashboardService.getSummary(from, to, catFruit.getId());
		DashboardDtos.ChartsDto fruitCharts = dashboardService.getCharts(from, to, "DAY", catFruit.getId(), null);
		DashboardDtos.GeographyDto fruitGeo = dashboardService.getGeography(from, to, catFruit.getId());

		assertThat(fruitSummary.kpi001NetRevenueVnd()).isEqualTo(200_000L);
		assertThat(fruitSummary.kpi002TotalOrders()).isEqualTo(3L);
		assertThat(fruitSummary.kpi002CompletedOrders()).isEqualTo(2L);

		long chartFruitRev = fruitCharts.netRevenueSeries().stream().mapToLong(Long::longValue).sum();
		long chartFruitOrders = fruitCharts.orderCountSeries().stream().mapToLong(Long::longValue).sum();
		assertThat(chartFruitRev).isEqualTo(fruitSummary.kpi001NetRevenueVnd());
		assertThat(chartFruitOrders).isEqualTo(fruitSummary.kpi002TotalOrders());

		long geoFruitRev = fruitGeo.demandByProvince().stream().mapToLong(DashboardDtos.ProvinceDemandItem::netRevenueVnd).sum();
		long geoFruitOrders = fruitGeo.demandByProvince().stream().mapToLong(DashboardDtos.ProvinceDemandItem::totalOrders).sum();
		long geoFruitCompleted = fruitGeo.demandByProvince().stream().mapToLong(DashboardDtos.ProvinceDemandItem::completedOrders).sum();
		assertThat(geoFruitRev).isEqualTo(fruitSummary.kpi001NetRevenueVnd());
		assertThat(geoFruitOrders).isEqualTo(fruitSummary.kpi002TotalOrders());
		assertThat(geoFruitCompleted).isEqualTo(fruitSummary.kpi002CompletedOrders());

		// 2. Province-filtered consistency (catFruit + "TP. Hồ Chí Minh")
		DashboardDtos.SummaryDto hcmSummary = dashboardService.getSummary(from, to, catFruit.getId(), null, null, "TP. Hồ Chí Minh");
		DashboardDtos.ChartsDto hcmCharts = dashboardService.getCharts(from, to, "DAY", catFruit.getId(), "TP. Hồ Chí Minh");
		DashboardDtos.ProvinceDemandItem hcmGeoRow = fruitGeo.demandByProvince().stream()
				.filter(p -> "TP. Hồ Chí Minh".equals(p.provinceName()))
				.findFirst()
				.orElseThrow();

		assertThat(hcmSummary.kpi001NetRevenueVnd()).isEqualTo(100_000L).isEqualTo(hcmGeoRow.netRevenueVnd());
		assertThat(hcmSummary.kpi002TotalOrders()).isEqualTo(2L).isEqualTo(hcmGeoRow.totalOrders());
		assertThat(hcmSummary.kpi002CompletedOrders()).isEqualTo(1L).isEqualTo(hcmGeoRow.completedOrders());
		assertThat(hcmCharts.netRevenueSeries().stream().mapToLong(Long::longValue).sum()).isEqualTo(100_000L);
		assertThat(hcmCharts.orderCountSeries().stream().mapToLong(Long::longValue).sum()).isEqualTo(2L);

		// Operational KPI-004 is unaffected by province filter
		assertThat(hcmSummary.kpi004FreeQty()).isEqualTo(fruitSummary.kpi004FreeQty());
		assertThat(hcmSummary.kpi004OnHandQty()).isEqualTo(fruitSummary.kpi004OnHandQty());

		// Geo-map still returns all provinces (both HCM and HN) for comparison
		assertThat(fruitGeo.demandByProvince()).hasSize(2);
	}

	@Test
	void alertsTotalsReflectFullCountsEvenWhenExceedingDisplayLimit() {
		String s = UUID.randomUUID().toString().substring(0, 8);
		LocalDateTime now = LocalDateTime.now(clock);
		LocalDate today = now.toLocalDate();

		long baselineExpired = dashboardService.getAlerts().expiredUndisposedTotal();

		Category cat = categoryRepository.save(Category.builder()
				.name("Rau " + s).slug("rau-alert-" + s).active(true).sortOrder(1)
				.createdAt(now).updatedAt(now).build());
		Product prod = productRepository.save(Product.builder()
				.category(cat).name("Cải " + s).slug("cai-alert-" + s)
				.origin("Đà Lạt").deliveryGroup(DeliveryGroup.FRESH)
				.status(ProductStatus.ACTIVE).createdAt(now).updatedAt(now).build());
		ProductSku sku = skuRepository.save(ProductSku.builder()
				.product(prod).skuCode("CAI-" + s).variantName("500g").unit("gói")
				.priceVnd(30_000L).weightGrams(500).active(true).createdAt(now).updatedAt(now).build());
		Farm farm = farmRepository.save(Farm.builder()
				.code("FRM-AL-" + s).name("Nông trại " + s).province("Lâm Đồng")
				.active(true).createdAt(now).updatedAt(now).build());

		for (int i = 0; i < 12; i++) {
			batchRepository.save(ProductBatch.builder()
					.batchCode("EXP-" + s + "-" + i)
					.qrToken("QR-" + s + "-" + i)
					.farm(farm)
					.sku(sku)
					.harvestDate(today.minusDays(10))
					.expiryDate(today.minusDays(2))
					.receivedQty(10)
					.onHandQty(5)
					.status(BatchStatus.EXPIRED)
					.createdAt(now)
					.updatedAt(now)
					.build());
		}
		batchRepository.flush();

		DashboardDtos.AlertsDto alerts = dashboardService.getAlerts();
		assertThat(alerts.expiredUndisposed()).hasSize(10);
		assertThat(alerts.expiredUndisposedTotal()).isEqualTo(baselineExpired + 12);
	}

	private Order buildOrder(
			User user, String code, String province, OrderStatus status,
			LocalDateTime createdAt, LocalDateTime completedAt, long subtotal
	) {
		return Order.builder()
				.orderCode(code)
				.user(user)
				.idempotencyKey("idem-" + code)
				.cartHash("hash-" + code)
				.orderStatus(status)
				.paymentMethod(PaymentMethod.COD)
				.paymentStatus(status == OrderStatus.COMPLETED ? PaymentStatus.PAID : PaymentStatus.UNPAID)
				.deliveryMode(DeliveryMode.WAREHOUSE_PICKUP)
				.shipmentStatus(status == OrderStatus.COMPLETED ? ShipmentStatus.DELIVERED : ShipmentStatus.CANCELLED)
				.recipientName(user.getFullName())
				.recipientPhone("0901234567")
				.provinceName(province)
				.subtotalVnd(subtotal)
				.shippingFeeVnd(0L)
				.totalAmountVnd(subtotal)
				.totalWeightGrams(1000)
				.containsFresh(true)
				.completedAt(completedAt)
				.createdAt(createdAt)
				.updatedAt(createdAt)
				.build();
	}

	private OrderItem buildItem(Order order, ProductSku sku, int qty, long lineTotal) {
		return OrderItem.builder()
				.order(order)
				.sku(sku)
				.saleType(SaleType.REGULAR)
				.lineKey("REG:" + sku.getId())
				.productNameSnapshot(sku.getProduct().getName())
				.skuCodeSnapshot(sku.getSkuCode())
				.variantNameSnapshot(sku.getVariantName())
				.unitSnapshot(sku.getUnit())
				.deliveryGroupSnapshot(sku.getProduct().getDeliveryGroup())
				.weightGramsSnapshot(sku.getWeightGrams())
				.quantity(qty)
				.unitPriceVnd(sku.getPriceVnd())
				.lineTotalVnd(lineTotal)
				.build();
	}
}
