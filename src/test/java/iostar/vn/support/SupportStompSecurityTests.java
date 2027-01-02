package iostar.vn.support;

import iostar.vn.auth.AuthService;
import iostar.vn.auth.CustomUserDetails;
import iostar.vn.auth.Role;
import iostar.vn.auth.User;
import iostar.vn.auth.UserRepository;
import iostar.vn.common.AuditLogRepository;
import iostar.vn.common.AuditSeverity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.DefaultCsrfToken;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.security.web.csrf.XorCsrfTokenRequestAttributeHandler;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketSession;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
class SupportStompSecurityTests {

	@Autowired
	private SupportAttachmentRepository supportAttachmentRepository;

	@Autowired
	private SupportMessageRepository supportMessageRepository;

	@Autowired
	private SupportConversationRepository supportConversationRepository;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private AuditLogRepository auditLogRepository;

	@Autowired
	private AuthService authService;

	@Autowired
	private SupportPresenceService supportPresenceService;

	@Autowired
	private SupportStompChannelInterceptor channelInterceptor;

	@Autowired
	private SupportWebSocketSessionRegistry sessionRegistry;

	@Autowired
	private SupportHandshakeInterceptor handshakeInterceptor;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private Clock clock;

	private User customerA;
	private User customerB;
	private User admin;
	private SupportConversation convA;
	private SupportConversation convB;
	private MessageChannel dummyChannel;
	private String suffix;

	@BeforeEach
	void setUp() {
		cleanSupportTables();
		LocalDateTime now = LocalDateTime.now(clock).withNano(0);
		suffix = UUID.randomUUID().toString().substring(0, 6);

		customerA = saveUser("Khách A " + suffix, "ws-a-" + suffix + "@example.com", Role.ROLE_USER, now);
		customerB = saveUser("Khách B " + suffix, "ws-b-" + suffix + "@example.com", Role.ROLE_USER, now);
		admin = saveUser("Admin WS " + suffix, "ws-admin-" + suffix + "@agritrace.vn", Role.ROLE_ADMIN, now);

		convA = supportConversationRepository.saveAndFlush(SupportConversation.builder()
				.conversationCode("SUP-WSA-" + suffix)
				.customer(customerA)
				.contextType(SupportContextType.GENERAL)
				.activeContextKey("GENERAL")
				.issueCategory(SupportIssueCategory.GENERAL)
				.status(SupportConversationStatus.OPEN)
				.lastMessageAt(now)
				.createdAt(now)
				.updatedAt(now)
				.build());

		convB = supportConversationRepository.saveAndFlush(SupportConversation.builder()
				.conversationCode("SUP-WSB-" + suffix)
				.customer(customerB)
				.contextType(SupportContextType.GENERAL)
				.activeContextKey("GENERAL")
				.issueCategory(SupportIssueCategory.GENERAL)
				.status(SupportConversationStatus.OPEN)
				.lastMessageAt(now)
				.createdAt(now)
				.updatedAt(now)
				.build());

		dummyChannel = mock(MessageChannel.class);
	}

	@AfterEach
	void tearDown() {
		cleanSupportTables();
		if (customerA != null && customerA.getId() != null) {
			sessionRegistry.closeSessionsForUser(customerA.getId(), CloseStatus.NORMAL);
		}
		if (customerB != null && customerB.getId() != null) {
			sessionRegistry.closeSessionsForUser(customerB.getId(), CloseStatus.NORMAL);
		}
		if (admin != null && admin.getId() != null) {
			sessionRegistry.closeSessionsForUser(admin.getId(), CloseStatus.NORMAL);
		}
		if (customerA != null && customerA.getId() != null) {
			userRepository.deleteById(customerA.getId());
		}
		if (customerB != null && customerB.getId() != null) {
			userRepository.deleteById(customerB.getId());
		}
		if (admin != null && admin.getId() != null) {
			userRepository.deleteById(admin.getId());
		}
		auditLogRepository.findByModuleOrderByCreatedAtDesc("SUPPORT_WS")
				.forEach(auditLogRepository::delete);
		auditLogRepository.findByModuleOrderByCreatedAtDesc("AUTH").stream()
				.filter(log -> log.getDetails() != null && log.getDetails().contains(suffix))
				.forEach(auditLogRepository::delete);
	}

