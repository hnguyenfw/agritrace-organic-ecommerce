package iostar.vn.config;

import iostar.vn.auth.CustomUserDetails;
import iostar.vn.auth.Role;
import iostar.vn.catalog.CatalogService;
import iostar.vn.catalog.Category;
import iostar.vn.support.SupportConversationRepository;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.util.List;

@ControllerAdvice
@RequiredArgsConstructor
public class GlobalModelAdvice {

	private final CatalogService catalogService;
	private final SupportConversationRepository supportConversationRepository;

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

	@ModelAttribute("adminSupportUnreadCount")
	public long adminSupportUnreadCount(HttpServletRequest request) {
		if (!isAdmin() || request == null) {
			return 0L;
		}
		String uri = request.getRequestURI();
		if (uri == null || !uri.startsWith(request.getContextPath() + "/admin")) {
			return 0L;
		}
		return supportConversationRepository.sumAdminUnreadCount();
	}

	@ModelAttribute("headerCategories")
	public List<Category> headerCategories(HttpServletRequest request) {
		String path = request != null ? request.getRequestURI() : "";
		if (path.startsWith("/api/") || path.startsWith("/admin/")) {
			return List.of();
		}
		return catalogService.listCategories(true);
	}

	@ModelAttribute("_csrfTokenReady")
	public boolean ensureCsrfTokenBeforeResponseCommit(HttpServletRequest request) {
		if (request == null) {
			return false;
		}
		String path = request.getRequestURI();
		if (!requiresEagerCsrfFormSession(path)) {
			return false;
		}
		Object attr = request.getAttribute(CsrfToken.class.getName());
		if (attr instanceof CsrfToken csrfToken) {
			csrfToken.getToken();
			return true;
		}
		return false;
	}

	private boolean requiresEagerCsrfFormSession(String path) {
		if (path == null) {
			return false;
		}
		return "/dang-nhap".equals(path)
				|| "/dang-ky".equals(path)
				|| "/quen-mat-khau".equals(path)
				|| "/dat-lai-mat-khau".equals(path);
	}
}
