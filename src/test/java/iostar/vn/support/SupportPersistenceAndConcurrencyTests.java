package iostar.vn.support;

import iostar.vn.auth.Role;
import iostar.vn.auth.User;
import iostar.vn.auth.UserRepository;
import iostar.vn.catalog.Category;
import iostar.vn.catalog.CategoryRepository;
import iostar.vn.catalog.DeliveryGroup;
import iostar.vn.catalog.Product;
import iostar.vn.catalog.ProductRepository;
import iostar.vn.catalog.ProductSku;
import iostar.vn.catalog.ProductSkuRepository;
import iostar.vn.catalog.ProductStatus;
import iostar.vn.common.AuditLog;
import iostar.vn.common.AuditLogRepository;
import iostar.vn.common.AuditSeverity;
import iostar.vn.common.BusinessException;
import iostar.vn.cart.SaleType;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.groups.Tuple.tuple;

@SpringBootTest
@ActiveProfiles("test")
class SupportPersistenceAndConcurrencyTests {

	@Autowired
	private SupportAttachmentRepository supportAttachmentRepository;

	@Autowired
	private SupportMessageRepository supportMessageRepository;

	@Autowired
	private SupportConversationRepository supportConversationRepository;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private OrderRepository orderRepository;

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
	private AuditLogRepository auditLogRepository;

	@Autowired
	private SupportChatService supportChatService;

	@Autowired
	private SupportPresenceService supportPresenceService;

	@Autowired
	private Clock clock;