	@Test
	void connectRejectsMissingOrInvalidCsrfAndAcceptsXorMaskedCsrfToken() {
		String rawToken = "raw-csrf-" + suffix;
		CsrfToken expectedToken = new DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", rawToken);

		// Guest/sessionless handshake never creates an HttpSession
		MockHttpServletRequest anonRequest = new MockHttpServletRequest("GET", "/ws/support");
		MockHttpServletResponse anonResponse = new MockHttpServletResponse();
		Map<String, Object> anonAttrs = new HashMap<>();
		assertThat(handshakeInterceptor.beforeHandshake(
				new ServletServerHttpRequest(anonRequest),
				new ServletServerHttpResponse(anonResponse),
				mock(WebSocketHandler.class),
				anonAttrs
		)).isTrue();
		assertThat(anonRequest.getSession(false)).isNull();
		assertThat(anonAttrs).doesNotContainKey(SupportHandshakeInterceptor.ATTR_CSRF_TOKEN);

		// Handshake with existing session token copies token into WS sessionAttributes
		MockHttpServletRequest authRequest = new MockHttpServletRequest("GET", "/ws/support");
		HttpSessionCsrfTokenRepository repo = new HttpSessionCsrfTokenRepository();
		repo.saveToken(expectedToken, authRequest, new MockHttpServletResponse());
		Map<String, Object> authAttrs = new HashMap<>();
		handshakeInterceptor.beforeHandshake(
				new ServletServerHttpRequest(authRequest),
				new ServletServerHttpResponse(new MockHttpServletResponse()),
				mock(WebSocketHandler.class),
				authAttrs
		);
		assertThat(authAttrs.get(SupportHandshakeInterceptor.ATTR_CSRF_TOKEN)).isInstanceOf(CsrfToken.class);

		// Missing CSRF header -> AccessDeniedException + AuditLog WARNING STOMP_CSRF_DENIED
		Message<byte[]> missingHeaderMsg = buildConnectMessage(customerA, expectedToken, null);
		assertThatThrownBy(() -> channelInterceptor.preSend(missingHeaderMsg, dummyChannel))
				.isInstanceOf(AccessDeniedException.class);

		// Wrong CSRF header -> AccessDeniedException + AuditLog WARNING STOMP_CSRF_DENIED
		Message<byte[]> wrongHeaderMsg = buildConnectMessage(customerA, expectedToken, "wrong-token");
		assertThatThrownBy(() -> channelInterceptor.preSend(wrongHeaderMsg, dummyChannel))
				.isInstanceOf(AccessDeniedException.class);

		// Malformed non-base64 CSRF header -> AccessDeniedException
		Message<byte[]> malformedHeaderMsg = buildConnectMessage(customerA, expectedToken, "!!!not-base64!!!");
		assertThatThrownBy(() -> channelInterceptor.preSend(malformedHeaderMsg, dummyChannel))
				.isInstanceOf(AccessDeniedException.class);

		assertThat(auditLogRepository.findByModuleOrderByCreatedAtDesc("SUPPORT_WS"))
				.filteredOn(log -> "STOMP_CSRF_DENIED".equals(log.getAction())
						&& log.getSeverity() == AuditSeverity.WARNING
						&& customerA.getId().equals(log.getActorUserId()))
				.hasSize(3);

		// XOR-masked token generated by Spring Security 7 XorCsrfTokenRequestAttributeHandler -> allowed
		XorCsrfTokenRequestAttributeHandler handler = new XorCsrfTokenRequestAttributeHandler();
		MockHttpServletRequest maskReq = new MockHttpServletRequest();
		handler.handle(maskReq, new MockHttpServletResponse(), () -> expectedToken);
		CsrfToken maskedToken = (CsrfToken) maskReq.getAttribute(CsrfToken.class.getName());
		assertThat(maskedToken).isNotNull();
		String maskedValue = maskedToken.getToken();
		assertThat(maskedValue).isNotEqualTo(rawToken);

		Message<byte[]> validMsg = buildConnectMessage(customerA, expectedToken, maskedValue);
		assertThat(channelInterceptor.preSend(validMsg, dummyChannel)).isSameAs(validMsg);
	}

