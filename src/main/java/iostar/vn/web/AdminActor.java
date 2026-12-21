package iostar.vn.web;

import iostar.vn.auth.CustomUserDetails;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

final class AdminActor {

	private AdminActor() {
	}

	static Long id() {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		if (auth != null && auth.getPrincipal() instanceof CustomUserDetails details) {
			return details.getId();
		}
		return null;
	}

	static String email() {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		if (auth != null && auth.getPrincipal() instanceof CustomUserDetails details) {
			return details.getEmail();
		}
		return auth != null ? auth.getName() : "ADMIN";
	}
}