	private static final byte[] VALID_PNG_BYTES = new byte[] {
			(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
			0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52
	};

	private final List<Product> extraProducts = new ArrayList<>();
	private final List<ProductBatch> extraBatches = new ArrayList<>();
	private final List<String> uploadedUrls = new ArrayList<>();

	private LocalDateTime now;
	private User customer1;
	private User customer2;
	private User admin;
	private Category category;
	private Product product;
	private ProductSku sku;
	private Farm farm;
	private ProductBatch batch;
	private Order order;
	private String suffix;

	@BeforeEach
	void setUp() {
		cleanSupportTables();
		now = LocalDateTime.now(clock).withNano(0);
		suffix = UUID.randomUUID().toString().substring(0, 6);

		customer1 = saveUser("Nguyễn Minh Anh " + suffix, "minhanh-" + suffix + "@example.com", Role.ROLE_USER);
		customer2 = saveUser("Trần Quốc Bảo " + suffix, "quocbao-" + suffix + "@example.com", Role.ROLE_USER);
		admin = saveUser("CSKH AgriTrace " + suffix, "cskh-" + suffix + "@agritrace.vn", Role.ROLE_ADMIN);

		category = categoryRepository.save(Category.builder()
				.name("Trái cây " + suffix)
				.slug("trai-cay-" + suffix)
				.sortOrder(1)
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());

		product = productRepository.save(Product.builder()
				.category(category)
				.name("Xoài Cát Chu " + suffix)
				.slug("xoai-cat-chu-" + suffix)
				.deliveryGroup(DeliveryGroup.FRESH)
				.status(ProductStatus.ACTIVE)
				.featured(false)
				.createdAt(now)
				.updatedAt(now)
				.build());

		sku = productSkuRepository.save(ProductSku.builder()
				.product(product)
				.skuCode("SKU-XOAI-" + suffix)
				.variantName("Hộp 1kg")
				.unit("kg")
				.priceVnd(85000)
				.weightGrams(1000)
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());

		farm = farmRepository.save(Farm.builder()
				.code("FARM-" + suffix)
				.name("Nông trại Cao Lãnh " + suffix)
				.province("Đồng Tháp")
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());

		batch = productBatchRepository.save(ProductBatch.builder()
				.batchCode("BATCH-DL-" + suffix)
				.qrToken("QR-DL-" + suffix)
				.farm(farm)
				.sku(sku)
				.harvestDate(LocalDate.now(clock).minusDays(1))
				.expiryDate(LocalDate.now(clock).plusDays(5))
				.receivedQty(50)
				.onHandQty(50)
				.status(BatchStatus.SAFE)
				.createdAt(now)
				.updatedAt(now)
				.build());

		order = orderRepository.save(Order.builder()
				.orderCode("AT-ORD-" + suffix)
				.user(customer1)
				.idempotencyKey("idem-" + suffix)
				.cartHash("hash-" + suffix)
				.orderStatus(OrderStatus.PENDING)
				.paymentMethod(PaymentMethod.VNPAY)
				.paymentStatus(PaymentStatus.PENDING)
				.deliveryMode(DeliveryMode.FRESH_SAME_DAY)
				.shipmentStatus(ShipmentStatus.NOT_CREATED)
				.recipientName(customer1.getFullName())
				.recipientPhone("0901234567")
				.containsFresh(true)
				.totalWeightGrams(1000)
				.subtotalVnd(85000)
				.shippingFeeVnd(20000)
				.totalAmountVnd(105000)
				.createdAt(now)
				.updatedAt(now)
				.build());
	}

	@AfterEach
	void tearDown() {
		cleanSupportTables();
		supportPresenceService.unregisterSession("presence-s1");
		supportPresenceService.unregisterSession("presence-s2");
		for (String url : uploadedUrls) {
			if (url != null && url.startsWith("/uploads/")) {
				try {
					Files.deleteIfExists(Path.of("target/test-uploads").resolve(url.substring("/uploads/".length())));
				} catch (Exception ignored) {
				}
			}
		}
		uploadedUrls.clear();
		if (order != null && order.getId() != null) {
			orderRepository.deleteById(order.getId());
		}
		for (ProductBatch b : extraBatches) {
			if (b.getId() != null) {
				productBatchRepository.deleteById(b.getId());
			}
		}
		extraBatches.clear();
		if (batch != null && batch.getId() != null) {
			productBatchRepository.deleteById(batch.getId());
		}
		if (sku != null && sku.getId() != null) {
			productSkuRepository.deleteById(sku.getId());
		}
		for (Product p : extraProducts) {
			if (p.getId() != null) {
				productRepository.deleteById(p.getId());
			}
		}
		extraProducts.clear();
		if (product != null && product.getId() != null) {
			productRepository.deleteById(product.getId());
		}
		if (category != null && category.getId() != null) {
			categoryRepository.deleteById(category.getId());
		}
		if (farm != null && farm.getId() != null) {
			farmRepository.deleteById(farm.getId());
		}
		if (customer1 != null && customer1.getId() != null) {
			userRepository.deleteById(customer1.getId());
		}
		if (customer2 != null && customer2.getId() != null) {
			userRepository.deleteById(customer2.getId());
		}
		if (admin != null && admin.getId() != null) {
			userRepository.deleteById(admin.getId());
		}
	}

	@Test
	void activeContextKeyPreventsDuplicateOpenConversationsButAllowsMultipleResolvedNulls() {
		assertThat(SupportConversation.buildActiveContextKey(SupportContextType.GENERAL, null, null, null))
				.isEqualTo("GENERAL");
		assertThat(SupportConversation.buildActiveContextKey(SupportContextType.ORDER, 10L, null, null))
				.isEqualTo("ORDER:10");
		assertThat(SupportConversation.buildActiveContextKey(SupportContextType.PRODUCT, null, 20L, null))
				.isEqualTo("PRODUCT:20");
		assertThat(SupportConversation.buildActiveContextKey(SupportContextType.BATCH, null, null, 30L))
				.isEqualTo("BATCH:30");

		assertThat(SupportIssueCategory.defaultFor(SupportContextType.ORDER)).isEqualTo(SupportIssueCategory.ORDER_PAYMENT);
		assertThat(SupportIssueCategory.defaultFor(SupportContextType.BATCH)).isEqualTo(SupportIssueCategory.TRACE_QR);
		assertThat(SupportIssueCategory.defaultFor(SupportContextType.PRODUCT)).isEqualTo(SupportIssueCategory.GENERAL);
		assertThat(SupportIssueCategory.defaultFor(SupportContextType.GENERAL)).isEqualTo(SupportIssueCategory.GENERAL);

		SupportConversation conv1 = supportConversationRepository.saveAndFlush(SupportConversation.builder()
				.conversationCode("SUP-C1-" + suffix)
				.customer(customer1)
				.contextType(SupportContextType.ORDER)
				.order(order)
				.activeContextKey("ORDER:10")
				.issueCategory(SupportIssueCategory.ORDER_PAYMENT)
				.status(SupportConversationStatus.OPEN)
				.lastMessageAt(now)
				.createdAt(now)
				.updatedAt(now)
				.build());

		assertThat(supportConversationRepository.findByCustomerIdAndActiveContextKey(customer1.getId(), "ORDER:10"))
				.isPresent()
				.get()
				.extracting(SupportConversation::getId)
				.isEqualTo(conv1.getId());
		assertThat(supportConversationRepository.existsByIdAndCustomerId(conv1.getId(), customer1.getId())).isTrue();
		assertThat(supportConversationRepository.existsByIdAndCustomerId(conv1.getId(), customer2.getId())).isFalse();

		assertThatThrownBy(() -> supportConversationRepository.saveAndFlush(SupportConversation.builder()
				.conversationCode("SUP-DUP-" + suffix)
				.customer(customer1)
				.contextType(SupportContextType.ORDER)
				.order(order)
				.activeContextKey("ORDER:10")
				.issueCategory(SupportIssueCategory.ORDER_PAYMENT)
				.status(SupportConversationStatus.OPEN)
				.lastMessageAt(now)
				.createdAt(now)
				.updatedAt(now)
				.build()))
				.isInstanceOf(DataIntegrityViolationException.class);

		conv1.setStatus(SupportConversationStatus.RESOLVED);
		conv1.setActiveContextKey(null);
		conv1.setResolvedAt(now.plusMinutes(5));
		conv1.setResolvedByAdmin(admin);
		supportConversationRepository.saveAndFlush(conv1);

		SupportConversation conv2 = supportConversationRepository.saveAndFlush(SupportConversation.builder()
				.conversationCode("SUP-C2-" + suffix)
				.customer(customer1)
				.contextType(SupportContextType.ORDER)
				.order(order)
				.activeContextKey("ORDER:10")
				.issueCategory(SupportIssueCategory.ORDER_PAYMENT)
				.status(SupportConversationStatus.OPEN)
				.lastMessageAt(now.plusMinutes(10))
				.createdAt(now.plusMinutes(10))
				.updatedAt(now.plusMinutes(10))
				.build());

		conv2.setStatus(SupportConversationStatus.RESOLVED);
		conv2.setActiveContextKey(null);
		conv2.setResolvedAt(now.plusMinutes(15));
		conv2.setResolvedByAdmin(admin);
		supportConversationRepository.saveAndFlush(conv2);

		assertThat(supportConversationRepository.findAll())
				.extracting(SupportConversation::getId, SupportConversation::getStatus, SupportConversation::getActiveContextKey)
				.containsExactlyInAnyOrder(
						tuple(conv1.getId(), SupportConversationStatus.RESOLVED, null),
						tuple(conv2.getId(), SupportConversationStatus.RESOLVED, null)
				);
		assertThat(userRepository.findById(customer1.getId())).isPresent();
		assertThat(orderRepository.findById(order.getId())).isPresent();
	}

	@Test
	void messageKeysetQueriesAndClientMessageIdUniquenessWork() {
		SupportConversation conv = supportConversationRepository.saveAndFlush(SupportConversation.builder()
				.conversationCode("SUP-MSG-" + suffix)
				.customer(customer1)
				.contextType(SupportContextType.PRODUCT)
				.product(product)
				.activeContextKey(SupportConversation.buildActiveContextKey(SupportContextType.PRODUCT, null, product.getId(), null))
				.issueCategory(SupportIssueCategory.GENERAL)
				.status(SupportConversationStatus.OPEN)
				.lastMessageAt(now)
				.createdAt(now)
				.updatedAt(now)
				.build());

		SupportMessage m1 = saveMessage(conv, customer1, SupportSenderRole.CUSTOMER, SupportMessageType.TEXT, "Tin 1", "cid-1", now);
		SupportMessage m2 = saveMessage(conv, null, SupportSenderRole.SYSTEM, SupportMessageType.SYSTEM_NOTICE, "Ngoài giờ trực", null, now.plusSeconds(1));
		SupportMessage m3 = saveMessage(conv, admin, SupportSenderRole.ADMIN, SupportMessageType.TEXT, "Tin 3", null, now.plusSeconds(2));
		SupportMessage m4 = saveMessage(conv, customer1, SupportSenderRole.CUSTOMER, SupportMessageType.TEXT, "Tin 4", "cid-4", now.plusSeconds(3));
		SupportMessage m5 = saveMessage(conv, admin, SupportSenderRole.ADMIN, SupportMessageType.TEXT, "Tin 5", "cid-5", now.plusSeconds(4));

		assertThat(supportMessageRepository.findByConversationIdOrderByIdDesc(conv.getId(), PageRequest.of(0, 2)))
				.extracting(SupportMessage::getId)
				.containsExactly(m5.getId(), m4.getId());

		assertThat(supportMessageRepository.findByConversationIdAndIdLessThanOrderByIdDesc(
				conv.getId(), m4.getId(), PageRequest.of(0, 2)))
				.extracting(SupportMessage::getId)
				.containsExactly(m3.getId(), m2.getId());

		assertThat(supportMessageRepository.findByConversationIdAndIdGreaterThanOrderByIdAsc(
				conv.getId(), m2.getId(), PageRequest.of(0, 5)))
				.extracting(SupportMessage::getId)
				.containsExactly(m3.getId(), m4.getId(), m5.getId());

		assertThat(supportMessageRepository.findByConversationIdAndClientMessageId(conv.getId(), "cid-1"))
				.isPresent()
				.get()
				.extracting(SupportMessage::getId)
				.isEqualTo(m1.getId());

		assertThat(supportMessageRepository.countByConversationIdAndSenderRole(conv.getId(), SupportSenderRole.CUSTOMER))
				.isEqualTo(2L);
		assertThat(supportMessageRepository.countByConversationIdAndIdGreaterThanAndSenderRole(
				conv.getId(), m2.getId(), SupportSenderRole.ADMIN))
				.isEqualTo(2L);

		assertThatThrownBy(() -> saveMessage(
				conv, customer1, SupportSenderRole.CUSTOMER, SupportMessageType.TEXT, "Trùng cid", "cid-1", now.plusSeconds(5)))
				.isInstanceOf(DataIntegrityViolationException.class);

		String attUrl = "/uploads/support/" + UUID.randomUUID() + ".jpg";
		supportAttachmentRepository.saveAndFlush(SupportAttachment.builder()
				.conversation(conv)
				.uploaderUser(customer1)
				.attachmentUrl(attUrl)
				.originalFilename("xoai.jpg")
				.sizeBytes(1024L)
				.createdAt(now)
				.build());

		assertThat(supportAttachmentRepository.existsByConversationIdAndUploaderUserIdAndAttachmentUrl(
				conv.getId(), customer1.getId(), attUrl)).isTrue();
		assertThat(supportAttachmentRepository.existsByConversationIdAndUploaderUserIdAndAttachmentUrl(
				conv.getId(), customer2.getId(), attUrl)).isFalse();
	}

	@Test
	void adminInboxSearchFiltersByStatusCategoryAndKeywordAndSumsUnread() {
		LocalDateTime t1 = now.minusMinutes(30);
		LocalDateTime t2 = now.minusMinutes(20);
		LocalDateTime t3 = now.minusMinutes(10);

		SupportConversation generalConv = supportConversationRepository.saveAndFlush(SupportConversation.builder()
				.conversationCode("SUP-GEN-" + suffix)
				.customer(customer1)
				.contextType(SupportContextType.GENERAL)
				.activeContextKey("GENERAL")
				.issueCategory(SupportIssueCategory.GENERAL)
				.status(SupportConversationStatus.OPEN)
				.adminUnreadCount(2)
				.customerUnreadCount(1)
				.lastMessageAt(t1)
				.createdAt(t1)
				.updatedAt(t1)
				.build());

		SupportConversation batchConv = supportConversationRepository.saveAndFlush(SupportConversation.builder()
				.conversationCode("SUP-BAT-" + suffix)
				.customer(customer2)
				.contextType(SupportContextType.BATCH)
				.batch(batch)
				.activeContextKey(null)
				.issueCategory(SupportIssueCategory.TRACE_QR)
				.status(SupportConversationStatus.RESOLVED)
				.adminUnreadCount(0)
				.customerUnreadCount(5)
				.lastMessageAt(t2)
				.resolvedAt(t2)
				.resolvedByAdmin(admin)
				.createdAt(t2)
				.updatedAt(t2)
				.build());

		SupportConversation orderConv = supportConversationRepository.saveAndFlush(SupportConversation.builder()
				.conversationCode("SUP-ORD-" + suffix)
				.customer(customer1)
				.contextType(SupportContextType.ORDER)
				.order(order)
				.activeContextKey(SupportConversation.buildActiveContextKey(SupportContextType.ORDER, order.getId(), null, null))
				.issueCategory(SupportIssueCategory.ORDER_PAYMENT)
				.status(SupportConversationStatus.WAITING_CUSTOMER)
				.adminUnreadCount(3)
				.customerUnreadCount(4)
				.lastMessageAt(t3)
				.createdAt(t3)
				.updatedAt(t3)
				.build());

		Page<SupportConversation> all = supportConversationRepository.searchAdminInbox(null, null, null, PageRequest.of(0, 10));
		assertThat(all.getContent()).extracting(SupportConversation::getId)
				.containsExactly(orderConv.getId(), batchConv.getId(), generalConv.getId());

		assertThat(supportConversationRepository.searchAdminInbox(
				SupportConversationStatus.WAITING_CUSTOMER, null, "", PageRequest.of(0, 10)).getContent())
				.extracting(SupportConversation::getId)
				.containsExactly(orderConv.getId());

		assertThat(supportConversationRepository.searchAdminInbox(
				null, SupportIssueCategory.TRACE_QR, null, PageRequest.of(0, 10)).getContent())
				.extracting(SupportConversation::getId)
				.containsExactly(batchConv.getId());

		assertThat(supportConversationRepository.searchAdminInbox(
				null, null, generalConv.getConversationCode().toLowerCase(), PageRequest.of(0, 10)).getContent())
				.extracting(SupportConversation::getId)
				.containsExactly(generalConv.getId());

		assertThat(supportConversationRepository.searchAdminInbox(
				null, null, "quốc bảo", PageRequest.of(0, 10)).getContent())
				.extracting(SupportConversation::getId)
				.containsExactly(batchConv.getId());

		assertThat(supportConversationRepository.searchAdminInbox(
				null, null, order.getOrderCode().toLowerCase(), PageRequest.of(0, 10)).getContent())
				.extracting(SupportConversation::getId)
				.containsExactly(orderConv.getId());

		assertThat(supportConversationRepository.searchAdminInbox(
				null, null, batch.getBatchCode().toLowerCase(), PageRequest.of(0, 10)).getContent())
				.extracting(SupportConversation::getId)
				.containsExactly(batchConv.getId());

		assertThat(supportConversationRepository.findByCustomerIdOrderByLastMessageAtDescIdDesc(
				customer1.getId(), PageRequest.of(0, 10)).getContent())
				.extracting(SupportConversation::getId)
				.containsExactly(orderConv.getId(), generalConv.getId());

		assertThat(supportConversationRepository.sumAdminUnreadCount()).isEqualTo(5L);
		assertThat(supportConversationRepository.sumCustomerUnreadCountByCustomerId(customer1.getId())).isEqualTo(5L);
		assertThat(supportConversationRepository.sumCustomerUnreadCountByCustomerId(customer2.getId())).isEqualTo(5L);
	}

	@Test
	void openConversationValidatesOrderOwnershipAndReusesActiveContext() throws Exception {
		long auditCountBefore = auditLogRepository.count();

		// 1. ORDER owned by customer1 opened by customer2 -> 403 + AuditLog WARNING
		assertThatThrownBy(() -> supportChatService.openOrReuseConversation(
				customer2.getId(),
				new SupportDtos.OpenConversationRequest(SupportContextType.ORDER, order.getId(), null, null, null, null, null)))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> {
					BusinessException be = (BusinessException) ex;
					assertThat(be.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
				});

		assertThat(auditLogRepository.count()).isGreaterThan(auditCountBefore);
		assertThat(auditLogRepository.findByModuleOrderByCreatedAtDesc("SUPPORT"))
				.anySatisfy(log -> {
					assertThat(log.getAction()).isEqualTo("ORDER_CONTEXT_IDOR_DENIED");
					assertThat(log.getSeverity()).isEqualTo(AuditSeverity.WARNING);
					assertThat(log.getActorUserId()).isEqualTo(customer2.getId());
				});

		// 2. PRODUCT INACTIVE -> 404
		Product inactiveProduct = productRepository.save(Product.builder()
				.category(category)
				.name("Sản phẩm ngừng bán " + suffix)
				.slug("ngung-ban-" + suffix)
				.deliveryGroup(DeliveryGroup.STANDARD)
				.status(ProductStatus.INACTIVE)
				.featured(false)
				.createdAt(now)
				.updatedAt(now)
				.build());
		extraProducts.add(inactiveProduct);

		assertThatThrownBy(() -> supportChatService.openOrReuseConversation(
				customer1.getId(),
				new SupportDtos.OpenConversationRequest(SupportContextType.PRODUCT, null, null, inactiveProduct.getId(), null, null, null)))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> {
					BusinessException be = (BusinessException) ex;
					assertThat(be.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
				});

		// 3. BATCH RECALLED or EXPIRED succeeds
		ProductBatch recalledBatch = productBatchRepository.save(ProductBatch.builder()
				.batchCode("BATCH-REC-" + suffix)
				.qrToken("QR-REC-" + suffix)
				.farm(farm)
				.sku(sku)
				.harvestDate(LocalDate.now(clock).minusDays(10))
				.expiryDate(LocalDate.now(clock).minusDays(1))
				.receivedQty(20)
				.onHandQty(20)
				.status(BatchStatus.RECALLED)
				.createdAt(now)
				.updatedAt(now)
				.build());
		extraBatches.add(recalledBatch);

		ProductBatch expiredBatch = productBatchRepository.save(ProductBatch.builder()
				.batchCode("BATCH-EXP-" + suffix)
				.qrToken("QR-EXP-" + suffix)
				.farm(farm)
				.sku(sku)
				.harvestDate(LocalDate.now(clock).minusDays(10))
				.expiryDate(LocalDate.now(clock).minusDays(2))
				.receivedQty(20)
				.onHandQty(20)
				.status(BatchStatus.EXPIRED)
				.createdAt(now)
				.updatedAt(now)
				.build());
		extraBatches.add(expiredBatch);

		SupportDtos.OpenConversationResult recalledOpen = supportChatService.openOrReuseConversation(
				customer1.getId(),
				new SupportDtos.OpenConversationRequest(SupportContextType.BATCH, null, null, null, recalledBatch.getId(), null, null));
		assertThat(recalledOpen.reused()).isFalse();
		assertThat(recalledOpen.conversation().batchCode()).isEqualTo(recalledBatch.getBatchCode());
		assertThat(recalledOpen.conversation().issueCategory()).isEqualTo(SupportIssueCategory.TRACE_QR);
		assertThat(recalledOpen.conversation().lastMessageAt()).isNotNull();

		SupportDtos.OpenConversationResult expiredOpen = supportChatService.openOrReuseConversation(
				customer1.getId(),
				new SupportDtos.OpenConversationRequest(SupportContextType.BATCH, null, null, null, null, expiredBatch.getQrToken(), null));
		assertThat(expiredOpen.reused()).isFalse();
		assertThat(expiredOpen.conversation().batchCode()).isEqualTo(expiredBatch.getBatchCode());

		// 4. ORDER open and reuse returns reused = true with same id
		SupportDtos.OpenConversationResult firstOrderOpen = supportChatService.openOrReuseConversation(
				customer1.getId(),
				new SupportDtos.OpenConversationRequest(SupportContextType.ORDER, order.getId(), null, null, null, null, null));
		assertThat(firstOrderOpen.reused()).isFalse();
		assertThat(firstOrderOpen.conversation().orderCode()).isEqualTo(order.getOrderCode());
		assertThat(firstOrderOpen.conversation().issueCategory()).isEqualTo(SupportIssueCategory.ORDER_PAYMENT);
		assertThat(firstOrderOpen.customerEmail()).isEqualTo(customer1.getEmail());

		SupportDtos.OpenConversationResult secondOrderOpen = supportChatService.openOrReuseConversation(
				customer1.getId(),
				new SupportDtos.OpenConversationRequest(SupportContextType.ORDER, null, order.getOrderCode(), null, null, null, null));
		assertThat(secondOrderOpen.reused()).isTrue();
		assertThat(secondOrderOpen.conversation().id()).isEqualTo(firstOrderOpen.conversation().id());

		// Whitespace-only query normalized to null returns all conversations
		SupportDtos.AdminInboxPageResponse inbox = supportChatService.getAdminConversations(null, null, "   ", 0, 10);
		assertThat(inbox.items()).extracting(SupportDtos.ConversationSummaryDto::id)
				.contains(firstOrderOpen.conversation().id(), recalledOpen.conversation().id(), expiredOpen.conversation().id());

		// 5. Two concurrent threads opening the same context converge onto 1 DB row
		CountDownLatch ready = new CountDownLatch(2);
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			SupportDtos.OpenConversationRequest batchReq = new SupportDtos.OpenConversationRequest(
					SupportContextType.BATCH, null, null, null, batch.getId(), null, null);
			Future<SupportDtos.OpenConversationResult> f1 = executor.submit(() -> {
				ready.countDown();
				start.await(5, TimeUnit.SECONDS);
				return supportChatService.openOrReuseConversation(customer2.getId(), batchReq);
			});
			Future<SupportDtos.OpenConversationResult> f2 = executor.submit(() -> {
				ready.countDown();
				start.await(5, TimeUnit.SECONDS);
				return supportChatService.openOrReuseConversation(customer2.getId(), batchReq);
			});
			assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
			start.countDown();

			SupportDtos.OpenConversationResult r1 = f1.get(10, TimeUnit.SECONDS);
			SupportDtos.OpenConversationResult r2 = f2.get(10, TimeUnit.SECONDS);
			assertThat(r1.conversation().id()).isEqualTo(r2.conversation().id());
		} finally {
			executor.shutdownNow();
		}
		assertThat(supportConversationRepository.findByCustomerIdOrderByLastMessageAtDescIdDesc(customer2.getId(), PageRequest.of(0, 10)).getTotalElements())
				.isEqualTo(1L);
	}