	@Test
	void subscribeEnforcesRoleAllowlistAndAuditsAdminChannelSnooping() {
		// ROLE_USER allowed destinations
		assertThat(channelInterceptor.preSend(
				buildSubscribeMessage(customerA, "/user/queue/support"), dummyChannel)).isNotNull();
		assertThat(channelInterceptor.preSend(
				buildSubscribeMessage(customerA, "/user/queue/support/errors"), dummyChannel)).isNotNull();
		assertThat(channelInterceptor.preSend(
				buildSubscribeMessage(customerA, "/topic/support/presence"), dummyChannel)).isNotNull();

		// ROLE_USER denied: admin channel & another user's queue
		assertThatThrownBy(() -> channelInterceptor.preSend(
				buildSubscribeMessage(customerA, "/topic/admin/support"), dummyChannel))
				.isInstanceOf(AccessDeniedException.class);
		assertThatThrownBy(() -> channelInterceptor.preSend(
				buildSubscribeMessage(customerA, "/user/other@agritrace.vn/queue/support"), dummyChannel))
				.isInstanceOf(AccessDeniedException.class);

		assertThat(auditLogRepository.findByModuleOrderByCreatedAtDesc("SUPPORT_WS"))
				.filteredOn(log -> "STOMP_SUBSCRIBE_DENIED".equals(log.getAction())
						&& log.getSeverity() == AuditSeverity.WARNING
						&& customerA.getId().equals(log.getActorUserId()))
				.hasSize(2);

		// ROLE_ADMIN allowed /topic/admin/support, denied arbitrary topic
		assertThat(channelInterceptor.preSend(
				buildSubscribeMessage(admin, "/topic/admin/support"), dummyChannel)).isNotNull();
		assertThatThrownBy(() -> channelInterceptor.preSend(
				buildSubscribeMessage(admin, "/topic/anything-else"), dummyChannel))
				.isInstanceOf(AccessDeniedException.class);

		assertThat(auditLogRepository.findByModuleOrderByCreatedAtDesc("SUPPORT_WS"))
				.filteredOn(log -> "STOMP_SUBSCRIBE_DENIED".equals(log.getAction())
						&& log.getSeverity() == AuditSeverity.WARNING
						&& admin.getId().equals(log.getActorUserId()))
				.hasSize(1);
	}

	@Test
	void sendEnforcesDestinationAllowlistAndBlocksCustomerIdorWithAuditLog() {
		String convBPayload = "{\"conversationId\":" + convB.getId() + ",\"content\":\"Hello\"}";
		String convAPayload = "{\"conversationId\":" + convA.getId() + ",\"content\":\"Hello\"}";
		String readBPayload = "{\"conversationId\":" + convB.getId() + ",\"lastReadMessageId\":1}";
		String readAPayload = "{\"conversationId\":" + convA.getId() + ",\"lastReadMessageId\":1}";

		// Customer A -> Customer B's conversation (send & read) -> IDOR denied + WARNING audit
		assertThatThrownBy(() -> channelInterceptor.preSend(
				buildSendMessage(customerA, "/app/support/send", convBPayload), dummyChannel))
				.isInstanceOf(AccessDeniedException.class);
		assertThatThrownBy(() -> channelInterceptor.preSend(
				buildSendMessage(customerA, "/app/support/read", readBPayload), dummyChannel))
				.isInstanceOf(AccessDeniedException.class);

		assertThat(auditLogRepository.findByModuleOrderByCreatedAtDesc("SUPPORT_WS"))
				.filteredOn(log -> "STOMP_IDOR_DENIED".equals(log.getAction())
						&& log.getSeverity() == AuditSeverity.WARNING
						&& customerA.getId().equals(log.getActorUserId()))
				.hasSize(2);

		// Customer A -> own conversation -> allowed
		assertThat(channelInterceptor.preSend(
				buildSendMessage(customerA, "/app/support/send", convAPayload), dummyChannel)).isNotNull();
		assertThat(channelInterceptor.preSend(
				buildSendMessage(customerA, "/app/support/read", readAPayload), dummyChannel)).isNotNull();

		// Customer A -> unknown destination -> denied
		assertThatThrownBy(() -> channelInterceptor.preSend(
				buildSendMessage(customerA, "/app/unknown", convAPayload), dummyChannel))
				.isInstanceOf(AccessDeniedException.class);

		// Admin -> Customer B's conversation -> allowed
		assertThat(channelInterceptor.preSend(
				buildSendMessage(admin, "/app/support/send", convBPayload), dummyChannel)).isNotNull();
	}

