package iostar.vn.support;

import iostar.vn.auth.CustomUserDetails;
import iostar.vn.auth.Role;
import iostar.vn.auth.User;
import iostar.vn.auth.UserRepository;
import iostar.vn.common.AuditService;
import iostar.vn.common.AuditSeverity;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Lazy;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.security.Principal;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;

@Component
public class SupportStompChannelInterceptor implements ChannelInterceptor {

	private static final String AUDIT_MODULE = "SUPPORT_WS";
	private static final String ERROR_QUEUE = "/queue/support/errors";
	private static final Set<String> USER_SUBSCRIBE_DESTINATIONS = Set.of(
			"/user/queue/support",
			"/user/queue/support/errors",
			"/topic/support/presence"
	);
	private static final Set<String> ADMIN_SUBSCRIBE_DESTINATIONS = Set.of(
			"/topic/admin/support",
			"/user/queue/support",
			"/user/queue/support/errors",
			"/topic/support/presence"
	);
	private static final Set<String> ALLOWED_SEND_DESTINATIONS = Set.of(
			"/app/support/send",
			"/app/support/read"
	);

	private final SupportCsrfValidator csrfValidator;
	private final SupportWebSocketSessionRegistry sessionRegistry;
	private final UserRepository userRepository;
	private final SupportConversationRepository supportConversationRepository;
	private final AuditService auditService;
	private final JsonMapper jsonMapper;
	private final ObjectProvider<SimpMessagingTemplate> messagingTemplateProvider;

	public SupportStompChannelInterceptor(
			SupportCsrfValidator csrfValidator,
			SupportWebSocketSessionRegistry sessionRegistry,
			UserRepository userRepository,
			SupportConversationRepository supportConversationRepository,
			AuditService auditService,
			JsonMapper jsonMapper,
			@Lazy ObjectProvider<SimpMessagingTemplate> messagingTemplateProvider
	) {
		this.csrfValidator = csrfValidator;
		this.sessionRegistry = sessionRegistry;
		this.userRepository = userRepository;
		this.supportConversationRepository = supportConversationRepository;
		this.auditService = auditService;
		this.jsonMapper = jsonMapper;
		this.messagingTemplateProvider = messagingTemplateProvider;
	}

	@Override
	public Message<?> preSend(Message<?> message, MessageChannel channel) {
		StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
		if (accessor == null || accessor.getCommand() == null) {
			return message;
		}

		StompCommand command = accessor.getCommand();
		if (command != StompCommand.CONNECT
				&& command != StompCommand.STOMP
				&& command != StompCommand.SUBSCRIBE
				&& command != StompCommand.SEND) {
			return message;
		}

		CustomUserDetails principal = extractPrincipal(accessor.getUser());
		if (principal == null || principal.getId() == null) {
			auditService.record(
					null,
					"ANONYMOUS",
					AUDIT_MODULE,
					"STOMP_UNAUTHENTICATED",
					"stomp:" + command,
					AuditSeverity.WARNING,
					"Từ chối frame STOMP chưa xác thực: " + command
			);
			throw new AccessDeniedException("Vui lòng đăng nhập để sử dụng hỗ trợ trực tuyến");
		}

		User user = userRepository.findById(principal.getId()).orElse(null);
		if (user == null || user.isLocked() || user.getSessionVersion() != principal.getSessionVersion()) {
			auditService.record(
					principal.getId(),
					principal.getEmail(),
					AUDIT_MODULE,
					"STOMP_SESSION_REVOKED",
					"user:" + principal.getId(),
					AuditSeverity.WARNING,
					"Chặn frame " + command + " do tài khoản bị khóa hoặc phiên đã bị thu hồi"
			);
			sessionRegistry.closeSessionsForUser(principal.getId(), CloseStatus.POLICY_VIOLATION);
			throw new AccessDeniedException("Phiên đăng nhập đã hết hiệu lực");
		}

		switch (command) {
			case CONNECT, STOMP -> {
				validateCsrf(accessor, principal);
				if (user.getRole() == Role.ROLE_ADMIN && accessor.getSessionId() != null) {
					sessionRegistry.activateAdminPresence(accessor.getSessionId());
				}
			}
			case SUBSCRIBE -> validateSubscribe(accessor, principal, user.getRole());
			case SEND -> validateSend(accessor, message, principal, user.getRole());
			default -> {
				// No-op
			}
		}

		return message;
	}