	@Test
	void sendMessageEnforcesAttachmentOwnershipOfflineNoticeAndStatusRules() {
		// Verify presence state transitions & payload contains no emails
		assertThat(supportPresenceService.isAdminOnline()).isFalse();
		assertThat(supportPresenceService.registerAdminSession("presence-s1")).isTrue();
		assertThat(supportPresenceService.registerAdminSession("presence-s1")).isFalse();
		assertThat(supportPresenceService.registerAdminSession("presence-s2")).isFalse();
		assertThat(supportPresenceService.unregisterSession("presence-s2")).isFalse();
		assertThat(supportPresenceService.isAdminOnline()).isTrue();
		assertThat(supportPresenceService.currentPresence()).isEqualTo(new SupportDtos.PresencePayload(true, "07:00–21:00"));
		assertThat(supportPresenceService.unregisterSession("presence-s1")).isTrue();
		assertThat(supportPresenceService.isAdminOnline()).isFalse();

		SupportDtos.OpenConversationResult convOpen = supportChatService.openOrReuseConversation(
				customer1.getId(),
				new SupportDtos.OpenConversationRequest(SupportContextType.ORDER, order.getId(), null, null, null, null, null));
		Long convId = convOpen.conversation().id();

		SupportDtos.OpenConversationResult otherConvOpen = supportChatService.openOrReuseConversation(
				customer2.getId(),
				new SupportDtos.OpenConversationRequest(SupportContextType.GENERAL, null, null, null, null, null, null));
		Long otherConvId = otherConvOpen.conversation().id();

		// Valid upload + send TEXT_IMAGE while offline -> exactly ONE SYSTEM_NOTICE
		MockMultipartFile validPng = new MockMultipartFile("file", "xoai-dap.png", "image/png", VALID_PNG_BYTES);
		SupportDtos.AttachmentResponse attachment = supportChatService.uploadAttachment(
				customer1.getId(), Role.ROLE_USER, convId, validPng);
		uploadedUrls.add(attachment.attachmentUrl());
		assertThat(attachment.attachmentUrl()).startsWith("/uploads/support/");

		SupportDtos.MessageDispatchResult m1 = supportChatService.sendMessage(
				customer1.getId(), Role.ROLE_USER,
				new SupportDtos.SendMessageCommand(convId, "Hàng bị dập ở đáy hộp", attachment.attachmentUrl(), "xoai-dap.png", "cid-m1"));
		assertThat(m1.duplicate()).isFalse();
		assertThat(m1.message().messageType()).isEqualTo(SupportMessageType.TEXT_IMAGE);
		assertThat(m1.conversation().adminUnreadCount()).isEqualTo(1);
		assertThat(m1.adminTotalUnread()).isEqualTo(1L);
		assertThat(m1.customerEmail()).isEqualTo(customer1.getEmail());
		assertThat(m1.systemNotice()).isNotNull();
		assertThat(m1.systemNotice().senderRole()).isEqualTo(SupportSenderRole.SYSTEM);
		assertThat(m1.systemNotice().messageType()).isEqualTo(SupportMessageType.SYSTEM_NOTICE);
		assertThat(m1.systemNotice().content()).contains("07:00–21:00");

		// Second consecutive customer message while offline -> NO second SYSTEM_NOTICE
		SupportDtos.MessageDispatchResult m2 = supportChatService.sendMessage(
				customer1.getId(), Role.ROLE_USER,
				new SupportDtos.SendMessageCommand(convId, "Shop kiểm tra giúp mình nhé", null, null, "cid-m2"));
		assertThat(m2.systemNotice()).isNull();
		assertThat(m2.conversation().adminUnreadCount()).isEqualTo(2);

		// Invalid attachment URLs (XSS, external URL, cross-conversation upload)
		MockMultipartFile otherPng = new MockMultipartFile("file", "other.png", "image/png", VALID_PNG_BYTES);
		SupportDtos.AttachmentResponse otherAttachment = supportChatService.uploadAttachment(
				customer2.getId(), Role.ROLE_USER, otherConvId, otherPng);
		uploadedUrls.add(otherAttachment.attachmentUrl());

		for (String badUrl : List.of("javascript:alert(1)", "https://evil.com/x.png", otherAttachment.attachmentUrl())) {
			assertThatThrownBy(() -> supportChatService.sendMessage(
					customer1.getId(), Role.ROLE_USER,
					new SupportDtos.SendMessageCommand(convId, "Test", badUrl, "bad.png", null)))
					.isInstanceOf(BusinessException.class)
					.satisfies(ex -> {
						BusinessException be = (BusinessException) ex;
						assertThat(be.getCode()).isEqualTo("INVALID_ATTACHMENT");
						assertThat(be.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
					});
		}

		// Idempotent resend with same clientMessageId
		SupportDtos.MessageDispatchResult m1Retry = supportChatService.sendMessage(
				customer1.getId(), Role.ROLE_USER,
				new SupportDtos.SendMessageCommand(convId, "Hàng bị dập ở đáy hộp", attachment.attachmentUrl(), "xoai-dap.png", "cid-m1"));
		assertThat(m1Retry.duplicate()).isTrue();
		assertThat(m1Retry.message().id()).isEqualTo(m1.message().id());
		assertThat(m1Retry.conversation().adminUnreadCount()).isEqualTo(2);

		// Admin reply keeps OPEN status, resets offlineNoticeSent = false, increments customerUnreadCount, sets responder name
		SupportDtos.MessageDispatchResult adminReply = supportChatService.sendMessage(
				admin.getId(), Role.ROLE_ADMIN,
				new SupportDtos.SendMessageCommand(convId, "AgriTrace đã nhận thông tin, đang kiểm tra lô hàng ạ.", null, null, "cid-a1"));
		assertThat(adminReply.conversation().status()).isEqualTo(SupportConversationStatus.OPEN);
		assertThat(adminReply.conversation().offlineNoticeSent()).isFalse();
		assertThat(adminReply.conversation().customerUnreadCount()).isEqualTo(1);
		assertThat(adminReply.customerTotalUnread()).isEqualTo(1L);
		assertThat(adminReply.conversation().lastAdminResponderName()).isEqualTo(admin.getFullName());

		// Admin changes category
		SupportDtos.ConversationUpdatedResult catUpdate = supportChatService.updateIssueCategory(
				admin.getId(), admin.getEmail(), convId, SupportIssueCategory.QUALITY_DAMAGE);
		assertThat(catUpdate.conversation().issueCategory()).isEqualTo(SupportIssueCategory.QUALITY_DAMAGE);
		assertThat(catUpdate.customerEmail()).isEqualTo(customer1.getEmail());

		// Admin sets WAITING_CUSTOMER; customer reply auto-transitions back to OPEN
		SupportDtos.ConversationUpdatedResult waitingUpdate = supportChatService.updateStatus(
				admin.getId(), admin.getEmail(), convId, SupportConversationStatus.WAITING_CUSTOMER);
		assertThat(waitingUpdate.conversation().status()).isEqualTo(SupportConversationStatus.WAITING_CUSTOMER);

		SupportDtos.MessageDispatchResult customerReply = supportChatService.sendMessage(
				customer1.getId(), Role.ROLE_USER,
				new SupportDtos.SendMessageCommand(convId, "Mình gửi thêm thông tin lô", null, null, "cid-m3"));
		assertThat(customerReply.conversation().status()).isEqualTo(SupportConversationStatus.OPEN);
		assertThat(customerReply.systemNotice()).isNotNull();

		// Admin resolves -> activeContextKey = null; sendMessage throws CONVERSATION_RESOLVED
		supportChatService.updateStatus(admin.getId(), admin.getEmail(), convId, SupportConversationStatus.RESOLVED);
		SupportConversation resolvedEntity = supportConversationRepository.findById(convId).orElseThrow();
		assertThat(resolvedEntity.getActiveContextKey()).isNull();
		assertThat(resolvedEntity.getResolvedAt()).isNotNull();

		assertThatThrownBy(() -> supportChatService.sendMessage(
				customer1.getId(), Role.ROLE_USER,
				new SupportDtos.SendMessageCommand(convId, "Nhắn tiếp", null, null, null)))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> {
					BusinessException be = (BusinessException) ex;
					assertThat(be.getCode()).isEqualTo("CONVERSATION_RESOLVED");
				});

		// Opening same context creates a NEW conversation; reopening old RESOLVED case throws 409 CONFLICT
		SupportDtos.OpenConversationResult newCase = supportChatService.openOrReuseConversation(
				customer1.getId(),
				new SupportDtos.OpenConversationRequest(SupportContextType.ORDER, order.getId(), null, null, null, null, null));
		assertThat(newCase.reused()).isFalse();
		assertThat(newCase.conversation().id()).isNotEqualTo(convId);

		assertThatThrownBy(() -> supportChatService.updateStatus(
				admin.getId(), admin.getEmail(), convId, SupportConversationStatus.OPEN))
				.isInstanceOf(BusinessException.class)
				.satisfies(ex -> {
					BusinessException be = (BusinessException) ex;
					assertThat(be.getStatus()).isEqualTo(HttpStatus.CONFLICT);
				});
	}