	@Test
	void lockedOrRevokedUserBlockedOnInboundFrameAndProactivelyDisconnected() throws Exception {
		CustomUserDetails staleCustomerA = CustomUserDetails.from(customerA);

		WebSocketSession mockSession = mock(WebSocketSession.class);
		when(mockSession.getId()).thenReturn("ws-cust-a-" + suffix);
		when(mockSession.isOpen()).thenReturn(true);
		when(mockSession.getPrincipal()).thenReturn(
				new UsernamePasswordAuthenticationToken(staleCustomerA, null, staleCustomerA.getAuthorities()));
		sessionRegistry.registerSession(customerA.getId(), mockSession);

		// Lock Customer A via AuthService -> AFTER_COMMIT listener proactively closes socket with POLICY_VIOLATION
		authService.setUserLocked(customerA.getId(), true, admin.getId(), admin.getEmail());
		verify(mockSession).close(CloseStatus.POLICY_VIOLATION);

		// Stale Authentication on inbound SEND -> interceptor blocks + STOMP_SESSION_REVOKED WARNING
		String convAPayload = "{\"conversationId\":" + convA.getId() + ",\"content\":\"Should fail\"}";
		Message<byte[]> staleSend = buildSendMessage(staleCustomerA, "/app/support/send", convAPayload);
		assertThatThrownBy(() -> channelInterceptor.preSend(staleSend, dummyChannel))
				.isInstanceOf(AccessDeniedException.class);

		assertThat(auditLogRepository.findByModuleOrderByCreatedAtDesc("SUPPORT_WS"))
				.filteredOn(log -> "STOMP_SESSION_REVOKED".equals(log.getAction())
						&& log.getSeverity() == AuditSeverity.WARNING
						&& customerA.getId().equals(log.getActorUserId()))
				.isNotEmpty();
	}

	@Test
	void presenceBroadcastContainsOnlyAdminOnlineFlagWithoutEmails() {
		assertThat(supportPresenceService.isAdminOnline()).isFalse();

		SupportDtos.PresencePayload offlinePayload = supportPresenceService.currentPresence();
		assertThat(offlinePayload.adminOnline()).isFalse();
		assertThat(offlinePayload.supportHours()).isEqualTo("07:00–21:00");

		String json = jsonMapper.writeValueAsString(offlinePayload);
		assertThat(json).contains("adminOnline").contains("supportHours")
				.doesNotContain("@")
				.doesNotContain(admin.getEmail())
				.doesNotContain(customerA.getEmail());

		CustomUserDetails adminDetails = CustomUserDetails.from(admin);
		WebSocketSession adminSession = mock(WebSocketSession.class);
		when(adminSession.getId()).thenReturn("ws-admin-" + suffix);
		when(adminSession.isOpen()).thenReturn(true);
		when(adminSession.getPrincipal()).thenReturn(
				new UsernamePasswordAuthenticationToken(adminDetails, null, adminDetails.getAuthorities()));

		sessionRegistry.registerSession(admin.getId(), adminSession);
		// Transport open alone does NOT mark admin online before STOMP CONNECT validation
		assertThat(supportPresenceService.isAdminOnline()).isFalse();

		// Validated admin presence activation flips online -> true
		sessionRegistry.activateAdminPresence(adminSession.getId());
		assertThat(supportPresenceService.currentPresence())
				.isEqualTo(new SupportDtos.PresencePayload(true, "07:00–21:00"));

		sessionRegistry.unregisterSession(adminSession);
		assertThat(supportPresenceService.currentPresence())
				.isEqualTo(new SupportDtos.PresencePayload(false, "07:00–21:00"));
	}

