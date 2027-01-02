package iostar.vn.support;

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
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SupportApiAndWebMvcTests {

	private static final byte[] VALID_PNG_BYTES = new byte[] {
			(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
			0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52
	};

	private static final JsonMapper JSON = JsonMapper.builder().build();

	@Autowired
	private MockMvc mockMvc;

	@MockitoSpyBean
	private SimpMessagingTemplate messagingTemplate;

	@Autowired
	private SupportAttachmentRepository supportAttachmentRepository;

	@Autowired
	private SupportMessageRepository supportMessageRepository;

	@Autowired
	private SupportConversationRepository supportConversationRepository;

	@Autowired
	private SupportChatService supportChatService;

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

	private final List<String> uploadedUrls = new ArrayList<>();

	private LocalDateTime now;
	private String suffix;
	private User customer1;
	private User customer2;
	private User admin;
	private CustomUserDetails customer1Principal;
	private CustomUserDetails customer2Principal;
	private CustomUserDetails adminPrincipal;
	private Category category;
	private Product product;
	private ProductSku sku;
	private Farm farm;
	private ProductBatch batch;
	private Order order;

	@BeforeEach
	void setUp() {
		cleanSupportTables();
		clearInvocations(messagingTemplate);
		now = LocalDateTime.now(clock).withNano(0);
		suffix = UUID.randomUUID().toString().substring(0, 6);

		customer1 = saveUser("Nguyễn Minh Anh " + suffix, "minhanh-" + suffix + "@example.com", Role.ROLE_USER);
		customer2 = saveUser("Trần Quốc Bảo " + suffix, "quocbao-" + suffix + "@example.com", Role.ROLE_USER);
		admin = saveUser("CSKH AgriTrace " + suffix, "cskh-" + suffix + "@agritrace.vn", Role.ROLE_ADMIN);
		customer1Principal = CustomUserDetails.from(customer1);
		customer2Principal = CustomUserDetails.from(customer2);
		adminPrincipal = CustomUserDetails.from(admin);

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
				.batchCode("BATCH-DT-" + suffix)
				.qrToken("QR-DT-" + suffix)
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

		order = Order.builder()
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
				.build();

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
	}

	@AfterEach
	void tearDown() {
		cleanSupportTables();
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
	void customerCanBootstrapOpenContextualConversationsUploadValidImageAndPaginateMessages() throws Exception {
		// Anonymous request rejected with 401
		mockMvc.perform(get("/api/support/bootstrap"))
				.andExpect(status().isUnauthorized());

		// Bootstrap succeeds for authenticated customer
		mockMvc.perform(get("/api/support/bootstrap").with(user(customer1Principal)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.totalUnread").value(0))
				.andExpect(jsonPath("$.data.supportHours").value(SupportPresenceService.SUPPORT_HOURS))
				.andExpect(jsonPath("$.data.conversations").isArray());

		String openOrderJson = """
				{"contextType":"ORDER","orderId":%d}
				""".formatted(order.getId());

		// CSRF enforced on state-changing endpoint
		mockMvc.perform(post("/api/support/conversations")
						.with(user(customer1Principal))
						.contentType(MediaType.APPLICATION_JSON)
						.content(openOrderJson))
				.andExpect(status().isForbidden());

		// Open ORDER owned by customer1 -> 200 ApiResponse with orderCode & CONVERSATION_CREATED broadcast
		MvcResult openRes = mockMvc.perform(post("/api/support/conversations")
						.with(user(customer1Principal))
						.with(csrf())
						.contentType(MediaType.APPLICATION_JSON)
						.content(openOrderJson))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.orderCode").value(order.getOrderCode()))
				.andExpect(jsonPath("$.data.contextType").value("ORDER"))
				.andReturn();

		JsonNode openBody = JSON.readTree(openRes.getResponse().getContentAsString(StandardCharsets.UTF_8));
		long convId = openBody.path("data").path("id").asLong();
		assertThat(convId).isPositive();

		ArgumentCaptor<SupportDtos.AdminStompEvent> createdCaptor = ArgumentCaptor.forClass(SupportDtos.AdminStompEvent.class);
		verify(messagingTemplate, times(1)).convertAndSend(eq("/topic/admin/support"), createdCaptor.capture());
		assertThat(createdCaptor.getValue().eventType()).isEqualTo("CONVERSATION_CREATED");
		assertThat(createdCaptor.getValue().conversation().id()).isEqualTo(convId);

		// Reusing the same active ORDER context does NOT broadcast CONVERSATION_CREATED again
		clearInvocations(messagingTemplate);
		mockMvc.perform(post("/api/support/conversations")
						.with(user(customer1Principal))
						.with(csrf())
						.contentType(MediaType.APPLICATION_JSON)
						.content(openOrderJson))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.id").value(convId));
		verify(messagingTemplate, never()).convertAndSend(eq("/topic/admin/support"), any(Object.class));

		// Open ORDER owned by other user -> 403 FORBIDDEN
		mockMvc.perform(post("/api/support/conversations")
						.with(user(customer2Principal))
						.with(csrf())
						.contentType(MediaType.APPLICATION_JSON)
						.content(openOrderJson))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		// List customer conversations
		mockMvc.perform(get("/api/support/conversations").with(user(customer1Principal)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.items[0].id").value(convId));

		// Upload valid PNG magic bytes -> 200 with attachmentUrl starting with /uploads/support/
		MockMultipartFile validPng = new MockMultipartFile("file", "valid.png", "image/png", VALID_PNG_BYTES);
		MvcResult uploadRes = mockMvc.perform(multipart("/api/support/conversations/{id}/attachments", convId)
						.file(validPng)
						.with(user(customer1Principal))
						.with(csrf()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.attachmentUrl").value(org.hamcrest.Matchers.startsWith("/uploads/support/")))
				.andReturn();
		String uploadedUrl = JSON.readTree(uploadRes.getResponse().getContentAsString(StandardCharsets.UTF_8))
				.path("data").path("attachmentUrl").asText();
		uploadedUrls.add(uploadedUrl);

		// Upload fake .png text bytes -> 400 INVALID_FILE_CONTENT
		MockMultipartFile fakePng = new MockMultipartFile(
				"file", "fake.png", "image/png", "not a real png image".getBytes(StandardCharsets.UTF_8));
		mockMvc.perform(multipart("/api/support/conversations/{id}/attachments", convId)
						.file(fakePng)
						.with(user(customer1Principal))
						.with(csrf()))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("INVALID_FILE_CONTENT"));

		// Seed two messages and verify afterId pagination returns only newer messages
		SupportDtos.MessageDispatchResult m1 = supportChatService.sendMessage(
				customer1.getId(), Role.ROLE_USER,
				new SupportDtos.SendMessageCommand(convId, "Tin nhắn 1", null, null, "api-m1"));
		SupportDtos.MessageDispatchResult m2 = supportChatService.sendMessage(
				customer1.getId(), Role.ROLE_USER,
				new SupportDtos.SendMessageCommand(convId, "Tin nhắn 2", null, null, "api-m2"));
		long afterAnchorId = m1.systemNotice() != null ? m1.systemNotice().id() : m1.message().id();

		mockMvc.perform(get("/api/support/conversations/{id}/messages", convId)
						.param("afterId", String.valueOf(afterAnchorId))
						.with(user(customer1Principal)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.messages.length()").value(1))
				.andExpect(jsonPath("$.data.messages[0].id").value(m2.message().id()))
				.andExpect(jsonPath("$.data.messages[0].content").value("Tin nhắn 2"));

		// Other ROLE_USER gets 403 FORBIDDEN on messages
		mockMvc.perform(get("/api/support/conversations/{id}/messages", convId)
						.with(user(customer2Principal)))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		// ROLE_ADMIN calling customer endpoints on another user's conversation is treated as ROLE_USER -> 403
		mockMvc.perform(get("/api/support/conversations/{id}/messages", convId)
						.with(user(adminPrincipal)))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		mockMvc.perform(multipart("/api/support/conversations/{id}/attachments", convId)
						.file(validPng)
						.with(user(adminPrincipal))
						.with(csrf()))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	@Test
	void adminEndpointsRequireAdminRoleAndReturnFefoContextStatusCategoryAndCannedReplies() throws Exception {
		SupportDtos.OpenConversationResult opened = supportChatService.openOrReuseConversation(
				customer1.getId(),
				new SupportDtos.OpenConversationRequest(SupportContextType.ORDER, order.getId(), null, null, null, null, null));
		long convId = opened.conversation().id();
		supportChatService.sendMessage(
				customer1.getId(), Role.ROLE_USER,
				new SupportDtos.SendMessageCommand(convId, "Cho em hỏi hạn sử dụng lô hàng", null, null, "adm-m1"));
		clearInvocations(messagingTemplate);

		// ROLE_USER forbidden on admin MVC and REST endpoints
		mockMvc.perform(get("/admin/ho-tro").with(user(customer1Principal)))
				.andExpect(status().isForbidden());

		mockMvc.perform(get("/api/admin/support/conversations").with(user(customer1Principal)))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		// ROLE_ADMIN can access /admin/ho-tro (200 HTML view)
		mockMvc.perform(get("/admin/ho-tro").with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andExpect(view().name("admin/support"));

		// ROLE_ADMIN inbox list includes totalUnread
		mockMvc.perform(get("/api/admin/support/conversations")
						.param("status", "OPEN")
						.param("q", order.getOrderCode())
						.with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.totalUnread").value(1))
				.andExpect(jsonPath("$.data.items.length()").value(1))
				.andExpect(jsonPath("$.data.items[0].id").value(convId));

		// ROLE_ADMIN conversation detail returns FEFO orderContext.allocations
		mockMvc.perform(get("/api/admin/support/conversations/{id}", convId)
						.with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.orderContext.orderCode").value(order.getOrderCode()))
				.andExpect(jsonPath("$.data.orderContext.allocations.length()").value(1))
				.andExpect(jsonPath("$.data.orderContext.allocations[0].batchCode").value(batch.getBatchCode()));

		// ROLE_ADMIN messages endpoint
		mockMvc.perform(get("/api/admin/support/conversations/{id}/messages", convId)
						.with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.messages[0].content").value("Cho em hỏi hạn sử dụng lô hàng"));

		// PATCH status WAITING_CUSTOMER -> 200 and broadcasts to both admin topic and customer queue
		mockMvc.perform(patch("/api/admin/support/conversations/{id}/status", convId)
						.with(user(adminPrincipal))
						.with(csrf())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"status":"WAITING_CUSTOMER"}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.status").value("WAITING_CUSTOMER"));

		ArgumentCaptor<SupportDtos.AdminStompEvent> adminEvt = ArgumentCaptor.forClass(SupportDtos.AdminStompEvent.class);
		ArgumentCaptor<SupportDtos.CustomerStompEvent> custEvt = ArgumentCaptor.forClass(SupportDtos.CustomerStompEvent.class);
		verify(messagingTemplate, times(1)).convertAndSend(eq("/topic/admin/support"), adminEvt.capture());
		verify(messagingTemplate, times(1)).convertAndSendToUser(eq(customer1.getEmail()), eq("/queue/support"), custEvt.capture());
		assertThat(adminEvt.getValue().eventType()).isEqualTo("CONVERSATION_UPDATED");
		assertThat(adminEvt.getValue().conversation().status()).isEqualTo(SupportConversationStatus.WAITING_CUSTOMER);
		assertThat(custEvt.getValue().eventType()).isEqualTo("CONVERSATION_UPDATED");
		assertThat(custEvt.getValue().conversation().status()).isEqualTo(SupportConversationStatus.WAITING_CUSTOMER);

		// PATCH status RESOLVED -> 200
		mockMvc.perform(patch("/api/admin/support/conversations/{id}/status", convId)
						.with(user(adminPrincipal))
						.with(csrf())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"status":"RESOLVED"}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("RESOLVED"));

		// Direct RESOLVED -> WAITING_CUSTOMER is disallowed -> 400 INVALID_STATUS_TRANSITION
		mockMvc.perform(patch("/api/admin/support/conversations/{id}/status", convId)
						.with(user(adminPrincipal))
						.with(csrf())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"status":"WAITING_CUSTOMER"}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"));

		// Reopen RESOLVED -> OPEN -> 200
		mockMvc.perform(patch("/api/admin/support/conversations/{id}/status", convId)
						.with(user(adminPrincipal))
						.with(csrf())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"status":"OPEN"}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("OPEN"));

		// PATCH category QUALITY_DAMAGE -> 200 and broadcasts to admin topic only
		clearInvocations(messagingTemplate);
		mockMvc.perform(patch("/api/admin/support/conversations/{id}/category", convId)
						.with(user(adminPrincipal))
						.with(csrf())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"issueCategory":"QUALITY_DAMAGE"}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.issueCategory").value("QUALITY_DAMAGE"));

		ArgumentCaptor<SupportDtos.AdminStompEvent> catEvt = ArgumentCaptor.forClass(SupportDtos.AdminStompEvent.class);
		verify(messagingTemplate, times(1)).convertAndSend(eq("/topic/admin/support"), catEvt.capture());
		verify(messagingTemplate, never()).convertAndSendToUser(eq(customer1.getEmail()), eq("/queue/support"), any(Object.class));
		assertThat(catEvt.getValue().eventType()).isEqualTo("CONVERSATION_UPDATED");
		assertThat(catEvt.getValue().conversation().issueCategory()).isEqualTo(SupportIssueCategory.QUALITY_DAMAGE);

		// Filter by primary issueCategory param and legacy category alias
		mockMvc.perform(get("/api/admin/support/conversations")
						.param("issueCategory", "QUALITY_DAMAGE")
						.with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.items[0].id").value(convId));

		mockMvc.perform(get("/api/admin/support/conversations")
						.param("category", "QUALITY_DAMAGE")
						.with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.items[0].id").value(convId));

		// GET canned replies -> 200 non-empty list
		mockMvc.perform(get("/api/admin/support/canned-replies").with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data").isNotEmpty());
	}

	@Test
	void globalModelAdvicePopulatesAdminSupportUnreadCountOnlyOnAdminRoutesAndNeverCreatesGuestSession() throws Exception {
		// Seed 2 conversations with total admin_unread_count = 3
		SupportDtos.OpenConversationResult c1 = supportChatService.openOrReuseConversation(
				customer1.getId(),
				new SupportDtos.OpenConversationRequest(SupportContextType.ORDER, order.getId(), null, null, null, null, null));
		supportChatService.sendMessage(customer1.getId(), Role.ROLE_USER,
				new SupportDtos.SendMessageCommand(c1.conversation().id(), "Msg 1", null, null, "g-1"));
		supportChatService.sendMessage(customer1.getId(), Role.ROLE_USER,
				new SupportDtos.SendMessageCommand(c1.conversation().id(), "Msg 2", null, null, "g-2"));

		SupportDtos.OpenConversationResult c2 = supportChatService.openOrReuseConversation(
				customer2.getId(),
				new SupportDtos.OpenConversationRequest(SupportContextType.GENERAL, null, null, null, null, null, null));
		supportChatService.sendMessage(customer2.getId(), Role.ROLE_USER,
				new SupportDtos.SendMessageCommand(c2.conversation().id(), "Msg 3", null, null, "g-3"));

		// Anonymous GET / -> session(false) is null, adminSupportUnreadCount == 0L
		MvcResult homeGuest = mockMvc.perform(get("/"))
				.andExpect(status().isOk())
				.andReturn();
		assertThat(homeGuest.getRequest().getSession(false)).isNull();
		assertThat(homeGuest.getModelAndView()).isNotNull();
		assertThat(homeGuest.getModelAndView().getModel()).containsEntry("adminSupportUnreadCount", 0L);

		// Anonymous GET /san-pham and /truy-xuat -> session(false) is null
		MvcResult productsGuest = mockMvc.perform(get("/san-pham"))
				.andExpect(status().isOk())
				.andReturn();
		assertThat(productsGuest.getRequest().getSession(false)).isNull();

		MvcResult traceGuest = mockMvc.perform(get("/truy-xuat"))
				.andExpect(status().isOk())
				.andReturn();
		assertThat(traceGuest.getRequest().getSession(false)).isNull();

		// ROLE_ADMIN GET / (non-admin route) -> adminSupportUnreadCount == 0L
		MvcResult adminOnHome = mockMvc.perform(get("/").with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andReturn();
		assertThat(adminOnHome.getModelAndView()).isNotNull();
		assertThat(adminOnHome.getModelAndView().getModel()).containsEntry("adminSupportUnreadCount", 0L);

		// ROLE_ADMIN GET /admin/dashboard -> adminSupportUnreadCount == 3L
		MvcResult adminDashboard = mockMvc.perform(get("/admin/dashboard").with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andReturn();
		assertThat(adminDashboard.getModelAndView()).isNotNull();
		assertThat(adminDashboard.getModelAndView().getModel()).containsEntry("adminSupportUnreadCount", 3L);

		// ROLE_ADMIN GET /admin/ho-tro -> adminSupportUnreadCount == 3L
		MvcResult adminSupport = mockMvc.perform(get("/admin/ho-tro").with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andReturn();
		assertThat(adminSupport.getModelAndView()).isNotNull();
		assertThat(adminSupport.getModelAndView().getModel()).containsEntry("adminSupportUnreadCount", 3L);
	}

	@Test
	void vendoredStompAndSupportScriptsServedNonEmpty() throws Exception {
		MvcResult stompRes = mockMvc.perform(get("/js/vendor/stomp.umd.min.js"))
				.andExpect(status().isOk())
				.andReturn();
		String stompJs = stompRes.getResponse().getContentAsString(StandardCharsets.UTF_8);
		assertThat(stompJs).isNotBlank().contains("StompJs");

		MvcResult widgetRes = mockMvc.perform(get("/js/support-widget.js"))
				.andExpect(status().isOk())
				.andReturn();
		assertThat(widgetRes.getResponse().getContentAsString(StandardCharsets.UTF_8)).isNotBlank();

		MvcResult adminRes = mockMvc.perform(get("/js/admin-support.js"))
				.andExpect(status().isOk())
				.andReturn();
		assertThat(adminRes.getResponse().getContentAsString(StandardCharsets.UTF_8)).isNotBlank();
	}

	@Test
	void guestStorefrontPagesHaveNoSessionNoStompScriptAndRenderLoginPrompt() throws Exception {
		MvcResult homeRes = mockMvc.perform(get("/"))
				.andExpect(status().isOk())
				.andReturn();
		assertThat(homeRes.getRequest().getSession(false)).isNull();
		String homeHtml = homeRes.getResponse().getContentAsString(StandardCharsets.UTF_8);
		assertThat(homeHtml)
				.contains("id=\"support-chat-fab\"")
				.contains("id=\"support-chat-panel\"")
				.contains("tabindex=\"-1\"")
				.contains("07:00–21:00")
				.contains("data-is-admin=\"false\"")
				.doesNotContain("/js/vendor/stomp.umd.min.js");
		int panelStart = homeHtml.indexOf("id=\"support-chat-panel\"");
		int panelEnd = homeHtml.indexOf(">", panelStart);
		assertThat(homeHtml.substring(panelStart, panelEnd)).contains("tabindex=\"-1\"");

		MvcResult pdpRes = mockMvc.perform(get("/san-pham/" + product.getSlug()))
				.andExpect(status().isOk())
				.andReturn();
		assertThat(pdpRes.getRequest().getSession(false)).isNull();
		String pdpHtml = pdpRes.getResponse().getContentAsString(StandardCharsets.UTF_8);
		assertThat(pdpHtml)
				.contains("id=\"support-chat-fab\"")
				.contains("07:00–21:00")
				.contains("data-support-context=\"PRODUCT\"")
				.contains("data-product-id=\"" + product.getId() + "\"")
				.doesNotContain("/js/vendor/stomp.umd.min.js");

		MvcResult traceRes = mockMvc.perform(get("/truy-xuat/" + batch.getQrToken()))
				.andExpect(status().isOk())
				.andReturn();
		assertThat(traceRes.getRequest().getSession(false)).isNull();
		String traceHtml = traceRes.getResponse().getContentAsString(StandardCharsets.UTF_8);
		assertThat(traceHtml)
				.contains("id=\"support-chat-fab\"")
				.contains("07:00–21:00")
				.contains("data-support-context=\"BATCH\"")
				.contains("data-batch-id=\"" + batch.getId() + "\"")
				.contains("data-qr-token=\"" + batch.getQrToken() + "\"")
				.doesNotContain("/js/vendor/stomp.umd.min.js");
	}

	@Test
	void authenticatedCustomerOrderDetailRendersOrderContextTriggerAndStompScript() throws Exception {
		MvcResult res = mockMvc.perform(get("/tai-khoan/don-hang/" + order.getOrderCode())
						.with(user(customer1Principal)))
				.andExpect(status().isOk())
				.andReturn();
		String html = res.getResponse().getContentAsString(StandardCharsets.UTF_8);
		assertThat(html)
				.contains("data-support-context=\"ORDER\"")
				.contains("data-order-code=\"" + order.getOrderCode() + "\"")
				.contains("data-order-id=\"" + order.getId() + "\"")
				.contains("/js/vendor/stomp.umd.min.js")
				.contains("/js/support-widget.js");

		// Admin browsing storefront gets redirect link to /admin/ho-tro and NO customer STOMP bundle
		MvcResult adminHomeRes = mockMvc.perform(get("/").with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andReturn();
		String adminHomeHtml = adminHomeRes.getResponse().getContentAsString(StandardCharsets.UTF_8);
		assertThat(adminHomeHtml)
				.contains("data-is-admin=\"true\"")
				.contains("href=\"/admin/ho-tro\"")
				.doesNotContain("/js/vendor/stomp.umd.min.js");
	}

	@Test
	void adminSupportPageAndSidebarRenderWithoutForbiddenDeadLinks() throws Exception {
		MvcResult res = mockMvc.perform(get("/admin/ho-tro").with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andReturn();
		String html = res.getResponse().getContentAsString(StandardCharsets.UTF_8);
		assertThat(html)
				.contains("id=\"admin-support-app\"")
				.contains("/js/vendor/stomp.umd.min.js")
				.contains("/js/admin-support.js")
				.contains("href=\"/admin/ho-tro\"")
				.contains("id=\"admin-sidebar-support-badge\"")
				.doesNotContain("/admin/khieu-nai");

		// Other admin pages link /admin/ho-tro in sidebar but MUST NOT load STOMP/support WS scripts
		MvcResult dashRes = mockMvc.perform(get("/admin/dashboard").with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andReturn();
		String dashHtml = dashRes.getResponse().getContentAsString(StandardCharsets.UTF_8);
		assertThat(dashHtml)
				.contains("href=\"/admin/ho-tro\"")
				.contains("id=\"admin-sidebar-support-badge\"")
				.doesNotContain("/js/vendor/stomp.umd.min.js")
				.doesNotContain("/js/admin-support.js")
				.doesNotContain("/admin/khieu-nai");
	}

	@Test
	void adminCanUploadValidAttachmentAndRejectsFakePngAndRoleUser() throws Exception {
		SupportDtos.OpenConversationResult opened = supportChatService.openOrReuseConversation(
				customer1.getId(),
				new SupportDtos.OpenConversationRequest(SupportContextType.ORDER, order.getId(), null, null, null, null, null));
		long convId = opened.conversation().id();

		MockMultipartFile validPng = new MockMultipartFile("file", "admin-reply.png", "image/png", VALID_PNG_BYTES);
		mockMvc.perform(multipart("/api/admin/support/conversations/{id}/attachments", convId)
						.file(validPng)
						.with(user(customer1Principal))
						.with(csrf()))
				.andExpect(status().isForbidden());

		MvcResult uploadRes = mockMvc.perform(multipart("/api/admin/support/conversations/{id}/attachments", convId)
						.file(validPng)
						.with(user(adminPrincipal))
						.with(csrf()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.attachmentUrl").value(org.hamcrest.Matchers.startsWith("/uploads/support/")))
				.andReturn();
		String uploadedUrl = JSON.readTree(uploadRes.getResponse().getContentAsString(StandardCharsets.UTF_8))
				.path("data").path("attachmentUrl").asString();
		uploadedUrls.add(uploadedUrl);

		MockMultipartFile fakePng = new MockMultipartFile(
				"file", "fake.png", "image/png", "not a real png image".getBytes(StandardCharsets.UTF_8));
		mockMvc.perform(multipart("/api/admin/support/conversations/{id}/attachments", convId)
						.file(fakePng)
						.with(user(adminPrincipal))
						.with(csrf()))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("INVALID_FILE_CONTENT"));
	}

	@Test
	void supportCssHiddenRulesAndAdminClassesAreDefined() throws Exception {
		String storefrontCss = mockMvc.perform(get("/css/storefront.css"))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
		assertThat(storefrontCss)
				.contains(".support-badge[hidden]")
				.contains(".support-head-icon-btn[hidden]");

		String adminCss = mockMvc.perform(get("/css/admin.css"))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
		assertThat(adminCss)
				.contains(".btn[hidden]")
				.contains(".nav-unread-badge[hidden]")
				.contains(".min-w-0");

		String adminSupportHtml = mockMvc.perform(get("/admin/ho-tro").with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
		assertThat(adminSupportHtml)
				.doesNotContain("form-control")
				.contains("class=\"select support-filter-select\"")
				.contains("class=\"input support-search-input\"")
				.contains("class=\"textarea support-admin-textarea\"")
				.contains("class=\"support-tab active\" role=\"tab\" aria-selected=\"true\" data-status-filter=\"\"")
				.contains("class=\"support-tab\" role=\"tab\" aria-selected=\"false\" data-status-filter=\"OPEN\"")
				.contains("class=\"support-tab\" role=\"tab\" aria-selected=\"false\" data-status-filter=\"WAITING_CUSTOMER\"")
				.contains("class=\"support-tab\" role=\"tab\" aria-selected=\"false\" data-status-filter=\"RESOLVED\"");

		String adminSupportJs = mockMvc.perform(get("/js/admin-support.js"))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
		assertThat(adminSupportJs)
				.contains("table-scroll")
				.doesNotContain("table-wrap")
				.doesNotContain("/topic/support/presence")
				.contains("searchParams.get('conversationId')")
				.contains("selectConversation(")
				.contains("o.items")
				.contains("lastAdminResponderName")
				.contains("params.set('issueCategory'");

		String widgetJs = mockMvc.perform(get("/js/support-widget.js"))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
		assertThat(widgetJs).contains("} else {\n    ensureInitialized().catch(() => {");

		SupportDtos.OpenConversationResult opened = supportChatService.openOrReuseConversation(
				customer1.getId(),
				new SupportDtos.OpenConversationRequest(SupportContextType.ORDER, order.getId(), null, null, null, null, null));
		long convId = opened.conversation().id();
		mockMvc.perform(get("/admin/ho-tro")
						.param("conversationId", String.valueOf(convId))
						.with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andExpect(view().name("admin/support"));
	}

	@Test
	void offlineSystemNoticeAdvancesLastMessageIdAndMarkReadDoesNotClampBackward() {
		SupportDtos.OpenConversationResult opened = supportChatService.openOrReuseConversation(
				customer1.getId(),
				new SupportDtos.OpenConversationRequest(SupportContextType.GENERAL, null, null, null, null, null, null));
		long convId = opened.conversation().id();

		SupportDtos.MessageDispatchResult dispatch = supportChatService.sendMessage(
				customer1.getId(), Role.ROLE_USER,
				new SupportDtos.SendMessageCommand(convId, "Cần hỗ trợ ngoài giờ", null, null, "off-sys-1"));
		assertThat(dispatch.systemNotice()).isNotNull();
		long noticeId = dispatch.systemNotice().id();
		assertThat(noticeId).isGreaterThan(dispatch.message().id());

		SupportConversation reloaded = supportConversationRepository.findById(convId).orElseThrow();
		assertThat(reloaded.getLastMessageId()).isEqualTo(noticeId);

		SupportDtos.ReadSyncResult readSync = supportChatService.markRead(
				admin.getId(), Role.ROLE_ADMIN, convId, noticeId);
		assertThat(readSync.lastReadMessageId()).isEqualTo(noticeId);
		assertThat(readSync.adminUnreadCount()).isZero();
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
				.passwordHash("$2a$12$abcdefghijklmnopqrstuv12345678901234567890123456789012")
				.role(role)
				.locked(false)
				.sessionVersion(1)
				.createdAt(now)
				.updatedAt(now)
				.build());
	}
}