	@Test
	void markReadIsMonotonicAndRecountsUnreadAccurately() {
		SupportDtos.OpenConversationResult convOpen = supportChatService.openOrReuseConversation(
				customer1.getId(),
				new SupportDtos.OpenConversationRequest(SupportContextType.GENERAL, null, null, null, null, null, null));
		Long convId = convOpen.conversation().id();

		SupportDtos.MessageDispatchResult m1 = supportChatService.sendMessage(
				customer1.getId(), Role.ROLE_USER,
				new SupportDtos.SendMessageCommand(convId, "Tin 1", null, null, "mr-1"));
		SupportDtos.MessageDispatchResult m2 = supportChatService.sendMessage(
				customer1.getId(), Role.ROLE_USER,
				new SupportDtos.SendMessageCommand(convId, "Tin 2", null, null, "mr-2"));
		SupportDtos.MessageDispatchResult m3 = supportChatService.sendMessage(
				customer1.getId(), Role.ROLE_USER,
				new SupportDtos.SendMessageCommand(convId, "Tin 3", null, null, "mr-3"));

		// Mark read up to m2 -> unread count equals 1 (m3)
		SupportDtos.ReadSyncResult readM2 = supportChatService.markRead(
				admin.getId(), Role.ROLE_ADMIN, convId, m2.message().id());
		assertThat(readM2.lastReadMessageId()).isEqualTo(m2.message().id());
		assertThat(readM2.adminUnreadCount()).isEqualTo(1);
		assertThat(readM2.adminTotalUnread()).isEqualTo(1L);
		assertThat(readM2.customerEmail()).isEqualTo(customer1.getEmail());

		// Stale markRead(m1) must NOT rewind lastReadMessageId or zero out unread count
		SupportDtos.ReadSyncResult staleReadM1 = supportChatService.markRead(
				admin.getId(), Role.ROLE_ADMIN, convId, m1.message().id());
		assertThat(staleReadM1.lastReadMessageId()).isEqualTo(m2.message().id());
		assertThat(staleReadM1.adminUnreadCount()).isEqualTo(1);
		assertThat(staleReadM1.adminTotalUnread()).isEqualTo(1L);

		// Keyset catch-up check (afterId = m1.id returns SYSTEM_NOTICE + newer messages in ASC order)
		assertThat(m1.systemNotice()).isNotNull();
		SupportDtos.MessagePageResponse afterM1 = supportChatService.getMessages(
				admin.getId(), Role.ROLE_ADMIN, convId, null, m1.message().id(), 50);
		assertThat(afterM1.messages()).extracting(SupportDtos.MessageDto::id)
				.containsExactly(m1.systemNotice().id(), m2.message().id(), m3.message().id());
		assertThat(afterM1.hasMore()).isFalse();

		// Keyset beforeId + hasMore check
		SupportDtos.MessagePageResponse beforeM3 = supportChatService.getMessages(
				admin.getId(), Role.ROLE_ADMIN, convId, m3.message().id(), null, 2);
		assertThat(beforeM3.messages()).extracting(SupportDtos.MessageDto::id)
				.containsExactly(m1.systemNotice().id(), m2.message().id());
		assertThat(beforeM3.hasMore()).isTrue();

		// Forged/unbounded lastReadMessageId (Long.MAX_VALUE) must clamp to conv.lastMessageId
		SupportDtos.ReadSyncResult clampedRead = supportChatService.markRead(
				admin.getId(), Role.ROLE_ADMIN, convId, Long.MAX_VALUE);
		assertThat(clampedRead.lastReadMessageId()).isEqualTo(m3.message().id());
		assertThat(clampedRead.adminUnreadCount()).isEqualTo(0);

		// A subsequent message arriving after the clamped markRead must increment unread count to 1
		SupportDtos.MessageDispatchResult m4 = supportChatService.sendMessage(
				customer1.getId(), Role.ROLE_USER,
				new SupportDtos.SendMessageCommand(convId, "Tin 4", null, null, "mr-4"));
		assertThat(m4.conversation().adminUnreadCount()).isEqualTo(1);
		assertThat(m4.adminTotalUnread()).isEqualTo(1L);

		// Re-running markRead(m3) after m4 keeps unread count at 1; empty conversation ignores forged cursor
		SupportDtos.ReadSyncResult readAtM3AfterM4 = supportChatService.markRead(
				admin.getId(), Role.ROLE_ADMIN, convId, m3.message().id());
		assertThat(readAtM3AfterM4.lastReadMessageId()).isEqualTo(m3.message().id());
		assertThat(readAtM3AfterM4.adminUnreadCount()).isEqualTo(1);

		SupportDtos.OpenConversationResult emptyConv = supportChatService.openOrReuseConversation(
				customer2.getId(),
				new SupportDtos.OpenConversationRequest(SupportContextType.GENERAL, null, null, null, null, null, null));
		SupportDtos.ReadSyncResult emptyRead = supportChatService.markRead(
				admin.getId(), Role.ROLE_ADMIN, emptyConv.conversation().id(), Long.MAX_VALUE);
		assertThat(emptyRead.lastReadMessageId()).isNull();
		assertThat(emptyRead.adminUnreadCount()).isEqualTo(0);
	}

