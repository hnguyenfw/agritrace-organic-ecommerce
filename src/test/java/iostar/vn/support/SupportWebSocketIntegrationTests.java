package iostar.vn.support;

import iostar.vn.auth.AuthService;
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
import iostar.vn.common.AuditSeverity;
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
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.domain.Pageable;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageHandler;
import org.springframework.messaging.converter.JacksonJsonMessageConverter;
import org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.messaging.simp.user.UserDestinationMessageHandler;
import org.springframework.messaging.support.AbstractSubscribableChannel;
import org.springframework.messaging.support.ExecutorChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.Type;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.Principal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class SupportWebSocketIntegrationTests {

	private static final String TEST_PASSWORD = "SupportWsPass123!";
	private static final byte[] VALID_PNG_BYTES = new byte[] {
			(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
			0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52
	};

	private static volatile String cachedPasswordHash;

	@LocalServerPort
	private int port;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private AuthService authService;

	@Autowired
	private SupportPresenceService supportPresenceService;

	@Autowired
	private SupportWebSocketSessionRegistry sessionRegistry;

	@Autowired
	private SupportAttachmentRepository supportAttachmentRepository;

	@Autowired
	private SupportMessageRepository supportMessageRepository;

	@Autowired
	private SupportConversationRepository supportConversationRepository;

	@Autowired
	private OrderRepository orderRepository;

	@Autowired
	private ProductBatchRepository productBatchRepository;

	@Autowired
	private ProductSkuRepository productSkuRepository;

	@Autowired
	private ProductRepository productRepository;

	@Autowired
	private CategoryRepository categoryRepository;

	@Autowired
	private FarmRepository farmRepository;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private AuditLogRepository auditLogRepository;

	@Autowired
	private Clock clock;

	@Autowired
	@Qualifier("clientInboundChannel")
	private AbstractSubscribableChannel clientInboundChannel;

	private final List<StompSession> openSessions = new ArrayList<>();
	private final List<String> uploadedUrls = new ArrayList<>();
	private final List<WebSocketStompClient> stompClients = new ArrayList<>();
	private final ConcurrentHashMap<String, CompletableFuture<Void>> pendingSubscriptions = new ConcurrentHashMap<>();
	private ExecutorChannelInterceptor subscriptionInterceptor;

	private String suffix;
	private User customerA;
	private User customerB;
	private User admin1;
	private User admin2;
	private Category category;
	private Product product;
	private ProductSku sku;
	private Farm farm;
	private ProductBatch batch;
	private Order orderA;

	@BeforeEach
	void setUp() {
		cleanSupportTables();
		pendingSubscriptions.clear();
		subscriptionInterceptor = new ExecutorChannelInterceptor() {
			@Override
			public void afterMessageHandled(Message<?> message, MessageChannel channel, MessageHandler handler, Exception ex) {
				StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
				if (accessor == null || accessor.getCommand() != StompCommand.SUBSCRIBE) {
					return;
				}
				String destination = accessor.getDestination();
				Principal user = accessor.getUser();
				if (destination == null || user == null) {
					return;
				}
				boolean brokerReady = destination.startsWith("/topic/") && handler instanceof SimpleBrokerMessageHandler;
				boolean userDestReady = destination.startsWith("/user/") && handler instanceof UserDestinationMessageHandler;
				if (!brokerReady && !userDestReady) {
					return;
				}
				String key = subscriptionKey(user.getName(), destination);
				CompletableFuture<Void> future = pendingSubscriptions.get(key);
				if (future != null) {
					if (ex != null) {
						future.completeExceptionally(ex);
					} else {
						future.complete(null);
					}
				}
			}
		};
		clientInboundChannel.addInterceptor(subscriptionInterceptor);

		suffix = UUID.randomUUID().toString().substring(0, 8);
		LocalDateTime now = LocalDateTime.now(clock).withNano(0);
		if (cachedPasswordHash == null) {
			cachedPasswordHash = passwordEncoder.encode(TEST_PASSWORD);
		}

		customerA = saveUser("Khách A " + suffix, "live-a-" + suffix + "@example.com", Role.ROLE_USER, now);
		customerB = saveUser("Khách B " + suffix, "live-b-" + suffix + "@example.com", Role.ROLE_USER, now);
		admin1 = saveUser("Admin Một " + suffix, "live-adm1-" + suffix + "@agritrace.vn", Role.ROLE_ADMIN, now);
		admin2 = saveUser("Admin Hai " + suffix, "live-adm2-" + suffix + "@agritrace.vn", Role.ROLE_ADMIN, now);

		category = categoryRepository.save(Category.builder()
				.name("Trái cây WS " + suffix)
				.slug("trai-cay-ws-" + suffix)
				.sortOrder(1)
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());

		product = productRepository.save(Product.builder()
				.category(category)
				.name("Bưởi Da Xanh WS " + suffix)
				.slug("buoi-da-xanh-ws-" + suffix)
				.deliveryGroup(DeliveryGroup.FRESH)
				.status(ProductStatus.ACTIVE)
				.featured(false)
				.createdAt(now)
				.updatedAt(now)
				.build());

		sku = productSkuRepository.save(ProductSku.builder()
				.product(product)
				.skuCode("SKU-WS-" + suffix)
				.variantName("Trái 1.5kg")
				.unit("kg")
				.priceVnd(95000)
				.weightGrams(1500)
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());

		farm = farmRepository.save(Farm.builder()
				.code("FARM-WS-" + suffix)
				.name("Nông trại Bến Tre " + suffix)
				.province("Bến Tre")
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());

		batch = productBatchRepository.save(ProductBatch.builder()
				.batchCode("BATCH-WS-" + suffix)
				.qrToken("QR-WS-" + suffix)
				.farm(farm)
				.sku(sku)
				.harvestDate(LocalDate.now(clock).minusDays(1))
				.expiryDate(LocalDate.now(clock).plusDays(7))
				.receivedQty(40)
				.onHandQty(40)
				.status(BatchStatus.SAFE)
				.createdAt(now)
				.updatedAt(now)
				.build());

		orderA = Order.builder()
				.orderCode("AT-WS-" + suffix)
				.user(customerA)
				.idempotencyKey("ws-idem-" + suffix)
				.cartHash("ws-hash-" + suffix)
				.orderStatus(OrderStatus.PENDING)
				.paymentMethod(PaymentMethod.VNPAY)
				.paymentStatus(PaymentStatus.PENDING)
				.deliveryMode(DeliveryMode.FRESH_SAME_DAY)
				.shipmentStatus(ShipmentStatus.NOT_CREATED)
				.recipientName(customerA.getFullName())
				.recipientPhone("0909888777")
				.containsFresh(true)
				.totalWeightGrams(1500)
				.subtotalVnd(95000)
				.shippingFeeVnd(20000)
				.totalAmountVnd(115000)
				.createdAt(now)
				.updatedAt(now)
				.build();

		OrderItem item = OrderItem.builder()
				.sku(sku)
				.saleType(SaleType.REGULAR)
				.lineKey("WS-LINE-" + suffix)
				.productNameSnapshot(product.getName())
				.skuCodeSnapshot(sku.getSkuCode())
				.variantNameSnapshot(sku.getVariantName())
				.unitSnapshot(sku.getUnit())
				.deliveryGroupSnapshot(product.getDeliveryGroup())
				.weightGramsSnapshot(sku.getWeightGrams())
				.quantity(1)
				.unitPriceVnd(95000)
				.lineTotalVnd(95000)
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
		orderA.addItem(item);
		orderA = orderRepository.saveAndFlush(orderA);
	}

	@AfterEach
	void tearDown() {
		if (subscriptionInterceptor != null) {
			clientInboundChannel.removeInterceptor(subscriptionInterceptor);
			subscriptionInterceptor = null;
		}
		for (StompSession session : openSessions) {
			try {
				if (session.isConnected()) {
					session.disconnect();
				}
			} catch (Exception ignored) {
			}
		}
		openSessions.clear();

		closeUserSessions(customerA);
		closeUserSessions(customerB);
		closeUserSessions(admin1);
		closeUserSessions(admin2);

		for (WebSocketStompClient client : stompClients) {
			try {
				client.stop();
			} catch (Exception ignored) {
			}
		}
		stompClients.clear();

		cleanSupportTables();

		for (String url : uploadedUrls) {
			if (url != null && url.startsWith("/uploads/")) {
				try {
					Files.deleteIfExists(Path.of("target/test-uploads").resolve(url.substring("/uploads/".length())));
				} catch (IOException ignored) {
				}
			}
		}
		uploadedUrls.clear();

		if (orderA != null && orderA.getId() != null) {
			orderRepository.deleteById(orderA.getId());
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
		deleteUserQuietly(customerA);
		deleteUserQuietly(customerB);
		deleteUserQuietly(admin1);
		deleteUserQuietly(admin2);

		auditLogRepository.findByModuleOrderByCreatedAtDesc("SUPPORT_WS")
				.forEach(auditLogRepository::delete);
		auditLogRepository.findByModuleOrderByCreatedAtDesc("AUTH").stream()
				.filter(log -> log.getDetails() != null && log.getDetails().contains(suffix))
				.forEach(auditLogRepository::delete);
	}

	@Test
	void cuj1AndCuj2CustomerOrderChatWithImageAndMultiAdminReadSync() throws Exception {
		TestHttpSession customerHttp = newHttpSession();
		CsrfInfo customerCsrf = customerHttp.login(customerA.getEmail(), TEST_PASSWORD);

		JsonNode openResp = customerHttp.postJson(
				"/api/support/conversations",
				"""
						{"contextType":"ORDER","orderId":%d}
						""".formatted(orderA.getId())
		);
		assertThat(openResp.path("success").asBoolean()).isTrue();
		long convId = openResp.path("data").path("id").asLong();
		assertThat(openResp.path("data").path("orderCode").asString()).isEqualTo(orderA.getOrderCode());

		JsonNode uploadResp = customerHttp.uploadPng(
				"/api/support/conversations/" + convId + "/attachments",
				"order-issue.png",
				VALID_PNG_BYTES
		);
		assertThat(uploadResp.path("success").asBoolean()).isTrue();
		String attachmentUrl = uploadResp.path("data").path("attachmentUrl").asString();
		assertThat(attachmentUrl).startsWith("/uploads/support/");
		uploadedUrls.add(attachmentUrl);

		TestHttpSession admin1Http = newHttpSession();
		CsrfInfo admin1Csrf = admin1Http.login(admin1.getEmail(), TEST_PASSWORD);
		TestHttpSession admin2Http = newHttpSession();
		CsrfInfo admin2Csrf = admin2Http.login(admin2.getEmail(), TEST_PASSWORD);

		BlockingQueue<SupportDtos.AdminStompEvent> admin1Events = new LinkedBlockingQueue<>();
		BlockingQueue<SupportDtos.AdminStompEvent> admin2Events = new LinkedBlockingQueue<>();
		BlockingQueue<SupportDtos.CustomerStompEvent> customerEvents = new LinkedBlockingQueue<>();
		BlockingQueue<SupportDtos.StompErrorPayload> customerErrors = new LinkedBlockingQueue<>();
		BlockingQueue<JsonNode> presenceEvents = new LinkedBlockingQueue<>();

		StompSession admin1Session = connectStomp(admin1Http, admin1Csrf, new StompSessionHandlerAdapter() {});
		subscribeAndAwait(admin1Session, admin1.getEmail(), "/topic/admin/support", SupportDtos.AdminStompEvent.class, admin1Events);

		StompSession admin2Session = connectStomp(admin2Http, admin2Csrf, new StompSessionHandlerAdapter() {});
		subscribeAndAwait(admin2Session, admin2.getEmail(), "/topic/admin/support", SupportDtos.AdminStompEvent.class, admin2Events);

		StompSession customerSession = connectStomp(customerHttp, customerCsrf, new StompSessionHandlerAdapter() {});
		subscribeAndAwait(customerSession, customerA.getEmail(), "/user/queue/support", SupportDtos.CustomerStompEvent.class, customerEvents);
		subscribeAndAwait(customerSession, customerA.getEmail(), "/user/queue/support/errors", SupportDtos.StompErrorPayload.class, customerErrors);
		subscribeAndAwait(customerSession, customerA.getEmail(), "/topic/support/presence", JsonNode.class, presenceEvents);

		assertThat(supportPresenceService.isAdminOnline()).isTrue();

		// Customer sends text + uploaded PNG attachment over live STOMP
		customerSession.send(
				"/app/support/send",
				new SupportDtos.SendMessageCommand(convId, "Đơn này giao tới bị móp hộp ạ", attachmentUrl, "order-issue.png", "cuj1-msg-1")
		);

		SupportDtos.AdminStompEvent adm1Created = pollRequired(admin1Events, "Admin 1 MESSAGE_CREATED");
		SupportDtos.AdminStompEvent adm2Created = pollRequired(admin2Events, "Admin 2 MESSAGE_CREATED");
		SupportDtos.CustomerStompEvent custCreated = pollRequired(customerEvents, "Customer MESSAGE_CREATED");

		assertThat(adm1Created.eventType()).isEqualTo("MESSAGE_CREATED");
		assertThat(adm1Created.conversation().adminUnreadCount()).isEqualTo(1);
		assertThat(adm1Created.message().attachmentUrl()).isEqualTo(attachmentUrl);
		assertThat(adm1Created.message().messageType()).isEqualTo(SupportMessageType.TEXT_IMAGE);

		assertThat(adm2Created.eventType()).isEqualTo("MESSAGE_CREATED");
		assertThat(adm2Created.conversation().adminUnreadCount()).isEqualTo(1);
		assertThat(adm2Created.message().attachmentUrl()).isEqualTo(attachmentUrl);

		long customerMsgId = custCreated.message().id();
		assertThat(custCreated.eventType()).isEqualTo("MESSAGE_CREATED");
		assertThat(custCreated.message().attachmentUrl()).isEqualTo(attachmentUrl);

		// Admin 1 marks conversation read -> Admin 2 (and Customer) receive READ_SYNC with adminUnreadCount == 0
		admin1Session.send("/app/support/read", new SupportDtos.MarkReadCommand(convId, customerMsgId));

		SupportDtos.AdminStompEvent adm2ReadSync = pollRequired(admin2Events, "Admin 2 READ_SYNC");
		SupportDtos.CustomerStompEvent custReadSync = pollRequired(customerEvents, "Customer READ_SYNC");
		assertThat(adm2ReadSync.eventType()).isEqualTo("READ_SYNC");
		assertThat(adm2ReadSync.conversation().adminUnreadCount()).isZero();
		assertThat(custReadSync.eventType()).isEqualTo("READ_SYNC");
		assertThat(custReadSync.conversation().adminUnreadCount()).isZero();
		// Drain Admin 1's own READ_SYNC broadcast
		assertThat(pollRequired(admin1Events, "Admin 1 READ_SYNC").eventType()).isEqualTo("READ_SYNC");

		// Admin 1 replies -> Customer receives MESSAGE_CREATED with lastAdminResponderName and customerUnreadCount == 1
		admin1Session.send(
				"/app/support/send",
				new SupportDtos.SendMessageCommand(convId, "Dạ AgriTrace đã ghi nhận và sẽ đổi mới ngay ạ!", null, null, "cuj2-reply-1")
		);

		SupportDtos.CustomerStompEvent custReply = pollRequired(customerEvents, "Customer admin reply");
		assertThat(custReply.eventType()).isEqualTo("MESSAGE_CREATED");
		assertThat(custReply.message().senderRole()).isEqualTo(SupportSenderRole.ADMIN);
		assertThat(custReply.conversation().lastAdminResponderName()).isEqualTo(admin1.getFullName());
		assertThat(custReply.conversation().customerUnreadCount()).isEqualTo(1);

		// Live @MessageExceptionHandler error delivery over /user/queue/support/errors
		customerSession.send(
				"/app/support/send",
				new SupportDtos.SendMessageCommand(convId, "   ", null, null, "cuj1-empty")
		);
		SupportDtos.StompErrorPayload errorPayload = pollRequired(customerErrors, "Customer STOMP BusinessException error");
		assertThat(errorPayload.code()).isEqualTo("EMPTY_MESSAGE");

		// Disconnect Admin 1: still online because Admin 2 remains connected
		admin1Session.disconnect();
		assertThat(presenceEvents.poll(300, TimeUnit.MILLISECONDS)).isNull();
		assertThat(supportPresenceService.isAdminOnline()).isTrue();

		// Disconnect Admin 2 (last admin): Customer receives PresencePayload(false, "07:00–21:00") with ZERO emails
		admin2Session.disconnect();
		JsonNode offlinePresence = pollRequired(presenceEvents, "Customer offline presence broadcast");
		assertThat(offlinePresence.get("adminOnline").asBoolean()).isFalse();
		assertThat(offlinePresence.get("supportHours").asString()).isEqualTo(SupportPresenceService.SUPPORT_HOURS);
		assertNoEmailLeak(offlinePresence);
	}

	@Test
	void cuj4LiveStompRejectsUnauthorizedSubscribeIdorSendAndDisconnectsLockedCustomer() throws Exception {
		// 1. Unauthenticated WS upgrade fails handshake (redirected to /dang-nhap -> no 101)
		WebSocketStompClient anonClient = createStompClient();
		WebSocketHttpHeaders anonHeaders = new WebSocketHttpHeaders();
		anonHeaders.add("Origin", "http://localhost:" + port);
		assertThatThrownBy(() -> anonClient.connectAsync(wsUrl(), anonHeaders, new StompHeaders(), new StompSessionHandlerAdapter() {})
				.get(5, TimeUnit.SECONDS))
				.isInstanceOf(Exception.class);

		// 2. Customer A connects without CSRF header -> STOMP connection rejected
		TestHttpSession custAHttp = newHttpSession();
		CsrfInfo custACsrf = custAHttp.login(customerA.getEmail(), TEST_PASSWORD);
		WebSocketStompClient noCsrfClient = createStompClient();
		assertThatThrownBy(() -> noCsrfClient.connectAsync(
				wsUrl(),
				wsHeaders(custAHttp),
				new StompHeaders(),
				new StompSessionHandlerAdapter() {}
		).get(5, TimeUnit.SECONDS)).isInstanceOf(Exception.class);

		assertThat(auditLogRepository.findByModuleOrderByCreatedAtDesc("SUPPORT_WS"))
				.filteredOn(log -> "STOMP_CSRF_DENIED".equals(log.getAction())
						&& log.getSeverity() == AuditSeverity.WARNING
						&& customerA.getId().equals(log.getActorUserId()))
				.isNotEmpty();

		// 3. Customer A connects with valid CSRF and sends SUBSCRIBE /topic/admin/support -> STOMP ERROR / disconnect + audit
		BlockingQueue<JsonNode> forbiddenAdminEvents = new LinkedBlockingQueue<>();
		CompletableFuture<Void> subscribeDisconnected = new CompletableFuture<>();
		StompSession snoopingSession = connectStomp(custAHttp, custACsrf, new StompSessionHandlerAdapter() {
			@Override
			public void handleTransportError(StompSession session, Throwable exception) {
				subscribeDisconnected.complete(null);
			}
		});
		snoopingSession.subscribe("/topic/admin/support", new StompFrameHandler() {
			@Override
			public Type getPayloadType(StompHeaders headers) {
				return JsonNode.class;
			}

			@Override
			public void handleFrame(StompHeaders headers, Object payload) {
				if (payload instanceof JsonNode node) {
					forbiddenAdminEvents.offer(node);
				}
			}
		});

		subscribeDisconnected.get(5, TimeUnit.SECONDS);
		assertThat(snoopingSession.isConnected()).isFalse();
		assertThat(forbiddenAdminEvents).isEmpty();
		assertThat(auditLogRepository.findByModuleOrderByCreatedAtDesc("SUPPORT_WS"))
				.filteredOn(log -> "STOMP_SUBSCRIBE_DENIED".equals(log.getAction())
						&& log.getSeverity() == AuditSeverity.WARNING
						&& customerA.getId().equals(log.getActorUserId()))
				.isNotEmpty();

		// 4. Customer B opens a conversation; Customer A attempts IDOR SEND -> blocked, convB untouched + STOMP_IDOR_DENIED
		TestHttpSession custBHttp = newHttpSession();
		custBHttp.login(customerB.getEmail(), TEST_PASSWORD);
		JsonNode convBResp = custBHttp.postJson("/api/support/conversations", """
				{"contextType":"GENERAL"}
				""");
		long convBId = convBResp.path("data").path("id").asLong();
		int initialConvBMessageCount = supportMessageRepository
				.findByConversationIdOrderByIdDesc(convBId, Pageable.unpaged()).size();

		CompletableFuture<Void> idorDisconnected = new CompletableFuture<>();
		StompSession idorSession = connectStomp(custAHttp, custACsrf, new StompSessionHandlerAdapter() {
			@Override
			public void handleTransportError(StompSession session, Throwable exception) {
				idorDisconnected.complete(null);
			}
		});
		idorSession.send(
				"/app/support/send",
				new SupportDtos.SendMessageCommand(convBId, "IDOR attempt", null, null, "idor-1")
		);

		idorDisconnected.get(5, TimeUnit.SECONDS);
		assertThat(supportMessageRepository.findByConversationIdOrderByIdDesc(convBId, Pageable.unpaged()))
				.hasSize(initialConvBMessageCount);
		assertThat(auditLogRepository.findByModuleOrderByCreatedAtDesc("SUPPORT_WS"))
				.filteredOn(log -> "STOMP_IDOR_DENIED".equals(log.getAction())
						&& log.getSeverity() == AuditSeverity.WARNING
						&& customerA.getId().equals(log.getActorUserId()))
				.isNotEmpty();

		// 5. Customer A connects again, then Admin locks Customer A -> open StompSession disconnects automatically within 3s
		CompletableFuture<Void> lockDisconnected = new CompletableFuture<>();
		StompSession activeCustomerASession = connectStomp(custAHttp, custACsrf, new StompSessionHandlerAdapter() {
			@Override
			public void handleTransportError(StompSession session, Throwable exception) {
				lockDisconnected.complete(null);
			}
		});
		assertThat(activeCustomerASession.isConnected()).isTrue();

		authService.setUserLocked(customerA.getId(), true, admin1.getId(), admin1.getEmail());

		lockDisconnected.get(3, TimeUnit.SECONDS);
		assertThat(activeCustomerASession.isConnected()).isFalse();
	}

	@Test
	void cuj5OfflineAdminSystemNoticeAndReconnectAfterIdCatchUp() throws Exception {
		assertThat(supportPresenceService.isAdminOnline()).isFalse();

		TestHttpSession customerHttp = newHttpSession();
		CsrfInfo customerCsrf = customerHttp.login(customerA.getEmail(), TEST_PASSWORD);

		JsonNode openResp = customerHttp.postJson("/api/support/conversations", """
				{"contextType":"GENERAL"}
				""");
		long convId = openResp.path("data").path("id").asLong();

		BlockingQueue<SupportDtos.CustomerStompEvent> customerEvents = new LinkedBlockingQueue<>();
		BlockingQueue<JsonNode> presenceEvents = new LinkedBlockingQueue<>();

		StompSession customerSession = connectStomp(customerHttp, customerCsrf, new StompSessionHandlerAdapter() {});
		subscribeAndAwait(customerSession, customerA.getEmail(), "/user/queue/support", SupportDtos.CustomerStompEvent.class, customerEvents);
		subscribeAndAwait(customerSession, customerA.getEmail(), "/topic/support/presence", JsonNode.class, presenceEvents);

		// Confirm offline presence payload carries zero emails
		assertNoEmailLeak(jsonMapper.valueToTree(supportPresenceService.currentPresence()));

		customerSession.send(
				"/app/support/send",
				new SupportDtos.SendMessageCommand(convId, "Cho em hỏi khung giờ hỗ trợ ạ", null, null, "cuj5-cust-1")
		);

		SupportDtos.CustomerStompEvent firstEvent = pollRequired(customerEvents, "Customer offline MESSAGE_CREATED + SYSTEM_NOTICE");
		assertThat(firstEvent.eventType()).isEqualTo("MESSAGE_CREATED");
		assertThat(firstEvent.message()).isNotNull();
		assertThat(firstEvent.message().content()).isEqualTo("Cho em hỏi khung giờ hỗ trợ ạ");
		assertThat(firstEvent.systemNotice()).isNotNull();
		assertThat(firstEvent.systemNotice().messageType()).isEqualTo(SupportMessageType.SYSTEM_NOTICE);
		assertThat(firstEvent.systemNotice().content()).contains("07:00–21:00");

		assertThat(supportMessageRepository.countByConversationIdAndSenderRole(convId, SupportSenderRole.SYSTEM))
				.isEqualTo(1L);
		assertThat(presenceEvents.poll(200, TimeUnit.MILLISECONDS)).isNull();

		long lastSeenId = Math.max(firstEvent.message().id(), firstEvent.systemNotice().id());

		// Customer disconnects before Admin connects and replies twice
		customerSession.disconnect();

		TestHttpSession adminHttp = newHttpSession();
		CsrfInfo adminCsrf = adminHttp.login(admin1.getEmail(), TEST_PASSWORD);
		BlockingQueue<SupportDtos.AdminStompEvent> adminEvents = new LinkedBlockingQueue<>();
		StompSession adminSession = connectStomp(adminHttp, adminCsrf, new StompSessionHandlerAdapter() {});
		subscribeAndAwait(adminSession, admin1.getEmail(), "/topic/admin/support", SupportDtos.AdminStompEvent.class, adminEvents);

		adminSession.send(
				"/app/support/send",
				new SupportDtos.SendMessageCommand(convId, "Phản hồi số 1 từ CSKH", null, null, "cuj5-adm-1")
		);
		SupportDtos.AdminStompEvent admEvt1 = pollRequired(adminEvents, "Admin reply 1");

		adminSession.send(
				"/app/support/send",
				new SupportDtos.SendMessageCommand(convId, "Phản hồi số 2 từ CSKH", null, null, "cuj5-adm-2")
		);
		SupportDtos.AdminStompEvent admEvt2 = pollRequired(adminEvents, "Admin reply 2");

		long reply1Id = admEvt1.message().id();
		long reply2Id = admEvt2.message().id();
		assertThat(reply2Id).isGreaterThan(reply1Id).isGreaterThan(lastSeenId);

		// Customer reconnects, subscribes to presence, and catches up via ?afterId={lastSeenId}
		StompSession reconnectedSession = connectStomp(customerHttp, customerCsrf, new StompSessionHandlerAdapter() {});
		BlockingQueue<JsonNode> reconnectedPresence = new LinkedBlockingQueue<>();
		subscribeAndAwait(reconnectedSession, customerA.getEmail(), "/topic/support/presence", JsonNode.class, reconnectedPresence);

		JsonNode catchUpResp = customerHttp.getJson("/api/support/conversations/" + convId + "/messages?afterId=" + lastSeenId);
		assertThat(catchUpResp.path("success").asBoolean()).isTrue();
		JsonNode messages = catchUpResp.path("data").path("messages");
		assertThat(messages).hasSize(2);
		assertThat(messages.get(0).path("id").asLong()).isEqualTo(reply1Id);
		assertThat(messages.get(0).path("content").asString()).isEqualTo("Phản hồi số 1 từ CSKH");
		assertThat(messages.get(1).path("id").asLong()).isEqualTo(reply2Id);
		assertThat(messages.get(1).path("content").asString()).isEqualTo("Phản hồi số 2 từ CSKH");

		// Admin disconnects -> reconnected Customer receives live presence update with zero email leaks
		adminSession.disconnect();
		JsonNode offlineBroadcast = pollRequired(reconnectedPresence, "Reconnected customer offline presence");
		assertThat(offlineBroadcast.get("adminOnline").asBoolean()).isFalse();
		assertThat(offlineBroadcast.get("supportHours").asString()).isEqualTo(SupportPresenceService.SUPPORT_HOURS);
		assertNoEmailLeak(offlineBroadcast);
	}

	private void assertNoEmailLeak(JsonNode presenceNode) {
		String raw = jsonMapper.writeValueAsString(presenceNode);
		assertThat(raw)
				.contains("adminOnline")
				.contains("supportHours")
				.doesNotContain("@")
				.doesNotContain(customerA.getEmail())
				.doesNotContain(customerB.getEmail())
				.doesNotContain(admin1.getEmail())
				.doesNotContain(admin2.getEmail());
	}

	private <T> void subscribeAndAwait(
			StompSession session,
			String principalEmail,
			String destination,
			Class<T> payloadType,
			BlockingQueue<T> sink
	) throws Exception {
		CompletableFuture<Void> subscribed = new CompletableFuture<>();
		pendingSubscriptions.put(subscriptionKey(principalEmail, destination), subscribed);
		session.subscribe(destination, new StompFrameHandler() {
			@Override
			public Type getPayloadType(StompHeaders headers) {
				return payloadType;
			}

			@Override
			@SuppressWarnings("unchecked")
			public void handleFrame(StompHeaders headers, Object payload) {
				if (payload != null) {
					sink.offer((T) payload);
				}
			}
		});
		subscribed.get(5, TimeUnit.SECONDS);
		pendingSubscriptions.remove(subscriptionKey(principalEmail, destination), subscribed);
	}

	private StompSession connectStomp(
			TestHttpSession httpSession,
			CsrfInfo csrf,
			StompSessionHandlerAdapter handler
	) throws Exception {
		WebSocketStompClient client = createStompClient();
		StompHeaders connectHeaders = new StompHeaders();
		connectHeaders.add(csrf.headerName(), csrf.token());
		StompSession session = client.connectAsync(wsUrl(), wsHeaders(httpSession), connectHeaders, handler)
				.get(5, TimeUnit.SECONDS);
		openSessions.add(session);
		return session;
	}

	private WebSocketStompClient createStompClient() {
		WebSocketStompClient client = new WebSocketStompClient(new StandardWebSocketClient());
		client.setMessageConverter(new JacksonJsonMessageConverter(jsonMapper));
		client.setDefaultHeartbeat(new long[] { 0, 0 });
		stompClients.add(client);
		return client;
	}

	private WebSocketHttpHeaders wsHeaders(TestHttpSession httpSession) {
		WebSocketHttpHeaders headers = new WebSocketHttpHeaders();
		headers.add("Origin", "http://localhost:" + port);
		String cookie = httpSession.cookieHeader();
		if (!cookie.isBlank()) {
			headers.add("Cookie", cookie);
		}
		return headers;
	}

	private String wsUrl() {
		return "ws://localhost:" + port + "/ws/support";
	}

	private TestHttpSession newHttpSession() {
		return new TestHttpSession("http://localhost:" + port, jsonMapper);
	}

	private static <T> T pollRequired(BlockingQueue<T> queue, String label) throws InterruptedException {
		T item = queue.poll(5, TimeUnit.SECONDS);
		assertThat(item).as("Expected STOMP event: %s", label).isNotNull();
		return item;
	}

	private static String subscriptionKey(String principalName, String destination) {
		return principalName + "|" + destination;
	}

	private User saveUser(String fullName, String email, Role role, LocalDateTime now) {
		return userRepository.saveAndFlush(User.builder()
				.fullName(fullName)
				.email(email)
				.passwordHash(cachedPasswordHash)
				.role(role)
				.locked(false)
				.sessionVersion(1)
				.createdAt(now)
				.updatedAt(now)
				.build());
	}

	private void closeUserSessions(User user) {
		if (user != null && user.getId() != null) {
			sessionRegistry.closeSessionsForUser(user.getId(), CloseStatus.NORMAL);
		}
	}

	private void deleteUserQuietly(User user) {
		if (user != null && user.getId() != null) {
			userRepository.deleteById(user.getId());
		}
	}

	private void cleanSupportTables() {
		supportAttachmentRepository.deleteAll();
		supportMessageRepository.deleteAll();
		supportConversationRepository.deleteAll();
	}

	private record CsrfInfo(String headerName, String parameterName, String token) {
	}

	private static final class TestHttpSession {
		private final String baseUrl;
		private final URI baseUri;
		private final JsonMapper jsonMapper;
		private final CookieManager cookieManager;
		private final HttpClient httpClient;

		private TestHttpSession(String baseUrl, JsonMapper jsonMapper) {
			this.baseUrl = baseUrl;
			this.baseUri = URI.create(baseUrl);
			this.jsonMapper = jsonMapper;
			this.cookieManager = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
			this.httpClient = HttpClient.newBuilder()
					.cookieHandler(cookieManager)
					.followRedirects(HttpClient.Redirect.NEVER)
					.build();
		}

		private CsrfInfo fetchCsrf() throws Exception {
			HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/api/csrf"))
					.GET()
					.build();
			HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
			assertThat(resp.statusCode()).isEqualTo(200);
			JsonNode root = jsonMapper.readTree(resp.body());
			return new CsrfInfo(
					root.get("headerName").asString(),
					root.get("parameterName").asString(),
					root.get("token").asString()
			);
		}

		private CsrfInfo login(String email, String password) throws Exception {
			CsrfInfo preLoginCsrf = fetchCsrf();
			String form = "email=" + enc(email)
					+ "&password=" + enc(password)
					+ "&" + enc(preLoginCsrf.parameterName()) + "=" + enc(preLoginCsrf.token());
			HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/dang-nhap"))
					.header("Content-Type", "application/x-www-form-urlencoded")
					.header(preLoginCsrf.headerName(), preLoginCsrf.token())
					.POST(HttpRequest.BodyPublishers.ofString(form, StandardCharsets.UTF_8))
					.build();
			HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
			assertThat(resp.statusCode()).isEqualTo(302);
			String location = resp.headers().firstValue("Location").orElse("");
			assertThat(location).doesNotContain("error").doesNotContain("locked");
			return fetchCsrf();
		}

		private JsonNode getJson(String path) throws Exception {
			HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + path))
					.GET()
					.build();
			HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
			assertThat(resp.statusCode()).as("GET %s body: %s", path, resp.body()).isEqualTo(200);
			return jsonMapper.readTree(resp.body());
		}

		private JsonNode postJson(String path, String jsonBody) throws Exception {
			CsrfInfo csrf = fetchCsrf();
			HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + path))
					.header("Content-Type", "application/json")
					.header(csrf.headerName(), csrf.token())
					.POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
					.build();
			HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
			assertThat(resp.statusCode()).as("POST %s body: %s", path, resp.body()).isEqualTo(200);
			return jsonMapper.readTree(resp.body());
		}

		private JsonNode uploadPng(String path, String filename, byte[] pngBytes) throws Exception {
			CsrfInfo csrf = fetchCsrf();
			String boundary = "----AgriTraceWsBoundary" + UUID.randomUUID().toString().replace("-", "");
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
			out.write(("Content-Disposition: form-data; name=\"file\"; filename=\"" + filename + "\"\r\n").getBytes(StandardCharsets.UTF_8));
			out.write("Content-Type: image/png\r\n\r\n".getBytes(StandardCharsets.UTF_8));
			out.write(pngBytes);
			out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

			HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + path))
					.header("Content-Type", "multipart/form-data; boundary=" + boundary)
					.header(csrf.headerName(), csrf.token())
					.POST(HttpRequest.BodyPublishers.ofByteArray(out.toByteArray()))
					.build();
			HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
			assertThat(resp.statusCode()).as("UPLOAD %s body: %s", path, resp.body()).isEqualTo(200);
			return jsonMapper.readTree(resp.body());
		}

		private String cookieHeader() {
			return cookieManager.getCookieStore().get(baseUri).stream()
					.map(HttpCookie::toString)
					.collect(Collectors.joining("; "));
		}

		private static String enc(String value) {
			return URLEncoder.encode(value, StandardCharsets.UTF_8);
		}
	}
}
