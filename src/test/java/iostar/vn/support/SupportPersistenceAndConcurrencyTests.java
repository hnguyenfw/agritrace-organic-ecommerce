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
import iostar.vn.farm.Farm;
import iostar.vn.farm.FarmRepository;
import iostar.vn.inventory.BatchStatus;
import iostar.vn.inventory.ProductBatch;
import iostar.vn.inventory.ProductBatchRepository;
import iostar.vn.order.Order;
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
import org.springframework.test.context.ActiveProfiles;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
	private Clock clock;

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
		if (order != null && order.getId() != null) {
			orderRepository.deleteById(order.getId());
		}
		if (batch != null && batch.getId() != null) {
			productBatchRepository.deleteById(batch.getId());
		}
		if (sku != null && sku.getId() != null) {
			productSkuRepository.deleteById(sku.getId());
		}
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
						org.assertj.core.groups.Tuple.tuple(conv1.getId(), SupportConversationStatus.RESOLVED, null),
						org.assertj.core.groups.Tuple.tuple(conv2.getId(), SupportConversationStatus.RESOLVED, null)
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
