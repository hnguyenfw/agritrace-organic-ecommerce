package iostar.vn.support;

import iostar.vn.auth.CustomUserDetails;
import iostar.vn.auth.Role;
import iostar.vn.auth.UserSessionRevokedEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Lazy;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.WebSocketHandlerDecorator;
import org.springframework.web.socket.handler.WebSocketHandlerDecoratorFactory;

import java.io.IOException;
import java.security.Principal;
import java.util.concurrent.ConcurrentHashMap;

@Component
@Slf4j
public class SupportWebSocketSessionRegistry implements WebSocketHandlerDecoratorFactory {

	private static final String PRESENCE_TOPIC = "/topic/support/presence";

	private final SupportPresenceService presenceService;
	private final ObjectProvider<SimpMessagingTemplate> messagingTemplateProvider;
	private final ConcurrentHashMap<Long, ConcurrentHashMap<String, WebSocketSession>> sessionsByUserId = new ConcurrentHashMap<>();
	private final ConcurrentHashMap<String, Long> sessionToUserId = new ConcurrentHashMap<>();

	public SupportWebSocketSessionRegistry(
			SupportPresenceService presenceService,
			@Lazy ObjectProvider<SimpMessagingTemplate> messagingTemplateProvider
	) {
		this.presenceService = presenceService;
		this.messagingTemplateProvider = messagingTemplateProvider;
	}

	@Override
	public WebSocketHandler decorate(WebSocketHandler handler) {
		return new WebSocketHandlerDecorator(handler) {
			@Override
			public void afterConnectionEstablished(WebSocketSession session) throws Exception {
				super.afterConnectionEstablished(session);
				CustomUserDetails principal = extractPrincipal(session.getPrincipal());
				if (principal != null && principal.getId() != null) {
					registerSession(principal.getId(), session);
				}
			}

			@Override
			public void afterConnectionClosed(WebSocketSession session, CloseStatus closeStatus) throws Exception {
				try {
					super.afterConnectionClosed(session, closeStatus);
				} finally {
					unregisterSession(session);
				}
			}

			@Override
			public void handleTransportError(WebSocketSession session, Throwable exception) throws Exception {
				try {
					super.handleTransportError(session, exception);
				} finally {
					if (!session.isOpen()) {
						unregisterSession(session);
					}
				}
			}
		};
	}

	public void registerSession(Long userId, WebSocketSession session) {
		if (userId == null || session == null || session.getId() == null) {
			return;
		}
		String sessionId = session.getId();
		sessionsByUserId.compute(userId, (key, existing) -> {
			ConcurrentHashMap<String, WebSocketSession> map = existing != null ? existing : new ConcurrentHashMap<>();
			map.put(sessionId, session);
			return map;
		});
		sessionToUserId.put(sessionId, userId);

		CustomUserDetails principal = extractPrincipal(session.getPrincipal());
		if (principal != null && principal.getRole() == Role.ROLE_ADMIN) {
			if (presenceService.registerAdminSession(sessionId)) {
				broadcastPresence();
			}
		}
	}

	public void unregisterSession(WebSocketSession session) {
		if (session == null || session.getId() == null) {
			return;
		}
		String sessionId = session.getId();
		Long userId = sessionToUserId.remove(sessionId);
		if (userId != null) {
			sessionsByUserId.computeIfPresent(userId, (key, map) -> {
				map.remove(sessionId);
				return map.isEmpty() ? null : map;
			});
		}
		if (presenceService.unregisterSession(sessionId)) {
			broadcastPresence();
		}
	}

	public void closeSessionsForUser(Long userId, CloseStatus status) {
		if (userId == null) {
			return;
		}
		ConcurrentHashMap<String, WebSocketSession> removed = sessionsByUserId.remove(userId);
		if (removed == null || removed.isEmpty()) {
			return;
		}

		CloseStatus effectiveStatus = status != null ? status : CloseStatus.POLICY_VIOLATION;
		boolean presenceChanged = false;
		for (WebSocketSession session : removed.values()) {
			String sessionId = session.getId();
			if (sessionId != null) {
				sessionToUserId.remove(sessionId);
				if (presenceService.unregisterSession(sessionId)) {
					presenceChanged = true;
				}
			}
			try {
				if (session.isOpen()) {
					session.close(effectiveStatus);
				}
			} catch (IOException ex) {
				log.debug("Failed to close WebSocket session {} for user {}: {}", sessionId, userId, ex.getMessage());
			}
		}

		if (presenceChanged) {
			broadcastPresence();
		}
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
	public void onUserSessionRevoked(UserSessionRevokedEvent event) {
		if (event != null && event.userId() != null) {
			closeSessionsForUser(event.userId(), CloseStatus.POLICY_VIOLATION);
		}
	}

	private void broadcastPresence() {
		SimpMessagingTemplate template = messagingTemplateProvider.getIfAvailable();
		if (template == null) {
			return;
		}
		try {
			template.convertAndSend(PRESENCE_TOPIC, presenceService.currentPresence());
		} catch (Exception ex) {
			log.warn("Failed to broadcast support presence update: {}", ex.getMessage());
		}
	}

	private static CustomUserDetails extractPrincipal(Principal principal) {
		if (principal instanceof Authentication auth && auth.getPrincipal() instanceof CustomUserDetails details) {
			return details;
		}
		return null;
	}
}
