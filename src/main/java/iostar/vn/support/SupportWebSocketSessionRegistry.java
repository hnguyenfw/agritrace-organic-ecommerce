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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
@Slf4j
public class SupportWebSocketSessionRegistry implements WebSocketHandlerDecoratorFactory {

	private static final String PRESENCE_TOPIC = "/topic/support/presence";

	private final SupportPresenceService presenceService;
	private final ObjectProvider<SimpMessagingTemplate> messagingTemplateProvider;
	private final Object registryLock = new Object();
	private final Map<Long, Map<String, WebSocketSession>> sessionsByUserId = new HashMap<>();
	private final Map<String, Long> sessionToUserId = new HashMap<>();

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
		synchronized (registryLock) {
			if (!session.isOpen()) {
				return;
			}
			sessionsByUserId.computeIfAbsent(userId, ignored -> new HashMap<>())
					.put(sessionId, session);
			sessionToUserId.put(sessionId, userId);

			if (!session.isOpen()) {
				removeSessionLocked(sessionId);
			}
		}
	}

	public void activateAdminPresence(String sessionId) {
		if (sessionId == null || sessionId.isBlank()) {
			return;
		}
		boolean becameOnline = false;
		synchronized (registryLock) {
			Long userId = sessionToUserId.get(sessionId);
			if (userId == null) {
				return;
			}
			Map<String, WebSocketSession> userSessions = sessionsByUserId.get(userId);
			WebSocketSession session = userSessions != null ? userSessions.get(sessionId) : null;
			if (session == null || !session.isOpen()) {
				removeSessionLocked(sessionId);
				return;
			}
			CustomUserDetails principal = extractPrincipal(session.getPrincipal());
			if (principal == null || principal.getRole() != Role.ROLE_ADMIN) {
				return;
			}
			becameOnline = presenceService.registerAdminSession(sessionId);
			if (!session.isOpen()) {
				removeSessionLocked(sessionId);
				if (presenceService.unregisterSession(sessionId)) {
					becameOnline = false;
				}
			}
		}
		if (becameOnline) {
			broadcastPresence();
		}
	}

	public void unregisterSession(WebSocketSession session) {
		if (session == null || session.getId() == null) {
			return;
		}
		String sessionId = session.getId();
		boolean becameOffline;
		synchronized (registryLock) {
			removeSessionLocked(sessionId);
			becameOffline = presenceService.unregisterSession(sessionId);
		}
		if (becameOffline) {
			broadcastPresence();
		}
	}

	public void closeSessionsForUser(Long userId, CloseStatus status) {
		if (userId == null) {
			return;
		}
		List<WebSocketSession> toClose;
		boolean becameOffline = false;
		synchronized (registryLock) {
			Map<String, WebSocketSession> removed = sessionsByUserId.remove(userId);
			if (removed == null || removed.isEmpty()) {
				return;
			}
			toClose = new ArrayList<>(removed.values());
			for (WebSocketSession session : toClose) {
				String sessionId = session.getId();
				if (sessionId != null) {
					sessionToUserId.remove(sessionId);
					if (presenceService.unregisterSession(sessionId)) {
						becameOffline = true;
					}
				}
			}
		}

		CloseStatus effectiveStatus = status != null ? status : CloseStatus.POLICY_VIOLATION;
		for (WebSocketSession session : toClose) {
			try {
				if (session.isOpen()) {
					session.close(effectiveStatus);
				}
			} catch (IOException ex) {
				log.debug("Failed to close WebSocket session {} for user {}: {}", session.getId(), userId, ex.getMessage());
			}
		}

		if (becameOffline) {
			broadcastPresence();
		}
	}

	private void removeSessionLocked(String sessionId) {
		Long userId = sessionToUserId.remove(sessionId);
		if (userId != null) {
			Map<String, WebSocketSession> userSessions = sessionsByUserId.get(userId);
			if (userSessions != null) {
				userSessions.remove(sessionId);
				if (userSessions.isEmpty()) {
					sessionsByUserId.remove(userId);
				}
			}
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
