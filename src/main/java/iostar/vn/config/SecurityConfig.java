package iostar.vn.config;

import iostar.vn.auth.Role;
import iostar.vn.auth.SessionVersionFilter;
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
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.context.SecurityContextHolderFilter;

import java.io.IOException;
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
									"/api/cart/sync/**"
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
									"/api/cart/**",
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
						.failureHandler(loginFailureHandler())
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
			String target = isAdmin ? "/admin/dashboard" : "/";
			response.sendRedirect(request.getContextPath() + target);
		};
	}

	private static AuthenticationFailureHandler loginFailureHandler() {
		return (request, response, exception) -> {
			String query = isLockedFailure(exception) ? "?locked" : "?error";
			response.sendRedirect(request.getContextPath() + "/dang-nhap" + query);
		};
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
