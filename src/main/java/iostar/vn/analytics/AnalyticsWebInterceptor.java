package iostar.vn.analytics;

import iostar.vn.auth.CustomUserDetails;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.List;

@Component
@RequiredArgsConstructor
public class AnalyticsWebInterceptor implements HandlerInterceptor {

	private static final List<String> EXCLUDED_PREFIXES = List.of(
			"/admin", "/api", "/css", "/js", "/images", "/uploads",
			"/favicon", "/webjars", "/sitemap.xml", "/robots.txt",
			"/qr", "/ws", "/error", "/h2-console", "/payment", "/sandbox"
	);

	private final AnalyticsTrackingService trackingService;

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
		if (!"GET".equalsIgnoreCase(request.getMethod())) {
			return true;
		}
		String path = request.getRequestURI();
		if (path == null || isExcluded(path)) {
			return true;
		}
		if ("XMLHttpRequest".equalsIgnoreCase(request.getHeader("X-Requested-With"))) {
			return true;
		}
		trackingService.trackPageView(request, response, resolveCurrentUserId());
		return true;
	}

	private static boolean isExcluded(String path) {
		for (String prefix : EXCLUDED_PREFIXES) {
			if (path.startsWith(prefix)) {
				return true;
			}
		}
		return false;
	}

	private static Long resolveCurrentUserId() {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		if (auth != null && auth.getPrincipal() instanceof CustomUserDetails details) {
			return details.getId();
		}
		return null;
	}
}