	private void validateCsrf(StompHeaderAccessor accessor, CustomUserDetails principal) {
		Map<String, Object> sessionAttrs = accessor.getSessionAttributes();
		CsrfToken expectedToken = null;
		if (sessionAttrs != null && sessionAttrs.get(SupportHandshakeInterceptor.ATTR_CSRF_TOKEN) instanceof CsrfToken token) {
			expectedToken = token;
		}

		String headerName = expectedToken != null && expectedToken.getHeaderName() != null
				? expectedToken.getHeaderName()
				: "X-CSRF-TOKEN";
		String providedToken = findNativeHeaderIgnoreCase(accessor, headerName);
		if (!csrfValidator.isValid(expectedToken, providedToken)) {
			auditService.record(
					principal.getId(),
					principal.getEmail(),
					AUDIT_MODULE,
					"STOMP_CSRF_DENIED",
					"stomp:" + accessor.getCommand(),
					AuditSeverity.WARNING,
					"Thiếu hoặc sai CSRF token khi kết nối STOMP"
			);
			throw new AccessDeniedException("CSRF token không hợp lệ");
		}
	}

	private void validateSubscribe(StompHeaderAccessor accessor, CustomUserDetails principal, Role role) {
		String destination = accessor.getDestination();
		Set<String> allowlist = role == Role.ROLE_ADMIN
				? ADMIN_SUBSCRIBE_DESTINATIONS
				: USER_SUBSCRIBE_DESTINATIONS;
		if (destination == null || !allowlist.contains(destination)) {
			auditService.record(
					principal.getId(),
					principal.getEmail(),
					AUDIT_MODULE,
					"STOMP_SUBSCRIBE_DENIED",
					destination,
					AuditSeverity.WARNING,
					"Từ chối SUBSCRIBE kênh trái phép bởi " + role
			);
			throw new AccessDeniedException("Không có quyền đăng ký kênh này");
		}
	}

	private void validateSend(
			StompHeaderAccessor accessor,
			Message<?> message,
			CustomUserDetails principal,
			Role role
	) {
		String destination = accessor.getDestination();
		if (destination == null || !ALLOWED_SEND_DESTINATIONS.contains(destination)) {
			auditService.record(
					principal.getId(),
					principal.getEmail(),
					AUDIT_MODULE,
					"STOMP_SEND_DENIED",
					destination,
					AuditSeverity.WARNING,
					"Từ chối SEND tới đích không hợp lệ"
			);
			throw new AccessDeniedException("Đích gửi tin không được phép");
		}

		if (role != Role.ROLE_ADMIN) {
			Long conversationId = parseConversationId(message.getPayload());
			if (conversationId == null
					|| conversationId <= 0L
					|| !supportConversationRepository.existsByIdAndCustomerId(conversationId, principal.getId())) {
				auditService.record(
						principal.getId(),
						principal.getEmail(),
						AUDIT_MODULE,
						"STOMP_IDOR_DENIED",
						"conversation:" + conversationId,
						AuditSeverity.WARNING,
						"Từ chối SEND tới hội thoại không thuộc quyền sở hữu trên " + destination
				);
				try {
					SimpMessagingTemplate template = messagingTemplateProvider.getIfAvailable();
					if (template != null && principal.getEmail() != null) {
						template.convertAndSendToUser(
								principal.getEmail(),
								ERROR_QUEUE,
								new SupportDtos.StompErrorPayload(
										"FORBIDDEN",
										"Bạn không có quyền truy cập hội thoại này",
										conversationId
								)
						);
					}
				} catch (Exception ignored) {
					// Fail-closed: always throw AccessDeniedException below
				}
				throw new AccessDeniedException("Bạn không có quyền truy cập hội thoại này");
			}
		}
	}

	private Long parseConversationId(Object payload) {
		try {
			JsonNode root;
			if (payload instanceof byte[] bytes) {
				root = jsonMapper.readTree(bytes);
			} else if (payload instanceof String text) {
				root = jsonMapper.readTree(text);
			} else {
				return null;
			}
			JsonNode convNode = root != null ? root.get("conversationId") : null;
			if (convNode == null || convNode.isNull() || !convNode.isIntegralNumber()) {
				return null;
			}
			OptionalLong idOpt = convNode.asLongOpt();
			return idOpt.isPresent() ? idOpt.getAsLong() : null;
		} catch (JacksonException ex) {
			return null;
		}
	}

	private static String findNativeHeaderIgnoreCase(StompHeaderAccessor accessor, String headerName) {
		String exact = accessor.getFirstNativeHeader(headerName);
		if (exact != null) {
			return exact;
		}
		Map<String, List<String>> nativeHeaders = accessor.toNativeHeaderMap();
		for (Map.Entry<String, List<String>> entry : nativeHeaders.entrySet()) {
			if (headerName.equalsIgnoreCase(entry.getKey()) && entry.getValue() != null && !entry.getValue().isEmpty()) {
				return entry.getValue().get(0);
			}
		}
		return null;
	}

	private static CustomUserDetails extractPrincipal(Principal principal) {
		if (principal instanceof Authentication auth && auth.getPrincipal() instanceof CustomUserDetails details) {
			return details;
		}
		return null;
	}
}