	@Test
	void stompCommandEnforcesCsrfAndRevocationChecksIdenticallyToConnect() {
		String rawToken = "raw-stomp-" + suffix;
		CsrfToken expectedToken = new DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", rawToken);

		Message<byte[]> missingHeader = buildConnectLikeMessage(StompCommand.STOMP, CustomUserDetails.from(customerA), expectedToken, null);
		assertThatThrownBy(() -> channelInterceptor.preSend(missingHeader, dummyChannel))
				.isInstanceOf(AccessDeniedException.class);

		Message<byte[]> wrongHeader = buildConnectLikeMessage(StompCommand.STOMP, CustomUserDetails.from(customerA), expectedToken, "bad-token");
		assertThatThrownBy(() -> channelInterceptor.preSend(wrongHeader, dummyChannel))
				.isInstanceOf(AccessDeniedException.class);

		assertThat(auditLogRepository.findByModuleOrderByCreatedAtDesc("SUPPORT_WS"))
				.filteredOn(log -> "STOMP_CSRF_DENIED".equals(log.getAction())
						&& "stomp:STOMP".equals(log.getTargetRef())
						&& log.getSeverity() == AuditSeverity.WARNING
						&& customerA.getId().equals(log.getActorUserId()))
				.hasSize(2);

		XorCsrfTokenRequestAttributeHandler handler = new XorCsrfTokenRequestAttributeHandler();
		MockHttpServletRequest maskReq = new MockHttpServletRequest();
		handler.handle(maskReq, new MockHttpServletResponse(), () -> expectedToken);
		CsrfToken maskedToken = (CsrfToken) maskReq.getAttribute(CsrfToken.class.getName());
		assertThat(maskedToken).isNotNull();

		CustomUserDetails staleCustomerA = CustomUserDetails.from(customerA);
		Message<byte[]> validStomp = buildConnectLikeMessage(StompCommand.STOMP, staleCustomerA, expectedToken, maskedToken.getToken());
		assertThat(channelInterceptor.preSend(validStomp, dummyChannel)).isSameAs(validStomp);

		authService.setUserLocked(customerA.getId(), true, admin.getId(), admin.getEmail());
		Message<byte[]> revokedStomp = buildConnectLikeMessage(StompCommand.STOMP, staleCustomerA, expectedToken, maskedToken.getToken());
		assertThatThrownBy(() -> channelInterceptor.preSend(revokedStomp, dummyChannel))
				.isInstanceOf(AccessDeniedException.class);

		assertThat(auditLogRepository.findByModuleOrderByCreatedAtDesc("SUPPORT_WS"))
				.filteredOn(log -> "STOMP_SESSION_REVOKED".equals(log.getAction())
						&& log.getSeverity() == AuditSeverity.WARNING
						&& customerA.getId().equals(log.getActorUserId()))
				.isNotEmpty();
	}

	@Test
	void closedAdminSessionNeverRegistersAndClosingDuringRegistrationRollsBackPresence() {
		CustomUserDetails adminDetails = CustomUserDetails.from(admin);
		WebSocketSession alreadyClosed = mock(WebSocketSession.class);
		when(alreadyClosed.getId()).thenReturn("ws-admin-closed-" + suffix);
		when(alreadyClosed.isOpen()).thenReturn(false);
		when(alreadyClosed.getPrincipal()).thenReturn(
				new UsernamePasswordAuthenticationToken(adminDetails, null, adminDetails.getAuthorities()));

		sessionRegistry.registerSession(admin.getId(), alreadyClosed);
		sessionRegistry.activateAdminPresence(alreadyClosed.getId());
		assertThat(supportPresenceService.isAdminOnline()).isFalse();

		// Flip open -> closed right after the initial open check inside activateAdminPresence
		AtomicBoolean openState = new AtomicBoolean(true);
		WebSocketSession closingMidRegister = mock(WebSocketSession.class);
		when(closingMidRegister.getId()).thenReturn("ws-admin-closing-" + suffix);
		when(closingMidRegister.isOpen()).thenReturn(true);
		when(closingMidRegister.getPrincipal()).thenReturn(
				new UsernamePasswordAuthenticationToken(adminDetails, null, adminDetails.getAuthorities()));

		sessionRegistry.registerSession(admin.getId(), closingMidRegister);
		assertThat(supportPresenceService.isAdminOnline()).isFalse();

		when(closingMidRegister.isOpen()).thenAnswer(inv -> openState.getAndSet(false));
		sessionRegistry.activateAdminPresence(closingMidRegister.getId());
		assertThat(supportPresenceService.isAdminOnline()).isFalse();
	}

