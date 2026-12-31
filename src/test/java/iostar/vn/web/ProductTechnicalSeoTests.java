package iostar.vn.web;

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
import iostar.vn.config.HybridProperties;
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
import iostar.vn.postpurchase.ProductReview;
import iostar.vn.postpurchase.ProductReviewRepository;
import iostar.vn.postpurchase.ReviewStatus;
import iostar.vn.shipping.DeliveryMode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ProductTechnicalSeoTests {

	private static final Pattern JSON_LD_PATTERN = Pattern.compile(
			"<script[^>]*type=\"application/ld\\+json\"[^>]*>(.*?)</script>",
			Pattern.DOTALL
	);

	@Autowired
	private MockMvc mockMvc;
	@Autowired
	private ObjectMapper objectMapper;
	@Autowired
	private HybridProperties hybridProperties;
	@Autowired
	private CategoryRepository categoryRepository;
	@Autowired
	private ProductRepository productRepository;
	@Autowired
	private ProductSkuRepository productSkuRepository;
	@Autowired
	private FarmRepository farmRepository;
	@Autowired
	private ProductBatchRepository productBatchRepository;
	@Autowired
	private UserRepository userRepository;
	@Autowired
	private OrderRepository orderRepository;
	@Autowired
	private ProductReviewRepository reviewRepository;
	@Autowired
	private Clock clock;

	@Test
	void inStockProductWithVisibleReviewRendersTitleMetaOgAndFullJsonLd() throws Exception {
		String sfx = UUID.randomUUID().toString().substring(0, 6);
		LocalDateTime now = LocalDateTime.now(clock).withNano(0);
		LocalDate today = now.toLocalDate();
		String baseUrl = normalizedBaseUrl();

		Category category = categoryRepository.save(Category.builder()
				.name("Gia vị Việt " + sfx)
				.slug("gia-vi-seo-" + sfx)
				.active(true)
				.sortOrder(1)
				.createdAt(now)
				.updatedAt(now)
				.build());

		Product product = productRepository.save(Product.builder()
				.category(category)
				.name("Tiêu đen Phú Quốc " + sfx)
				.slug("tieu-den-seo-" + sfx)
				.shortDescription("Hạt tiêu đen thơm nồng đặc sản Phú Quốc chuẩn sạch.")
				.origin("Phú Quốc, Kiên Giang")
				.primaryImageUrl("/images/products/tieu-den.jpg")
				.deliveryGroup(DeliveryGroup.STANDARD)
				.status(ProductStatus.ACTIVE)
				.createdAt(now)
				.updatedAt(now)
				.build());

		ProductSku defaultSku = productSkuRepository.save(ProductSku.builder()
				.product(product)
				.skuCode("TIEU-150G-" + sfx)
				.variantName("Hũ 150g")
				.unit("Hũ")
				.priceVnd(59_000L)
				.weightGrams(150)
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());

		Farm farm = farmRepository.save(Farm.builder()
				.code("FRM-SEO-" + sfx)
				.name("Vườn Tiêu Phú Quốc " + sfx)
				.province("Kiên Giang")
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());

		productBatchRepository.save(ProductBatch.builder()
				.batchCode("BATCH-SEO-" + sfx)
				.qrToken("QR-SEO-" + sfx)
				.farm(farm)
				.sku(defaultSku)
				.harvestDate(today.minusDays(5))
				.expiryDate(today.plusDays(90))
				.receivedQty(20)
				.onHandQty(20)
				.status(BatchStatus.SAFE)
				.createdAt(now)
				.updatedAt(now)
				.build());

		User visibleReviewer = createUser("seo-rev1-" + sfx + "@agritrace.vn", "Minh Anh", now);
		User hiddenReviewer = createUser("seo-rev2-" + sfx + "@agritrace.vn", "Quang Huy", now);
		OrderItem item1 = createCompletedOrderItem(visibleReviewer, defaultSku, "ORD-SEO1-" + sfx, now);
		OrderItem item2 = createCompletedOrderItem(hiddenReviewer, defaultSku, "ORD-SEO2-" + sfx, now);

		reviewRepository.save(ProductReview.builder()
				.customer(visibleReviewer)
				.product(product)
				.orderItem(item1)
				.rating(5)
				.content("Hạt tiêu rất thơm")
				.status(ReviewStatus.VISIBLE)
				.editCount(0)
				.createdAt(now)
				.updatedAt(now)
				.build());
		reviewRepository.save(ProductReview.builder()
				.customer(hiddenReviewer)
				.product(product)
				.orderItem(item2)
				.rating(1)
				.content("Đánh giá bị ẩn")
				.status(ReviewStatus.HIDDEN)
				.hiddenReason("Spam")
				.editCount(0)
				.createdAt(now)
				.updatedAt(now)
				.build());
		reviewRepository.flush();

		String html = mockMvc.perform(get("/san-pham/" + product.getSlug()))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString();

		String expectedCanonical = baseUrl + "/san-pham/" + product.getSlug();
		assertThat(html).contains("<title>" + product.getName() + " | AgriTrace</title>");
		assertThat(html).doesNotContain("&lt;title th:text=");
		assertThat(html).contains("<meta name=\"description\" content=\"Hạt tiêu đen thơm nồng đặc sản Phú Quốc chuẩn sạch.\"");
		assertThat(html).contains("<link rel=\"canonical\" href=\"" + expectedCanonical + "\"");
		assertThat(html).contains("<meta property=\"og:type\" content=\"product\"");
		assertThat(html).contains("<meta property=\"og:url\" content=\"" + expectedCanonical + "\"");
		assertThat(html).contains("<meta property=\"og:title\" content=\"" + product.getName() + " | AgriTrace\"");
		assertThat(html).contains("<meta property=\"og:image\" content=\"" + baseUrl + "/images/products/tieu-den.jpg\"");

		JsonNode jsonLd = extractJsonLd(html);
		assertThat(jsonLd.path("@context").asText()).isEqualTo("https://schema.org");
		JsonNode graph = jsonLd.path("@graph");
		assertThat(graph.isArray()).isTrue();
		assertThat(graph.size()).isEqualTo(2);

		JsonNode productNode = graph.get(0);
		assertThat(productNode.path("@type").asText()).isEqualTo("Product");
		assertThat(productNode.path("name").asText()).isEqualTo(product.getName());
		assertThat(productNode.path("sku").asText()).isEqualTo(defaultSku.getSkuCode());
		assertThat(productNode.has("brand")).isFalse();
		assertThat(productNode.path("offers").path("@type").asText()).isEqualTo("Offer");
		assertThat(productNode.path("offers").path("priceCurrency").asText()).isEqualTo("VND");
		assertThat(productNode.path("offers").path("price").asLong()).isEqualTo(59_000L);
		assertThat(productNode.path("offers").path("availability").asText()).isEqualTo("https://schema.org/InStock");
		assertThat(productNode.path("offers").path("seller").path("@type").asText()).isEqualTo("Organization");
		assertThat(productNode.path("offers").path("seller").path("name").asText()).isEqualTo("AgriTrace");

		// Only VISIBLE review is counted in AggregateRating (HIDDEN 1-star review excluded)
		JsonNode aggRating = productNode.path("aggregateRating");
		assertThat(aggRating.path("@type").asText()).isEqualTo("AggregateRating");
		assertThat(aggRating.path("ratingValue").asDouble()).isEqualTo(5.0);
		assertThat(aggRating.path("reviewCount").asLong()).isEqualTo(1L);

		JsonNode breadcrumbNode = graph.get(1);
		assertThat(breadcrumbNode.path("@type").asText()).isEqualTo("BreadcrumbList");
		assertThat(breadcrumbNode.path("itemListElement").size()).isEqualTo(3);
		assertThat(breadcrumbNode.path("itemListElement").get(0).path("item").asText()).isEqualTo(baseUrl + "/");
		assertThat(breadcrumbNode.path("itemListElement").get(1).path("item").asText())
				.isEqualTo(baseUrl + "/danh-muc/" + category.getSlug());
		assertThat(breadcrumbNode.path("itemListElement").get(2).path("item").asText()).isEqualTo(expectedCanonical);
	}

	@Test
	void outOfStockProductWithoutVisibleReviewsOmitsAggregateRatingAndMarksOutOfStock() throws Exception {
		String sfx = UUID.randomUUID().toString().substring(0, 6);
		LocalDateTime now = LocalDateTime.now(clock).withNano(0);

		Category category = categoryRepository.save(Category.builder()
				.name("Trái cây " + sfx)
				.slug("trai-cay-seo-" + sfx)
				.active(true)
				.sortOrder(1)
				.createdAt(now)
				.updatedAt(now)
				.build());

		Product product = productRepository.save(Product.builder()
				.category(category)
				.name("Xoài cát Hòa Lộc " + sfx)
				.slug("xoai-cat-seo-" + sfx)
				.origin("Tiền Giang")
				.deliveryGroup(DeliveryGroup.FRESH)
				.status(ProductStatus.ACTIVE)
				.createdAt(now)
				.updatedAt(now)
				.build());

		productSkuRepository.save(ProductSku.builder()
				.product(product)
				.skuCode("XOAI-1KG-" + sfx)
				.variantName("Hộp 1kg")
				.unit("Hộp")
				.priceVnd(120_000L)
				.weightGrams(1000)
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());

		String html = mockMvc.perform(get("/san-pham/" + product.getSlug()))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString();

		JsonNode productNode = extractJsonLd(html).path("@graph").get(0);
		assertThat(productNode.path("offers").path("availability").asText()).isEqualTo("https://schema.org/OutOfStock");
		assertThat(productNode.path("offers").path("price").asLong()).isEqualTo(120_000L);
		assertThat(productNode.has("aggregateRating")).isFalse();
	}

	@Test
	void sitemapIncludesActiveOutOfStockProductsAndExcludesInactiveProductsAndInactiveCategoryProducts() throws Exception {
		String sfx = UUID.randomUUID().toString().substring(0, 6);
		LocalDateTime now = LocalDateTime.now(clock).withNano(0);
		String baseUrl = normalizedBaseUrl();

		Category activeCat = categoryRepository.save(Category.builder()
				.name("Rau sạch " + sfx)
				.slug("rau-sach-sm-" + sfx)
				.active(true)
				.sortOrder(1)
				.createdAt(now)
				.updatedAt(now)
				.build());
		Category inactiveCat = categoryRepository.save(Category.builder()
				.name("Danh mục ẩn " + sfx)
				.slug("danh-muc-an-sm-" + sfx)
				.active(false)
				.sortOrder(2)
				.createdAt(now)
				.updatedAt(now)
				.build());

		Product activeOutOfStock = productRepository.save(Product.builder()
				.category(activeCat)
				.name("Cải bó xôi " + sfx)
				.slug("cai-bo-xoi-sm-" + sfx)
				.deliveryGroup(DeliveryGroup.FRESH)
				.status(ProductStatus.ACTIVE)
				.createdAt(now)
				.updatedAt(now)
				.build());
		Product inactiveProduct = productRepository.save(Product.builder()
				.category(activeCat)
				.name("Sản phẩm ngưng bán " + sfx)
				.slug("ngung-ban-sm-" + sfx)
				.deliveryGroup(DeliveryGroup.STANDARD)
				.status(ProductStatus.INACTIVE)
				.createdAt(now)
				.updatedAt(now)
				.build());
		Product activeInInactiveCat = productRepository.save(Product.builder()
				.category(inactiveCat)
				.name("Sản phẩm thuộc danh mục ẩn " + sfx)
				.slug("thuoc-dm-an-sm-" + sfx)
				.deliveryGroup(DeliveryGroup.STANDARD)
				.status(ProductStatus.ACTIVE)
				.createdAt(now)
				.updatedAt(now)
				.build());

		String sitemap = mockMvc.perform(get("/sitemap.xml"))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString();

		assertThat(sitemap).contains(baseUrl + "/san-pham/" + activeOutOfStock.getSlug());
		assertThat(sitemap).doesNotContain(baseUrl + "/san-pham/" + inactiveProduct.getSlug());
		assertThat(sitemap).doesNotContain(baseUrl + "/san-pham/" + activeInInactiveCat.getSlug());

		String robots = mockMvc.perform(get("/robots.txt"))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString();

		assertThat(robots).contains("Allow: /");
		assertThat(robots).contains("Disallow: /admin/");
		assertThat(robots).contains("Disallow: /api/");
		assertThat(robots).contains("Sitemap: " + baseUrl + "/sitemap.xml");
	}

	@Test
	void storefrontPagesRenderCleanBrowserTitlesWithoutFragmentLeakage() throws Exception {
		String[] paths = {
				"/", "/san-pham", "/flash-sale", "/nong-trai",
				"/truy-xuat", "/gio-hang", "/dang-nhap", "/dang-ky", "/quen-mat-khau"
		};
		for (String path : paths) {
			String html = mockMvc.perform(get(path))
					.andExpect(status().isOk())
					.andReturn()
					.getResponse()
					.getContentAsString();
			assertThat(html).as("Clean <title> on %s", path)
					.contains("| AgriTrace</title>")
					.doesNotContain("&lt;title");
		}
	}

	private JsonNode extractJsonLd(String html) throws Exception {
		Matcher matcher = JSON_LD_PATTERN.matcher(html);
		assertThat(matcher.find()).as("Expected JSON-LD script block in HTML").isTrue();
		return objectMapper.readTree(matcher.group(1));
	}

	private String normalizedBaseUrl() {
		String base = hybridProperties.getBaseUrl();
		if (base == null || base.isBlank()) {
			return "http://localhost:8080";
		}
		return base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
	}

	private User createUser(String email, String fullName, LocalDateTime now) {
		return userRepository.save(User.builder()
				.email(email)
				.passwordHash("hashed")
				.fullName(fullName)
				.role(Role.ROLE_USER)
				.locked(false)
				.sessionVersion(1)
				.createdAt(now)
				.updatedAt(now)
				.build());
	}

	private OrderItem createCompletedOrderItem(User user, ProductSku sku, String orderCode, LocalDateTime now) {
		Order order = Order.builder()
				.orderCode(orderCode)
				.user(user)
				.idempotencyKey("idem-" + orderCode)
				.cartHash("hash-" + orderCode)
				.orderStatus(OrderStatus.COMPLETED)
				.paymentMethod(PaymentMethod.COD)
				.paymentStatus(PaymentStatus.PAID)
				.deliveryMode(DeliveryMode.WAREHOUSE_PICKUP)
				.shipmentStatus(ShipmentStatus.DELIVERED)
				.recipientName(user.getFullName())
				.recipientPhone("0901234567")
				.provinceName("TP. Hồ Chí Minh")
				.subtotalVnd(sku.getPriceVnd())
				.shippingFeeVnd(0L)
				.totalAmountVnd(sku.getPriceVnd())
				.totalWeightGrams(sku.getWeightGrams())
				.containsFresh(false)
				.completedAt(now.minusHours(2))
				.createdAt(now.minusDays(1))
				.updatedAt(now.minusHours(2))
				.build();
		OrderItem item = OrderItem.builder()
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
				.quantity(1)
				.unitPriceVnd(sku.getPriceVnd())
				.lineTotalVnd(sku.getPriceVnd())
				.build();
		order.addItem(item);
		Order saved = orderRepository.saveAndFlush(order);
		return saved.getItems().get(0);
	}
}
