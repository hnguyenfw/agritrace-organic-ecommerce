package iostar.vn.config;

import iostar.vn.auth.CustomUserDetails;
import iostar.vn.auth.Role;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

@ControllerAdvice
public class GlobalModelAdvice {

	@ModelAttribute("currentUser")
	public CustomUserDetails currentUser() {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		if (auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof CustomUserDetails details) {
			return details;
		}
		return null;
	}

	@ModelAttribute("isAuthenticated")
	public boolean isAuthenticated() {
		return currentUser() != null;
	}

	@ModelAttribute("isAdmin")
	public boolean isAdmin() {
		CustomUserDetails user = currentUser();
		return user != null && user.getRole() == Role.ROLE_ADMIN;
	}

	@ModelAttribute("activePath")
	public String activePath(HttpServletRequest request) {
		return request != null ? request.getRequestURI() : "";
	}

	@ModelAttribute("brandName")
	public String brandName() {
		return "AgriTrace";
	}
}
