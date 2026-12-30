package iostar.vn.postpurchase;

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
import iostar.vn.common.AuditLogRepository;
import iostar.vn.farm.Farm;
import iostar.vn.farm.FarmRepository;
import iostar.vn.inventory.BatchStatus;
import iostar.vn.inventory.ProductBatch;
import iostar.vn.inventory.ProductBatchRepository;
import iostar.vn.order.AllocationStatus;
import iostar.vn.order.Order;
import iostar.vn.order.OrderBatchAllocation;
import iostar.vn.order.OrderItem;
import iostar.vn.order.OrderRepository;
import iostar.vn.order.OrderStatus;
import iostar.vn.order.PaymentMethod;
import iostar.vn.order.PaymentStatus;
import iostar.vn.order.ShipmentStatus;
import iostar.vn.shipping.DeliveryMode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PostPurchaseServiceAndApiTests {

	@Autowired
	private MockMvc mockMvc;
	@Autowired
	private ObjectMapper objectMapper;
	@Autowired
	private UserRepository userRepository;
	@Autowired
	private CategoryRepository categoryRepository;
	@Autowired
	private ProductRepository productRepository;
	@Autowired
	private ProductSkuRepository skuRepository;
	@Autowired
	private FarmRepository farmRepository;
	@Autowired
	private ProductBatchRepository batchRepository;
	@Autowired
	private OrderRepository orderRepository;
	@Autowired
	private ProductReviewRepository reviewRepository;
	@Autowired
	private OrderComplaintRepository complaintRepository;
	@Autowired
	private ComplaintBatchRepository complaintBatchRepository;
	@Autowired
	private ComplaintImageRepository complaintImageRepository;
	@Autowired
	private AuditLogRepository auditLogRepository;
	@Autowired
	private Clock clock;

	private User customer1;
	private User customer2;
	private User admin;
	private CustomUserDetails customer1Principal;
	private CustomUserDetails customer2Principal;
	private CustomUserDetails adminPrincipal;

	private Product freshProduct;
	private Product standardProduct;
	private ProductSku freshSku;
	private ProductSku standardSku;
	private ProductBatch batchA;
	private ProductBatch batchB;
	private ProductBatch batchStd;

	@BeforeEach
	void setUp() {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		LocalDateTime now = LocalDateTime.now(clock);

		customer1 = saveUser("be02-c1-" + suffix + "@agritrace.vn", "Nguyễn Minh Anh", Role.ROLE_USER, now);
		customer2 = saveUser("be02-c2-" + suffix + "@agritrace.vn", "Khách 2", Role.ROLE_USER, now);
		admin = saveUser("be02-admin-" + suffix + "@agritrace.vn", "Admin BE02", Role.ROLE_ADMIN, now);
		customer1Principal = CustomUserDetails.from(customer1);
		customer2Principal = CustomUserDetails.from(customer2);
		adminPrincipal = CustomUserDetails.from(admin);

		Category category = categoryRepository.save(Category.builder()
				.name("Danh mục BE02 " + suffix)
				.slug("danh-muc-be02-" + suffix)
				.active(true)
				.sortOrder(1)
				.createdAt(now)
				.updatedAt(now)
				.build());

		freshProduct = productRepository.save(Product.builder()
				.category(category)
				.name("Xoài BE02 " + suffix)
				.slug("xoai-be02-" + suffix)
				.deliveryGroup(DeliveryGroup.FRESH)
				.status(ProductStatus.ACTIVE)
				.createdAt(now)
				.updatedAt(now)
				.build());

		standardProduct = productRepository.save(Product.builder()
				.category(category)
				.name("Gạo ST25 BE02 " + suffix)
				.slug("gao-be02-" + suffix)
				.deliveryGroup(DeliveryGroup.STANDARD)
				.status(ProductStatus.ACTIVE)
				.createdAt(now)
				.updatedAt(now)
				.build());

		freshSku = skuRepository.save(ProductSku.builder()
				.product(freshProduct)
				.skuCode("XO-BE02-" + suffix)
				.variantName("Túi 1kg")
				.unit("túi")
				.priceVnd(80_000L)
				.weightGrams(1000)
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());

		standardSku = skuRepository.save(ProductSku.builder()
				.product(standardProduct)
				.skuCode("GAO-BE02-" + suffix)
				.variantName("Túi 5kg")
				.unit("túi")
				.priceVnd(195_000L)
				.weightGrams(5000)
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());

		Farm farm = farmRepository.save(Farm.builder()
				.code("FRM-BE02-" + suffix)
				.name("Nông trại BE02")
				.province("Đồng Tháp")
				.address("Cao Lãnh")
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());

		batchA = saveBatch("LOT-A-" + suffix, farm, freshSku, now);
		batchB = saveBatch("LOT-B-" + suffix, farm, freshSku, now);
		batchStd = saveBatch("LOT-STD-" + suffix, farm, standardSku, now);
	}

	@AfterEach
	void tearDown() {
		complaintImageRepository.deleteAll();
		complaintBatchRepository.deleteAll();
		complaintRepository.deleteAll();
		reviewRepository.deleteAll();
	}

	@Test
	void reviewLifecycleEnforcesOwnershipEditOnceHideRestoreAndNoRecreateAfterDelete() throws Exception {
		LocalDateTime now = LocalDateTime.now(clock);
		Order completedOrder = saveOrder(customer1, OrderStatus.COMPLETED, now.minusHours(5), freshSku, DeliveryGroup.FRESH, batchA, batchB);
		OrderItem completedItem = completedOrder.getItems().get(0);

		Order pendingOrder = saveOrder(customer1, OrderStatus.PENDING, null, freshSku, DeliveryGroup.FRESH, batchA, null);
		OrderItem pendingItem = pendingOrder.getItems().get(0);

		// Reject non-COMPLETED order
		mockMvc.perform(post("/api/reviews")
						.with(user(customer1Principal))
						.with(csrf())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"productId\":" + freshProduct.getId() + ",\"orderItemId\":" + pendingItem.getId() + ",\"rating\":5}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("ORDER_NOT_COMPLETED"));

		// Reject product mismatch
		mockMvc.perform(post("/api/reviews")
						.with(user(customer1Principal))
						.with(csrf())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"productId\":" + standardProduct.getId() + ",\"orderItemId\":" + completedItem.getId() + ",\"rating\":5}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("REVIEW_PRODUCT_MISMATCH"));

		// Reject other customer
		mockMvc.perform(post("/api/reviews")
						.with(user(customer2Principal))
						.with(csrf())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"productId\":" + freshProduct.getId() + ",\"orderItemId\":" + completedItem.getId() + ",\"rating\":5}"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("REVIEW_FORBIDDEN"));

		// Create valid review
		MvcResult created = mockMvc.perform(post("/api/reviews")
						.with(user(customer1Principal))
						.with(csrf())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"productId\":" + freshProduct.getId() + ",\"orderItemId\":" + completedItem.getId() + ",\"rating\":5,\"content\":\"Rất ngọt\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("VISIBLE"))
				.andExpect(jsonPath("$.data.editCount").value(0))
				.andReturn();
		Long reviewId = extractId(created);

		// Public GET visible reviews without login -> PublicReviewDto only (shortened name, no sensitive fields)
		mockMvc.perform(get("/api/products/" + freshProduct.getId() + "/reviews"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.averageRating").value(5.0))
				.andExpect(jsonPath("$.data.totalReviews").value(1))
				.andExpect(jsonPath("$.data.items[0].customerName").value("Nguyễn M. A."))
				.andExpect(jsonPath("$.data.items[0].customerId").doesNotExist())
				.andExpect(jsonPath("$.data.items[0].orderItemId").doesNotExist())
				.andExpect(jsonPath("$.data.items[0].orderCode").doesNotExist())
				.andExpect(jsonPath("$.data.items[0].hiddenReason").doesNotExist());

		// Admin filter by productId + status
		mockMvc.perform(get("/api/admin/reviews")
						.param("productId", String.valueOf(freshProduct.getId()))
						.param("status", "VISIBLE")
						.with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.items[0].id").value(reviewId));

		mockMvc.perform(get("/api/admin/reviews")
						.param("productId", String.valueOf(standardProduct.getId()))
						.with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(0));

		// Edit once succeeds
		mockMvc.perform(put("/api/reviews/" + reviewId)
						.with(user(customer1Principal))
						.with(csrf())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"rating\":4,\"content\":\"Đã sửa 1 lần\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.rating").value(4))
				.andExpect(jsonPath("$.data.editCount").value(1));

		// Second edit rejected
		mockMvc.perform(put("/api/reviews/" + reviewId)
						.with(user(customer1Principal))
						.with(csrf())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"rating\":3,\"content\":\"Sửa lần 2\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("REVIEW_EDIT_LIMIT_EXCEEDED"));

		// Customer forbidden on admin endpoint
		mockMvc.perform(get("/api/admin/reviews").with(user(customer1Principal)))
				.andExpect(status().isForbidden());

		// Admin hide requires reason and enforces max 500 chars
		mockMvc.perform(post("/api/admin/reviews/" + reviewId + "/hide")
						.with(user(adminPrincipal))
						.with(csrf())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"reason\":\"   \"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("HIDDEN_REASON_REQUIRED"));

		String tooLongHiddenReason = "a".repeat(501);
		mockMvc.perform(post("/api/admin/reviews/" + reviewId + "/hide")
						.with(user(adminPrincipal))
						.with(csrf())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"reason\":\"" + tooLongHiddenReason + "\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("HIDDEN_REASON_TOO_LONG"));

		mockMvc.perform(post("/api/admin/reviews/" + reviewId + "/hide")
						.with(user(adminPrincipal))
						.with(csrf())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"reason\":\"Ngôn từ không phù hợp\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("HIDDEN"))
				.andExpect(jsonPath("$.data.rating").value(4))
				.andExpect(jsonPath("$.data.content").value("Đã sửa 1 lần"));

		// GET /api/reviews/me still returns HIDDEN review
		mockMvc.perform(get("/api/reviews/me").with(user(customer1Principal)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(1))
				.andExpect(jsonPath("$.data[0].status").value("HIDDEN"));

		// Public list now excludes HIDDEN
		mockMvc.perform(get("/api/products/" + freshProduct.getId() + "/reviews"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalReviews").value(0))
				.andExpect(jsonPath("$.data.averageRating").value(0.0));

		// Admin restores HIDDEN -> VISIBLE
		mockMvc.perform(post("/api/admin/reviews/" + reviewId + "/restore")
						.with(user(adminPrincipal))
						.with(csrf()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("VISIBLE"));

		// Customer soft-deletes review -> DELETED
		mockMvc.perform(delete("/api/reviews/" + reviewId)
						.with(user(customer1Principal))
						.with(csrf()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("DELETED"));

		// GET /api/reviews/me excludes DELETED review
		mockMvc.perform(get("/api/reviews/me").with(user(customer1Principal)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(0));

		// Admin CANNOT restore DELETED review
		mockMvc.perform(post("/api/admin/reviews/" + reviewId + "/restore")
						.with(user(adminPrincipal))
						.with(csrf()))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("CANNOT_RESTORE_DELETED_REVIEW"));

		// Customer CANNOT recreate review after soft delete
		mockMvc.perform(post("/api/reviews")
						.with(user(customer1Principal))
						.with(csrf())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"productId\":" + freshProduct.getId() + ",\"orderItemId\":" + completedItem.getId() + ",\"rating\":5}"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("REVIEW_ALREADY_EXISTS"));

		assertThat(auditLogRepository.findAll())
				.extracting(a -> a.getAction())
				.contains("REVIEW_HIDE", "REVIEW_RESTORE");
	}

	@Test
	void complaintLifecycleEnforcesDeadlinesMaxOneActiveMultiBatchImagesAndStrictStateMachine() throws Exception {
		LocalDateTime now = LocalDateTime.now(clock);

		// FRESH within 48h (with 2 ISSUED allocations)
		Order freshOkOrder = saveOrder(customer1, OrderStatus.COMPLETED, now.minusHours(12), freshSku, DeliveryGroup.FRESH, batchA, batchB);
		OrderItem freshOkItem = freshOkOrder.getItems().get(0);

		// FRESH expired (> 48h)
		Order freshExpiredOrder = saveOrder(customer1, OrderStatus.COMPLETED, now.minusHours(49), freshSku, DeliveryGroup.FRESH, batchA, null);
		OrderItem freshExpiredItem = freshExpiredOrder.getItems().get(0);

		// STANDARD expired (> 7 days)
		Order stdExpiredOrder = saveOrder(customer1, OrderStatus.COMPLETED, now.minusDays(8), standardSku, DeliveryGroup.STANDARD, batchStd, null);
		OrderItem stdExpiredItem = stdExpiredOrder.getItems().get(0);

		byte[] pngBytes = createTinyPng();
		MockMultipartFile img1 = new MockMultipartFile("images", "ev1.png", MediaType.IMAGE_PNG_VALUE, pngBytes);
		MockMultipartFile img2 = new MockMultipartFile("images", "ev2.png", MediaType.IMAGE_PNG_VALUE, pngBytes);
		MockMultipartFile img3 = new MockMultipartFile("images", "ev3.png", MediaType.IMAGE_PNG_VALUE, pngBytes);
		MockMultipartFile img4 = new MockMultipartFile("images", "ev4.png", MediaType.IMAGE_PNG_VALUE, pngBytes);

		// Reject FRESH > 48h
		mockMvc.perform(multipart("/api/complaints")
						.param("orderItemId", String.valueOf(freshExpiredItem.getId()))
						.param("reason", "Hư hỏng")
						.param("description", "Quá hạn 48h")
						.with(user(customer1Principal))
						.with(csrf()))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("COMPLAINT_WINDOW_EXPIRED"));

		// Reject STANDARD > 7 days
		mockMvc.perform(multipart("/api/complaints")
						.param("orderItemId", String.valueOf(stdExpiredItem.getId()))
						.param("reason", "Rách bao")
						.param("description", "Quá hạn 7 ngày")
						.with(user(customer1Principal))
						.with(csrf()))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("COMPLAINT_WINDOW_EXPIRED"));

		// Reject reason > 160 chars
		mockMvc.perform(multipart("/api/complaints")
						.param("orderItemId", String.valueOf(freshOkItem.getId()))
						.param("reason", "r".repeat(161))
						.param("description", "Lý do vượt giới hạn 160 ký tự")
						.with(user(customer1Principal))
						.with(csrf()))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("COMPLAINT_REASON_TOO_LONG"));

		// Reject > 3 images
		mockMvc.perform(multipart("/api/complaints")
						.file(img1).file(img2).file(img3).file(img4)
						.param("orderItemId", String.valueOf(freshOkItem.getId()))
						.param("reason", "Dập vỏ")
						.param("description", "Gửi 4 ảnh")
						.with(user(customer1Principal))
						.with(csrf()))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("TOO_MANY_COMPLAINT_IMAGES"));

		// Create valid complaint with 2 images -> auto-links 2 ISSUED batches & stores real publicId
		MvcResult created = mockMvc.perform(multipart("/api/complaints")
						.file(img1).file(img2)
						.param("orderItemId", String.valueOf(freshOkItem.getId()))
						.param("reason", "Xoài bị dập")
						.param("description", "Hai trái bị dập phần đầu")
						.with(user(customer1Principal))
						.with(csrf()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("OPEN"))
				.andExpect(jsonPath("$.data.batches.length()").value(2))
				.andExpect(jsonPath("$.data.images.length()").value(2))
				.andExpect(jsonPath("$.data.images[0].publicId").isNotEmpty())
				.andReturn();
		Long complaintId = extractId(created);

		// Reject second active complaint on same order_item
		mockMvc.perform(multipart("/api/complaints")
						.param("orderItemId", String.valueOf(freshOkItem.getId()))
						.param("reason", "Gửi trùng")
						.param("description", "Khiếu nại đang mở")
						.with(user(customer1Principal))
						.with(csrf()))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("ACTIVE_COMPLAINT_EXISTS"));

		// Reject other customer viewing complaint
		mockMvc.perform(get("/api/complaints/" + complaintId).with(user(customer2Principal)))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("COMPLAINT_FORBIDDEN"));

		// Strict state machine: reject skipping OPEN -> RESOLVED
		mockMvc.perform(patch("/api/admin/complaints/" + complaintId + "/status")
						.with(user(adminPrincipal))
						.with(csrf())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"status\":\"RESOLVED\",\"adminNote\":\"Nhảy cóc\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_COMPLAINT_TRANSITION"));

		// OPEN -> IN_REVIEW succeeds
		mockMvc.perform(patch("/api/admin/complaints/" + complaintId + "/status")
						.with(user(adminPrincipal))
						.with(csrf())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"status\":\"IN_REVIEW\",\"adminNote\":\"Đã tiếp nhận kiểm tra lô\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("IN_REVIEW"));

		// IN_REVIEW -> RESOLVED requires adminNote
		mockMvc.perform(patch("/api/admin/complaints/" + complaintId + "/status")
						.with(user(adminPrincipal))
						.with(csrf())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"status\":\"RESOLVED\",\"adminNote\":\"\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("ADMIN_NOTE_REQUIRED"));

		// IN_REVIEW -> RESOLVED with adminNote succeeds
		mockMvc.perform(patch("/api/admin/complaints/" + complaintId + "/status")
						.with(user(adminPrincipal))
						.with(csrf())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"status\":\"RESOLVED\",\"adminNote\":\"Đã đổi bù 1 túi mới từ lô an toàn\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("RESOLVED"))
				.andExpect(jsonPath("$.data.resolvedAt").isNotEmpty());

		// Reject reopening RESOLVED -> IN_REVIEW
		mockMvc.perform(patch("/api/admin/complaints/" + complaintId + "/status")
						.with(user(adminPrincipal))
						.with(csrf())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"status\":\"IN_REVIEW\",\"adminNote\":\"Mở lại\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_COMPLAINT_TRANSITION"));

		// Allowed to create a new complaint on same order_item after previous ended & still within 48h window
		mockMvc.perform(multipart("/api/complaints")
						.param("orderItemId", String.valueOf(freshOkItem.getId()))
						.param("reason", "Phát sinh thêm vấn đề")
						.param("description", "Vẫn còn trong 48 giờ")
						.with(user(customer1Principal))
						.with(csrf()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("OPEN"));

		assertThat(auditLogRepository.findAll())
				.extracting(a -> a.getAction())
				.contains("COMPLAINT_STATUS_UPDATE");
	}

	private Long extractId(MvcResult result) throws Exception {
		JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
		return root.path("data").path("id").asLong();
	}

	private byte[] createTinyPng() throws Exception {
		BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		g.setColor(Color.GREEN);
		g.fillRect(0, 0, 16, 16);
		g.dispose();
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(img, "PNG", out);
		return out.toByteArray();
	}

	private User saveUser(String email, String name, Role role, LocalDateTime now) {
		return userRepository.save(User.builder()
				.email(email)
				.passwordHash("hashed")
				.fullName(name)
				.role(role)
				.locked(false)
				.sessionVersion(1)
				.createdAt(now)
				.updatedAt(now)
				.build());
	}

	private ProductBatch saveBatch(String code, Farm farm, ProductSku sku, LocalDateTime now) {
		return batchRepository.save(ProductBatch.builder()
				.batchCode(code)
				.qrToken("QR-" + code)
				.farm(farm)
				.sku(sku)
				.harvestDate(LocalDate.now(clock).minusDays(2))
				.expiryDate(LocalDate.now(clock).plusDays(15))
				.receivedQty(50)
				.onHandQty(40)
				.reservedQty(0)
				.issuedQty(10)
				.status(BatchStatus.SAFE)
				.createdAt(now)
				.updatedAt(now)
				.build());
	}

	private Order saveOrder(
			User customer,
			OrderStatus status,
			LocalDateTime completedAt,
			ProductSku sku,
			DeliveryGroup group,
			ProductBatch firstBatch,
			ProductBatch secondBatch
	) {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		LocalDateTime now = LocalDateTime.now(clock);
		Order order = Order.builder()
				.orderCode("ORD-BE02-" + suffix)
				.user(customer)
				.idempotencyKey("idem-be02-" + suffix)
				.cartHash("hash-" + suffix)
				.orderStatus(status)
				.paymentMethod(PaymentMethod.COD)
				.paymentStatus(status == OrderStatus.COMPLETED ? PaymentStatus.PAID : PaymentStatus.UNPAID)
				.deliveryMode(DeliveryMode.WAREHOUSE_PICKUP)
				.shipmentStatus(status == OrderStatus.COMPLETED ? ShipmentStatus.DELIVERED : ShipmentStatus.NOT_CREATED)
				.recipientName(customer.getFullName())
				.recipientPhone("0901234567")
				.subtotalVnd(sku.getPriceVnd())
				.shippingFeeVnd(0L)
				.totalAmountVnd(sku.getPriceVnd())
				.totalWeightGrams(sku.getWeightGrams())
				.containsFresh(group == DeliveryGroup.FRESH)
				.completedAt(completedAt)
				.createdAt(now.minusDays(1))
				.updatedAt(now)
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
				.deliveryGroupSnapshot(group)
				.weightGramsSnapshot(sku.getWeightGrams())
				.quantity(secondBatch != null ? 2 : 1)
				.unitPriceVnd(sku.getPriceVnd())
				.lineTotalVnd(sku.getPriceVnd() * (secondBatch != null ? 2 : 1))
				.build();

		if (firstBatch != null) {
			item.getAllocations().add(OrderBatchAllocation.builder()
					.orderItem(item)
					.batch(firstBatch)
					.batchCodeSnapshot(firstBatch.getBatchCode())
					.expiryDateSnapshot(firstBatch.getExpiryDate())
					.allocatedQty(1)
					.status(AllocationStatus.ISSUED)
					.createdAt(now.minusDays(1))
					.updatedAt(now)
					.build());
		}
		if (secondBatch != null) {
			item.getAllocations().add(OrderBatchAllocation.builder()
					.orderItem(item)
					.batch(secondBatch)
					.batchCodeSnapshot(secondBatch.getBatchCode())
					.expiryDateSnapshot(secondBatch.getExpiryDate())
					.allocatedQty(1)
					.status(AllocationStatus.ISSUED)
					.createdAt(now.minusDays(1))
					.updatedAt(now)
					.build());
		}

		order.getItems().add(item);
		return orderRepository.saveAndFlush(order);
	}
}