	@Test
	void adminPresenceActivatesOnlyAfterValidStompConnectCsrfCheck() {
		String rawToken = "raw-adm-csrf-" + suffix;
		CsrfToken expectedToken = new DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", rawToken);
		CustomUserDetails adminDetails = CustomUserDetails.from(admin);
		String wsSessionId = "ws-admin-connect-" + suffix;

		WebSocketSession adminSession = mock(WebSocketSession.class);
		when(adminSession.getId()).thenReturn(wsSessionId);
		when(adminSession.isOpen()).thenReturn(true);
		when(adminSession.getPrincipal()).thenReturn(
				new UsernamePasswordAuthenticationToken(adminDetails, null, adminDetails.getAuthorities()));

		sessionRegistry.registerSession(admin.getId(), adminSession);
		assertThat(supportPresenceService.isAdminOnline()).isFalse();

		// Invalid CSRF CONNECT must keep admin offline
		StompHeaderAccessor badAccessor = StompHeaderAccessor.create(StompCommand.CONNECT);
		badAccessor.setSessionId(wsSessionId);
		badAccessor.setUser(new UsernamePasswordAuthenticationToken(adminDetails, null, adminDetails.getAuthorities()));
		Map<String, Object> attrs = new HashMap<>();
		attrs.put(SupportHandshakeInterceptor.ATTR_CSRF_TOKEN, expectedToken);
		badAccessor.setSessionAttributes(attrs);
		badAccessor.setNativeHeader("X-CSRF-TOKEN", "wrong-token");
		badAccessor.setLeaveMutable(true);
		Message<byte[]> badConnect = MessageBuilder.createMessage(new byte[0], badAccessor.getMessageHeaders());
		assertThatThrownBy(() -> channelInterceptor.preSend(badConnect, dummyChannel))
				.isInstanceOf(AccessDeniedException.class);
		assertThat(supportPresenceService.isAdminOnline()).isFalse();

		// Valid XOR-masked CSRF CONNECT activates admin presence
		XorCsrfTokenRequestAttributeHandler handler = new XorCsrfTokenRequestAttributeHandler();
		MockHttpServletRequest maskReq = new MockHttpServletRequest();
		handler.handle(maskReq, new MockHttpServletResponse(), () -> expectedToken);
		CsrfToken maskedToken = (CsrfToken) maskReq.getAttribute(CsrfToken.class.getName());
		assertThat(maskedToken).isNotNull();

		StompHeaderAccessor goodAccessor = StompHeaderAccessor.create(StompCommand.CONNECT);
		goodAccessor.setSessionId(wsSessionId);
		goodAccessor.setUser(new UsernamePasswordAuthenticationToken(adminDetails, null, adminDetails.getAuthorities()));
		goodAccessor.setSessionAttributes(attrs);
		goodAccessor.setNativeHeader("X-CSRF-TOKEN", maskedToken.getToken());
		goodAccessor.setLeaveMutable(true);
		Message<byte[]> goodConnect = MessageBuilder.createMessage(new byte[0], goodAccessor.getMessageHeaders());
		channelInterceptor.preSend(goodConnect, dummyChannel);
		assertThat(supportPresenceService.isAdminOnline()).isTrue();
	}

	private User saveUser(String fullName, String email, Role role, LocalDateTime now) {
		return userRepository.saveAndFlush(User.builder()
				.fullName(fullName)
				.email(email)
				.passwordHash("$2a$10$abcdefghijklmnopqrstuv")
				.role(role)
				.locked(false)
				.sessionVersion(1)
				.createdAt(now)
				.updatedAt(now)
				.build());
	}

	private Message<byte[]> buildConnectMessage(User user, CsrfToken sessionToken, String headerToken) {
		return buildConnectLikeMessage(StompCommand.CONNECT, CustomUserDetails.from(user), sessionToken, headerToken);
	}

	private Message<byte[]> buildConnectLikeMessage(
			StompCommand command,
			CustomUserDetails details,
			CsrfToken sessionToken,
			String headerToken
	) {
		StompHeaderAccessor accessor = StompHeaderAccessor.create(command);
		accessor.setUser(new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities()));
		Map<String, Object> attrs = new HashMap<>();
		if (sessionToken != null) {
			attrs.put(SupportHandshakeInterceptor.ATTR_CSRF_TOKEN, sessionToken);
		}
		accessor.setSessionAttributes(attrs);
		if (headerToken != null) {
			accessor.setNativeHeader(sessionToken != null ? sessionToken.getHeaderName() : "X-CSRF-TOKEN", headerToken);
		}
		accessor.setLeaveMutable(true);
		return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
	}

	private Message<byte[]> buildSubscribeMessage(User user, String destination) {
		CustomUserDetails details = CustomUserDetails.from(user);
		StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
		accessor.setUser(new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities()));
		accessor.setDestination(destination);
		accessor.setLeaveMutable(true);
		return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
	}

	private Message<byte[]> buildSendMessage(User user, String destination, String jsonPayload) {
		return buildSendMessage(CustomUserDetails.from(user), destination, jsonPayload);
	}

	private Message<byte[]> buildSendMessage(CustomUserDetails details, String destination, String jsonPayload) {
		StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SEND);
		accessor.setUser(new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities()));
		accessor.setDestination(destination);
		accessor.setLeaveMutable(true);
		return MessageBuilder.createMessage(jsonPayload.getBytes(StandardCharsets.UTF_8), accessor.getMessageHeaders());
	}

	private void cleanSupportTables() {
		supportAttachmentRepository.deleteAll();
		supportMessageRepository.deleteAll();
		supportConversationRepository.deleteAll();
	}
}
