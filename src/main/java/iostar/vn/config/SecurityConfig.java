package iostar.vn.config;

import iostar.vn.auth.CustomUserDetails;
import iostar.vn.auth.Role;
import iostar.vn.auth.SafeRedirectUtil;
import iostar.vn.auth.SessionVersionFilter;
import iostar.vn.common.AuditService;
import iostar.vn.common.AuditSeverity;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

	@Bean
	public PasswordEncoder passwordEncoder() {
		return new BCryptPasswordEncoder(12);
	}

	@Bean
	public SecurityFilterChain securityFilterChain(
			HttpSecurity http,
			SessionVersionFilter sessionVersionFilter,
			AuditService auditService,
			Environment environment
	) throws Exception {
		boolean allowH2Console = environment.acceptsProfiles(Profiles.of("test", "h2"));

		http
				.csrf(csrf -> {
					if (allowH2Console) {
						csrf.ignoringRequestMatchers("/payment/vnpay/ipn", "/h2-console/**");
					} else {
						csrf.ignoringRequestMatchers("/payment/vnpay/ipn");
					}
				})
				.headers(headers -> {
					if (allowH2Console) {
						headers.frameOptions(frame -> frame.sameOrigin());
					} else {
						headers.frameOptions(frame -> frame.deny());
					}
					headers.referrerPolicy(ref -> ref.policy(
							ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN));
				})
				.authorizeHttpRequests(auth -> {
					if (allowH2Console) {
						auth.requestMatchers("/h2-console/**").permitAll();
					} else {
						auth.requestMatchers("/h2-console/**").denyAll();
					}
					auth
							.requestMatchers("/admin/**", "/api/admin/**").hasRole("ADMIN")
							.requestMatchers(
									"/thanh-toan/vnpay-return",
									"/thanh-toan/vnpay-sim"
							).permitAll()
							.requestMatchers(
									"/tai-khoan/**",
									"/thanh-toan",
									"/thanh-toan/**",
									"/api/checkout/**",
									"/api/cart/sync/**",
									"/api/reviews/**",
									"/api/complaints/**",
									"/ws/support",
									"/api/support/**"
							).authenticated()
							.requestMatchers(
									"/css/**",
									"/js/**",
									"/images/**",
									"/uploads/**",
									"/favicon.png",
									"/favicon.ico",
									"/webjars/**"
							).permitAll()
							.requestMatchers(
									"/",
									"/san-pham",
									"/san-pham/**",
									"/danh-muc/**",
									"/truy-xuat",
									"/truy-xuat/**",
									"/qr/**",
									"/nong-trai",
									"/nong-trai/**",
									"/flash-sale",
									"/flash-sale/**",
									"/blog",
									"/blog/**",
									"/sitemap.xml",
									"/robots.txt",
									"/gio-hang",
									"/dang-nhap",
									"/dang-ky",
									"/quen-mat-khau",
									"/dat-lai-mat-khau",
									"/payment/vnpay/**",
									"/sandbox/vnpay/**",
									"/api/csrf",
									"/api/catalog/**",
									"/api/products/**",
									"/api/trace/**",
									"/api/shipping/**",
									"/api/vouchers/**",
									"/api/social-share/**",
									"/api/cart/**",
									"/api/blog/**",
									"/error"
							).permitAll()
							.anyRequest().authenticated();
				})
				.formLogin(form -> form
						.loginPage("/dang-nhap")
						.loginProcessingUrl("/dang-nhap")
						.usernameParameter("email")
						.passwordParameter("password")
						.successHandler(roleBasedSuccessHandler())
						.failureHandler(loginFailureHandler(auditService))
						.permitAll()
				)
				.logout(logout -> logout
						.logoutUrl("/dang-xuat")
						.logoutSuccessUrl("/dang-nhap?logout")
						.invalidateHttpSession(true)
						.deleteCookies("JSESSIONID")
						.permitAll()
				)
				.exceptionHandling(ex -> ex
						.authenticationEntryPoint((request, response, authException) -> {
							String contextPath = request.getContextPath();
							if (request.getRequestURI().startsWith(contextPath + "/api/")) {
								writeJsonError(response, HttpServletResponse.SC_UNAUTHORIZED,
										"UNAUTHORIZED", "Vui lòng đăng nhập để tiếp tục");
							} else {
								response.sendRedirect(contextPath + "/dang-nhap");
							}
						})
						.accessDeniedHandler((request, response, accessDeniedException) -> {
							recordAccessDenied(auditService, request.getMethod(), request.getRequestURI());
							String contextPath = request.getContextPath();
							if (request.getRequestURI().startsWith(contextPath + "/api/")) {
								writeJsonError(response, HttpServletResponse.SC_FORBIDDEN,
										"FORBIDDEN", "Bạn không có quyền truy cập tài nguyên này");
							} else {
								response.sendError(HttpServletResponse.SC_FORBIDDEN, "Forbidden");
							}
						})
				)
				.addFilterAfter(sessionVersionFilter, SecurityContextHolderFilter.class);

		return http.build();
	}

	private static AuthenticationSuccessHandler roleBasedSuccessHandler() {
		return (request, response, authentication) -> {
			boolean isAdmin = authentication.getAuthorities().stream()
					.anyMatch(a -> Role.ROLE_ADMIN.name().equals(a.getAuthority()));
			String target = SafeRedirectUtil.sanitizeForRole(request.getParameter("next"), isAdmin);
			response.sendRedirect(request.getContextPath() + target);
		};
	}

	private static AuthenticationFailureHandler loginFailureHandler(AuditService auditService) {
		return (request, response, exception) -> {
			boolean locked = isLockedFailure(exception);
			String email = request.getParameter("email");
			String safeEmail = (email != null && !email.isBlank()) ? email.trim() : "UNKNOWN";
			auditService.record(
					null,
					safeEmail,
					"AUTH",
					"LOGIN_FAIL",
					safeEmail,
					AuditSeverity.WARNING,
					locked ? "Đăng nhập thất bại: tài khoản đang bị khóa" : "Đăng nhập thất bại: sai thông tin xác thực"
			);
			String query = locked ? "?locked" : "?error";
			String safeNext = SafeRedirectUtil.sanitize(request.getParameter("next"));
			if (safeNext != null) {
				query += "&next=" + URLEncoder.encode(safeNext, StandardCharsets.UTF_8);
			}
			response.sendRedirect(request.getContextPath() + "/dang-nhap" + query);
		};
	}

	private static void recordAccessDenied(AuditService auditService, String method, String uri) {
		Long actorId = null;
		String actorEmail = "ANONYMOUS";
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		if (auth != null && auth.getPrincipal() instanceof CustomUserDetails details) {
			actorId = details.getId();
			actorEmail = details.getEmail();
		} else if (auth != null && auth.getName() != null) {
			actorEmail = auth.getName();
		}
		auditService.record(
				actorId,
				actorEmail,
				"AUTH",
				"ACCESS_DENIED",
				uri,
				AuditSeverity.WARNING,
				"Truy cập bị từ chối (403) cho " + method + " " + uri
		);
	}

	private static boolean isLockedFailure(AuthenticationException exception) {
		if (exception instanceof LockedException) {
			return true;
		}
		if (exception instanceof InternalAuthenticationServiceException && exception.getCause() instanceof LockedException) {
			return true;
		}
		return false;
	}

	private static void writeJsonError(HttpServletResponse response, int status, String code, String message)
			throws IOException {
		response.setStatus(status);
		response.setCharacterEncoding(StandardCharsets.UTF_8.name());
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		response.getWriter().write(
				"{\"success\":false,\"code\":\"" + code + "\",\"message\":\"" + message + "\",\"data\":null}"
		);
	}
}
