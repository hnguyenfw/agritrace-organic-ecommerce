package iostar.vn.support;

import org.springframework.stereotype.Service;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class SupportPresenceService {

	public static final String SUPPORT_HOURS = "07:00–21:00";

	private final Set<String> adminSessionIds = ConcurrentHashMap.newKeySet();
	private final Object transitionLock = new Object();

	public boolean registerAdminSession(String sessionId) {
		if (sessionId == null || sessionId.isBlank()) {
			return false;
		}
		synchronized (transitionLock) {
			boolean wasEmpty = adminSessionIds.isEmpty();
			adminSessionIds.add(sessionId);
			return wasEmpty && !adminSessionIds.isEmpty();
		}
	}

	public boolean unregisterSession(String sessionId) {
		if (sessionId == null || sessionId.isBlank()) {
			return false;
		}
		synchronized (transitionLock) {
			boolean wasNonEmpty = !adminSessionIds.isEmpty();
			adminSessionIds.remove(sessionId);
			return wasNonEmpty && adminSessionIds.isEmpty();
		}
	}

	public boolean isAdminOnline() {
		return !adminSessionIds.isEmpty();
	}

	public SupportDtos.PresencePayload currentPresence() {
		return new SupportDtos.PresencePayload(isAdminOnline(), SUPPORT_HOURS);
	}
}