	@Test
	void adminConversationDetailLoadsOrderFefoBatchStatusesAndCannedReplies() {
		OrderItem item = OrderItem.builder()
				.sku(sku)
				.saleType(SaleType.REGULAR)
				.lineKey("LINE-" + suffix)
				.productNameSnapshot(product.getName())
				.skuCodeSnapshot(sku.getSkuCode())
				.variantNameSnapshot(sku.getVariantName())
				.unitSnapshot(sku.getUnit())
				.deliveryGroupSnapshot(product.getDeliveryGroup())
				.weightGramsSnapshot(sku.getWeightGrams())
				.quantity(1)
				.unitPriceVnd(85000)
				.lineTotalVnd(85000)
				.build();
		item.addAllocation(OrderBatchAllocation.builder()
				.batch(batch)
				.batchCodeSnapshot(batch.getBatchCode())
				.expiryDateSnapshot(batch.getExpiryDate())
				.allocatedQty(1)
				.status(AllocationStatus.RESERVED)
				.createdAt(now)
				.updatedAt(now)
				.build());
		order.addItem(item);
		order = orderRepository.saveAndFlush(order);

		SupportDtos.OpenConversationResult orderConv = supportChatService.openOrReuseConversation(
				customer1.getId(),
				new SupportDtos.OpenConversationRequest(SupportContextType.ORDER, order.getId(), null, null, null, null, null));

		SupportDtos.AdminConversationDetailResponse detail = supportChatService.getAdminConversationDetail(orderConv.conversation().id());
		assertThat(detail.orderContext()).isNotNull();
		assertThat(detail.orderContext().orderStatus()).isEqualTo(OrderStatus.PENDING);
		assertThat(detail.orderContext().paymentStatus()).isEqualTo(PaymentStatus.PENDING);
		assertThat(detail.orderContext().shipmentStatus()).isEqualTo(ShipmentStatus.NOT_CREATED);
		assertThat(detail.orderContext().adminOrderLink()).isEqualTo("/admin/don-hang/" + order.getId());
		assertThat(detail.orderContext().allocations()).hasSize(1);
		assertThat(detail.orderContext().allocations().get(0).batchCode()).isEqualTo(batch.getBatchCode());
		assertThat(detail.orderContext().allocations().get(0).liveBatchStatus()).isEqualTo(BatchStatus.SAFE);

		// Verify BATCH and PRODUCT detail contexts load cleanly with open-in-view=false
		SupportDtos.OpenConversationResult batchConv = supportChatService.openOrReuseConversation(
				customer1.getId(),
				new SupportDtos.OpenConversationRequest(SupportContextType.BATCH, null, null, null, batch.getId(), null, null));
		SupportDtos.AdminConversationDetailResponse batchDetail = supportChatService.getAdminConversationDetail(batchConv.conversation().id());
		assertThat(batchDetail.batchContext()).isNotNull();
		assertThat(batchDetail.batchContext().batchCode()).isEqualTo(batch.getBatchCode());
		assertThat(batchDetail.batchContext().liveBatchStatus()).isEqualTo(BatchStatus.SAFE);
		assertThat(batchDetail.batchContext().adminBatchLink()).isEqualTo("/admin/lo-hang?tab=batches&batchId=" + batch.getId());
		assertThat(batchDetail.batchContext().traceLink()).isEqualTo("/truy-xuat/" + batch.getQrToken());

		SupportDtos.OpenConversationResult productConv = supportChatService.openOrReuseConversation(
				customer1.getId(),
				new SupportDtos.OpenConversationRequest(SupportContextType.PRODUCT, null, null, product.getId(), null, null, null));
		SupportDtos.AdminConversationDetailResponse productDetail = supportChatService.getAdminConversationDetail(productConv.conversation().id());
		assertThat(productDetail.productContext()).isNotNull();
		assertThat(productDetail.productContext().productLink()).isEqualTo("/san-pham/" + product.getSlug());

		// Canned replies check (>= 6 Vietnamese templates)
		List<SupportDtos.CannedReplyDto> replies = supportChatService.getCannedReplies();
		assertThat(replies).hasSizeGreaterThanOrEqualTo(6);
		assertThat(replies).allSatisfy(r -> {
			assertThat(r.code()).isNotBlank();
			assertThat(r.title()).isNotBlank();
			assertThat(r.content()).isNotBlank();
		});
	}

	private void cleanSupportTables() {
		supportAttachmentRepository.deleteAll();
		supportMessageRepository.deleteAll();
		supportConversationRepository.deleteAll();
	}

	private User saveUser(String fullName, String email, Role role) {
		return userRepository.save(User.builder()
				.fullName(fullName)
				.email(email)
				.passwordHash("encoded-hash")
				.role(role)
				.locked(false)
				.sessionVersion(1)
				.createdAt(now)
				.updatedAt(now)
				.build());
	}

	private SupportMessage saveMessage(
			SupportConversation conv,
			User sender,
			SupportSenderRole role,
			SupportMessageType type,
			String content,
			String clientMessageId,
			LocalDateTime createdAt
	) {
		return supportMessageRepository.saveAndFlush(SupportMessage.builder()
				.conversation(conv)
				.senderUser(sender)
				.senderRole(role)
				.senderDisplayName(sender != null ? sender.getFullName() : "Hệ thống AgriTrace")
				.messageType(type)
				.content(content)
				.clientMessageId(clientMessageId)
				.createdAt(createdAt)
				.build());
	}
}
