package iostar.vn.postpurchase;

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
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class PostPurchaseDatabaseTests {

	@Autowired
	private ProductReviewRepository reviewRepository;
	@Autowired
	private OrderComplaintRepository complaintRepository;
	@Autowired
	private ComplaintBatchRepository complaintBatchRepository;
	@Autowired
	private ComplaintImageRepository complaintImageRepository;
	@Autowired
	private OrderRepository orderRepository;
	@Autowired
	private ProductBatchRepository batchRepository;
	@Autowired
	private FarmRepository farmRepository;
	@Autowired
	private ProductSkuRepository skuRepository;
	@Autowired
	private ProductRepository productRepository;
	@Autowired
	private CategoryRepository categoryRepository;
	@Autowired
	private UserRepository userRepository;
	@Autowired
	private EntityManager entityManager;

	private User customer1;
	private User customer2;
	private User customer3;
	private User admin;
	private Product product;
	private ProductSku sku;
	private ProductBatch batch1;
	private ProductBatch batch2;
	private Order completedOrder1;
	private OrderItem completedOrderItem1;
	private OrderBatchAllocation issuedAlloc1;
	private OrderBatchAllocation issuedAlloc2;

	@BeforeEach
	void setUp() {
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		LocalDateTime now = LocalDateTime.now();

		customer1 = saveUser("c1-" + suffix + "@agritrace.vn", "Khách 1", Role.ROLE_USER, now);
		customer2 = saveUser("c2-" + suffix + "@agritrace.vn", "Khách 2", Role.ROLE_USER, now);
		customer3 = saveUser("c3-" + suffix + "@agritrace.vn", "Khách 3", Role.ROLE_USER, now);
		admin = saveUser("admin-" + suffix + "@agritrace.vn", "Admin", Role.ROLE_ADMIN, now);

		Category category = categoryRepository.save(Category.builder()
				.name("Trái cây DB02 " + suffix)
				.slug("trai-cay-db02-" + suffix)
				.active(true)
				.sortOrder(1)
				.createdAt(now)
				.updatedAt(now)
				.build());

		product = productRepository.save(Product.builder()
				.category(category)
				.name("Xoài DB02 " + suffix)
				.slug("xoai-db02-" + suffix)
				.deliveryGroup(DeliveryGroup.FRESH)
				.status(ProductStatus.ACTIVE)
				.createdAt(now)
				.updatedAt(now)
				.build());

		sku = skuRepository.save(ProductSku.builder()
				.product(product)
				.skuCode("SKU-DB02-" + suffix)
				.variantName("Túi 1kg")
				.unit("túi")
				.priceVnd(85_000L)
				.weightGrams(1000)
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());

		Farm farm = farmRepository.save(Farm.builder()
				.code("FRM-DB02-" + suffix)
				.name("Nông trại DB02")
				.province("Đồng Tháp")
				.address("Cao Lãnh")
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());

		batch1 = saveBatch("LOT-A-" + suffix, farm, now);
		batch2 = saveBatch("LOT-B-" + suffix, farm, now);

		completedOrder1 = createCompletedOrderWithTwoAllocations(customer1, suffix, now);
		completedOrderItem1 = completedOrder1.getItems().get(0);
		issuedAlloc1 = completedOrderItem1.getAllocations().get(0);
		issuedAlloc2 = completedOrderItem1.getAllocations().get(1);
	}

	@Test
	void reviewEnforcesUniqueCustomerProductAndCheckConstraints() {
		LocalDateTime now = LocalDateTime.now();

		// Valid review with null content (optional) and editCount = 0
		ProductReview saved = reviewRepository.saveAndFlush(ProductReview.builder()
				.customer(customer1)
				.product(product)
				.orderItem(completedOrderItem1)
				.rating(5)
				.content(null)
				.status(ReviewStatus.VISIBLE)
				.editCount(0)
				.createdAt(now)
				.updatedAt(now)
				.build());
		assertThat(saved.getId()).isNotNull();
		assertThat(reviewRepository.existsByCustomerIdAndProductId(customer1.getId(), product.getId())).isTrue();

		// Allowed edit once (editCount = 1) and soft-delete (status = DELETED)
		saved.setContent("Đã chỉnh sửa nhận xét");
		saved.setEditCount(1);
		saved.setEditedAt(now);
		saved.setStatus(ReviewStatus.DELETED);
		reviewRepository.saveAndFlush(saved);

		// Duplicate (customer_id, product_id) rejected even after soft-delete
		ProductReview duplicate = ProductReview.builder()
				.customer(customer1)
				.product(product)
				.orderItem(completedOrderItem1)
				.rating(4)
				.status(ReviewStatus.VISIBLE)
				.editCount(0)
				.createdAt(now)
				.updatedAt(now)
				.build();
		assertThatThrownBy(() -> reviewRepository.saveAndFlush(duplicate))
				.isInstanceOf(DataIntegrityViolationException.class);

		// Invalid rating > 5 rejected by CHECK constraint
		ProductReview invalidRating = ProductReview.builder()
				.customer(customer2)
				.product(product)
				.orderItem(completedOrderItem1)
				.rating(6)
				.status(ReviewStatus.VISIBLE)
				.editCount(0)
				.createdAt(now)
				.updatedAt(now)
				.build();
		assertThatThrownBy(() -> reviewRepository.saveAndFlush(invalidRating))
				.isInstanceOf(DataIntegrityViolationException.class);

		// Invalid editCount = 2 rejected by CHECK constraint
		ProductReview invalidEditCount = ProductReview.builder()
				.customer(customer3)
				.product(product)
				.orderItem(completedOrderItem1)
				.rating(5)
				.status(ReviewStatus.VISIBLE)
				.editCount(2)
				.createdAt(now)
				.updatedAt(now)
				.build();
		assertThatThrownBy(() -> reviewRepository.saveAndFlush(invalidEditCount))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void publicVisibleReviewsAndAverageRatingExcludeHiddenAndDeleted() {
		LocalDateTime now = LocalDateTime.now();

		reviewRepository.saveAndFlush(ProductReview.builder()
				.customer(customer1)
				.product(product)
				.orderItem(completedOrderItem1)
				.rating(5)
				.content("Rất tươi ngon")
				.status(ReviewStatus.VISIBLE)
				.editCount(0)
				.createdAt(now.minusMinutes(10))
				.updatedAt(now.minusMinutes(10))
				.build());

		reviewRepository.saveAndFlush(ProductReview.builder()
				.customer(customer2)
				.product(product)
				.orderItem(completedOrderItem1)
				.rating(3)
				.content("Tạm ổn")
				.status(ReviewStatus.VISIBLE)
				.editCount(0)
				.createdAt(now.minusMinutes(5))
				.updatedAt(now.minusMinutes(5))
				.build());

		// Admin-hidden review preserves content & audit fields, excluded from public avg
		ProductReview hidden = reviewRepository.saveAndFlush(ProductReview.builder()
				.customer(customer3)
				.product(product)
				.orderItem(completedOrderItem1)
				.rating(1)
				.content("Nội dung bị ẩn nhưng vẫn lưu giữ")
				.status(ReviewStatus.HIDDEN)
				.editCount(0)
				.hiddenReason("Vi phạm ngôn từ")
				.hiddenBy(admin)
				.hiddenAt(now)
				.createdAt(now)
				.updatedAt(now)
				.build());

		Page<ProductReview> visiblePage = reviewRepository.findByProductIdAndStatusOrderByCreatedAtDesc(
				product.getId(), ReviewStatus.VISIBLE, PageRequest.of(0, 10));
		assertThat(visiblePage.getTotalElements()).isEqualTo(2);

		Double avg = reviewRepository.findAverageRatingByProductIdAndStatus(product.getId(), ReviewStatus.VISIBLE);
		assertThat(avg).isEqualTo(4.0);

		ProductReview reloadedHidden = reviewRepository.findById(hidden.getId()).orElseThrow();
		assertThat(reloadedHidden.getContent()).isEqualTo("Nội dung bị ẩn nhưng vẫn lưu giữ");
		assertThat(reloadedHidden.getHiddenReason()).isEqualTo("Vi phạm ngôn từ");
	}

	@Test
	@Transactional
	void complaintLinksMultipleIssuedAllocationsAndEnforcesMaxThreeImages() {
		LocalDateTime now = LocalDateTime.now();
		String code = "KN-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();

		OrderComplaint complaint = complaintRepository.saveAndFlush(OrderComplaint.builder()
				.complaintCode(code)
				.orderItem(completedOrderItem1)
				.reason("Sản phẩm bị dập khi giao")
				.description("Hai trái xoài bị dập vỏ")
				.status(ComplaintStatus.OPEN)
				.createdAt(now)
				.updatedAt(now)
				.build());

		// Link 2 ISSUED allocations from 2 different batches to the same complaint
		complaintBatchRepository.saveAndFlush(ComplaintBatch.of(complaint, issuedAlloc1));
		complaintBatchRepository.saveAndFlush(ComplaintBatch.of(complaint, issuedAlloc2));

		entityManager.flush();
		entityManager.clear();

		List<ComplaintBatch> linkedBatches = complaintBatchRepository
				.findByComplaintIdWithAllocationAndBatch(complaint.getId());
		assertThat(linkedBatches).hasSize(2);
		assertThat(linkedBatches)
				.extracting(cb -> cb.getAllocation().getBatch().getBatchCode())
				.containsExactlyInAnyOrder(batch1.getBatchCode(), batch2.getBatchCode());

		// Customer & Order lookup via orderItem without redundant columns
		List<OrderComplaint> byCustomer = complaintRepository.findByCustomerIdWithOrderItem(customer1.getId());
		assertThat(byCustomer).extracting(OrderComplaint::getComplaintCode).contains(code);

		List<OrderComplaint> byOrder = complaintRepository.findByOrderItemOrderIdOrderByCreatedAtDesc(completedOrder1.getId());
		assertThat(byOrder).extracting(OrderComplaint::getComplaintCode).contains(code);

		// Up to 3 evidence images allowed with unique display_order 1..3
		OrderComplaint managed = complaintRepository.findById(complaint.getId()).orElseThrow();
		for (int i = 1; i <= 3; i++) {
			complaintImageRepository.saveAndFlush(ComplaintImage.builder()
					.complaint(managed)
					.imageUrl("https://res.cloudinary.com/demo/image/upload/v1/kn_" + i + ".jpg")
					.publicId("agritrace/complaints/kn_" + i)
					.displayOrder(i)
					.createdAt(now)
					.build());
		}
		assertThat(complaintImageRepository.findByComplaintIdOrderByDisplayOrderAsc(managed.getId())).hasSize(3);

		// 4th image (display_order = 4) rejected by CHECK constraint
		ComplaintImage fourth = ComplaintImage.builder()
				.complaint(managed)
				.imageUrl("https://res.cloudinary.com/demo/image/upload/v1/kn_4.jpg")
				.publicId("agritrace/complaints/kn_4")
				.displayOrder(4)
				.createdAt(now)
				.build();
		assertThatThrownBy(() -> complaintImageRepository.saveAndFlush(fourth))
				.isInstanceOf(DataIntegrityViolationException.class);

		// Null Cloudinary public_id rejected by NOT NULL constraint
		ComplaintImage missingPublicId = ComplaintImage.builder()
				.complaint(managed)
				.imageUrl("https://res.cloudinary.com/demo/image/upload/v1/kn_missing.jpg")
				.publicId(null)
				.displayOrder(1)
				.createdAt(now)
				.build();
		assertThatThrownBy(() -> complaintImageRepository.saveAndFlush(missingPublicId))
				.isInstanceOf(DataIntegrityViolationException.class);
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

	private ProductBatch saveBatch(String code, Farm farm, LocalDateTime now) {
		return batchRepository.save(ProductBatch.builder()
				.batchCode(code)
				.qrToken("QR-" + code)
				.farm(farm)
				.sku(sku)
				.harvestDate(LocalDate.now().minusDays(2))
				.expiryDate(LocalDate.now().plusDays(10))
				.receivedQty(50)
				.onHandQty(40)
				.reservedQty(0)
				.issuedQty(10)
				.status(BatchStatus.SAFE)
				.createdAt(now)
				.updatedAt(now)
				.build());
	}

	private Order createCompletedOrderWithTwoAllocations(User customer, String suffix, LocalDateTime now) {
		Order order = Order.builder()
				.orderCode("ORD-DB02-" + suffix)
				.user(customer)
				.idempotencyKey("idem-db02-" + suffix)
				.cartHash("hash-" + suffix)
				.orderStatus(OrderStatus.COMPLETED)
				.paymentMethod(PaymentMethod.COD)
				.paymentStatus(PaymentStatus.PAID)
				.deliveryMode(DeliveryMode.WAREHOUSE_PICKUP)
				.shipmentStatus(ShipmentStatus.DELIVERED)
				.recipientName(customer.getFullName())
				.recipientPhone("0901234567")
				.subtotalVnd(170_000L)
				.shippingFeeVnd(0L)
				.totalAmountVnd(170_000L)
				.totalWeightGrams(2000)
				.containsFresh(true)
				.completedAt(now.minusHours(4))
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
				.variantNameSnapshot(sku.getVariantName())
				.unitSnapshot(sku.getUnit())
				.deliveryGroupSnapshot(DeliveryGroup.FRESH)
				.weightGramsSnapshot(sku.getWeightGrams())
				.quantity(2)
				.unitPriceVnd(sku.getPriceVnd())
				.lineTotalVnd(170_000L)
				.build();

		OrderBatchAllocation alloc1 = OrderBatchAllocation.builder()
				.orderItem(item)
				.batch(batch1)
				.batchCodeSnapshot(batch1.getBatchCode())
				.expiryDateSnapshot(batch1.getExpiryDate())
				.allocatedQty(1)
				.status(AllocationStatus.ISSUED)
				.createdAt(now.minusDays(1))
				.updatedAt(now)
				.build();

		OrderBatchAllocation alloc2 = OrderBatchAllocation.builder()
				.orderItem(item)
				.batch(batch2)
				.batchCodeSnapshot(batch2.getBatchCode())
				.expiryDateSnapshot(batch2.getExpiryDate())
				.allocatedQty(1)
				.status(AllocationStatus.ISSUED)
				.createdAt(now.minusDays(1))
				.updatedAt(now)
				.build();

		item.getAllocations().add(alloc1);
		item.getAllocations().add(alloc2);
		order.getItems().add(item);

		return orderRepository.saveAndFlush(order);
	}
}
