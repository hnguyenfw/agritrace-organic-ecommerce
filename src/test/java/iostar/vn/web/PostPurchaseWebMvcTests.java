package iostar.vn.web;

import iostar.vn.auth.CustomUserDetails;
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

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PostPurchaseWebMvcTests {

	@Autowired
	private MockMvc mockMvc;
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
	private ProductReviewRepository reviewRepository;
	@Autowired
	private Clock clock;

	@Test
	void storefrontAndAdminPostPurchasePagesRenderCorrectly() throws Exception {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		LocalDateTime now = LocalDateTime.now(clock);

		User customer = userRepository.save(User.builder()
				.email("fe02-c-" + suffix + "@agritrace.vn")
				.passwordHash("hashed")
				.fullName("Nguyễn Minh Anh")
				.role(Role.ROLE_USER)
				.locked(false)
				.sessionVersion(1)
				.createdAt(now)
				.updatedAt(now)
				.build());
		User admin = userRepository.save(User.builder()
				.email("fe02-a-" + suffix + "@agritrace.vn")
				.passwordHash("hashed")
				.fullName("Quản trị viên FE02")
				.role(Role.ROLE_ADMIN)
				.locked(false)
				.sessionVersion(1)
				.createdAt(now)
				.updatedAt(now)
				.build());

		Category category = categoryRepository.save(Category.builder()
				.name("Trái cây FE02 " + suffix)
				.slug("trai-cay-fe02-" + suffix)
				.active(true)
				.sortOrder(1)
				.createdAt(now)
				.updatedAt(now)
				.build());

		Product product = productRepository.save(Product.builder()
				.category(category)
				.name("Thanh long FE02 " + suffix)
				.slug("thanh-long-fe02-" + suffix)
				.deliveryGroup(DeliveryGroup.FRESH)
				.status(ProductStatus.ACTIVE)
				.createdAt(now)
				.updatedAt(now)
				.build());

		ProductSku sku = skuRepository.save(ProductSku.builder()
				.product(product)
				.skuCode("TL-FE02-" + suffix)
				.variantName("Khay 1kg")
				.unit("khay")
				.priceVnd(49_000L)
				.weightGrams(1000)
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());

		Order order = Order.builder()
				.orderCode("ORD-FE02-" + suffix)
				.user(customer)
				.idempotencyKey("idem-fe02-" + suffix)
				.cartHash("hash-fe02-" + suffix)
				.orderStatus(OrderStatus.COMPLETED)
				.paymentMethod(PaymentMethod.COD)
				.paymentStatus(PaymentStatus.PAID)
				.deliveryMode(DeliveryMode.WAREHOUSE_PICKUP)
				.shipmentStatus(ShipmentStatus.DELIVERED)
				.recipientName("Nguyễn Minh Anh")
				.recipientPhone("0901234567")
				.subtotalVnd(98_000L)
				.shippingFeeVnd(0L)
				.totalAmountVnd(98_000L)
				.totalWeightGrams(2000)
				.containsFresh(true)
				.completedAt(now.minusHours(2))
				.deliveredAt(now.minusHours(2))
				.createdAt(now.minusDays(1))
				.updatedAt(now)
				.build();

		OrderItem item = OrderItem.builder()
				.order(order)
				.sku(sku)
				.saleType(SaleType.REGULAR)
				.lineKey("REG:" + sku.getId())
				.productNameSnapshot(product.getName())
				.skuCodeSnapshot(sku.getSkuCode())
				.variantNameSnapshot("Khay 1kg")
				.unitSnapshot("khay")
				.deliveryGroupSnapshot(DeliveryGroup.FRESH)
				.weightGramsSnapshot(1000)
				.quantity(2)
				.unitPriceVnd(49_000L)
				.lineTotalVnd(98_000L)
				.build();
		order.addItem(item);
		order = orderRepository.saveAndFlush(order);

		ProductReview savedReview = reviewRepository.save(ProductReview.builder()
				.customer(customer)
				.product(product)
				.orderItem(order.getItems().get(0))
				.rating(5)
				.content("Thanh long rất tươi và ngọt")
				.status(ReviewStatus.VISIBLE)
				.editCount(0)
				.createdAt(now.minusHours(1))
				.updatedAt(now.minusHours(1))
				.build());

		try {
			// 01: Product detail shows review summary, variant tag, and review content
			mockMvc.perform(get("/san-pham/" + product.getSlug()))
					.andExpect(status().isOk())
					.andExpect(content().string(containsString("Đánh giá sản phẩm")))
					.andExpect(content().string(containsString("Khay 1kg")))
					.andExpect(content().string(containsString("Thanh long rất tươi và ngọt")));

			// 02: Customer orders page with tab & search
			CustomUserDetails customerPrincipal = CustomUserDetails.from(customer);
			mockMvc.perform(get("/tai-khoan/don-hang")
							.param("tab", "completed")
							.param("q", order.getOrderCode())
							.with(user(customerPrincipal)))
					.andExpect(status().isOk())
					.andExpect(content().string(containsString("Tài khoản &amp; đơn hàng")))
					.andExpect(content().string(containsString(order.getOrderCode())))
					.andExpect(content().string(containsString("Xem đánh giá")))
					.andExpect(content().string(containsString("pp-review-modal")));

			// 03: Customer order detail page with timeline and item actions
			mockMvc.perform(get("/tai-khoan/don-hang/" + order.getOrderCode())
							.with(user(customerPrincipal)))
					.andExpect(status().isOk())
					.andExpect(content().string(containsString("Thông tin giao hàng")))
					.andExpect(content().string(containsString("Sản phẩm đã mua")))
					.andExpect(content().string(containsString("Xem đánh giá")));

			// 06 & 07: Admin post-purchase page authorization & rendering
			mockMvc.perform(get("/admin/hau-mai").with(user(customerPrincipal)))
					.andExpect(status().isForbidden());

			CustomUserDetails adminPrincipal = CustomUserDetails.from(admin);
			mockMvc.perform(get("/admin/hau-mai").with(user(adminPrincipal)))
					.andExpect(status().isOk())
					.andExpect(content().string(containsString("Hậu mãi")))
					.andExpect(content().string(containsString("Đánh giá sản phẩm")))
					.andExpect(content().string(containsString("Khiếu nại đơn hàng")));
		} finally {
			reviewRepository.deleteById(savedReview.getId());
			orderRepository.deleteById(order.getId());
		}
	}
}
