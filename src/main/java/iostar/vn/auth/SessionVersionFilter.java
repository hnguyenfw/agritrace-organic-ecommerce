package iostar.vn.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class SessionVersionFilter extends OncePerRequestFilter {

	private final UserRepository userRepository;

	@Override
	protected void doFilterInternal(
			HttpServletRequest request,
			HttpServletResponse response,
			FilterChain filterChain
	) throws ServletException, IOException {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication != null && authentication.getPrincipal() instanceof CustomUserDetails principal) {
			Optional<User> userOpt = userRepository.findById(principal.getId());
			boolean locked = userOpt.map(User::isLocked).orElse(false);
			boolean revoked = userOpt.isEmpty()
					|| locked
					|| userOpt.get().getSessionVersion() != principal.getSessionVersion();

			if (revoked) {
				SecurityContextHolder.clearContext();
				HttpSession session = request.getSession(false);
				if (session != null) {
					session.invalidate();
				}

				String contextPath = request.getContextPath();
				String uri = request.getRequestURI();
				if (uri.startsWith(contextPath + "/api/")) {
					response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
					response.setCharacterEncoding(StandardCharsets.UTF_8.name());
					response.setContentType(MediaType.APPLICATION_JSON_VALUE);
					String code = locked ? "ACCOUNT_LOCKED" : "SESSION_REVOKED";
					String message = locked
							? "Tài khoản của bạn đã bị khóa"
							: "Phiên đăng nhập đã hết hiệu lực, vui lòng đăng nhập lại";
					response.getWriter().write(
							"{\"success\":false,\"code\":\"" + code + "\",\"message\":\"" + message + "\",\"data\":null}"
					);
				} else {
					String query = locked ? "?locked" : "?expired";
					response.sendRedirect(contextPath + "/dang-nhap" + query);
				}
				return;
			}
		}

		filterChain.doFilter(request, response);
	}
}
