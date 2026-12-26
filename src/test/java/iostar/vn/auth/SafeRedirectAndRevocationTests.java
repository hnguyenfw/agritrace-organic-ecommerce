package iostar.vn.auth;

import iostar.vn.mail.MailLogRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@RecordApplicationEvents
class SafeRedirectAndRevocationTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private AuthService authService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private PasswordResetTokenRepository passwordResetTokenRepository;

	@Autowired
	private MailLogRepository mailLogRepository;

	@Autowired
	private ApplicationEvents applicationEvents;

	@BeforeEach
	void cleanDatabase() {
		passwordResetTokenRepository.deleteAll();
		mailLogRepository.deleteAll();
		userRepository.deleteAll();
	}

	@Test
	void safeRedirectRejectsOpenRedirectsAndCrossRoleAdminPaths() {
		assertThat(SafeRedirectUtil.sanitize(null)).isNull();
		assertThat(SafeRedirectUtil.sanitize("   ")).isNull();
		assertThat(SafeRedirectUtil.sanitize("san-pham/xoai")).isNull();
		assertThat(SafeRedirectUtil.sanitize("/" + "a".repeat(500))).isNull();
		assertThat(SafeRedirectUtil.sanitize("https://evil.com")).isNull();
		assertThat(SafeRedirectUtil.sanitize("//evil.com/x")).isNull();
		assertThat(SafeRedirectUtil.sanitize("/\\evil.com")).isNull();
		assertThat(SafeRedirectUtil.sanitize("/ok\r\nSet-Cookie:a=1")).isNull();
		assertThat(SafeRedirectUtil.sanitize("/ok\n")).isNull();
		assertThat(SafeRedirectUtil.sanitize("/ok\u0000x")).isNull();
		assertThat(SafeRedirectUtil.sanitize("/dang-nhap?next=/")).isNull();
		assertThat(SafeRedirectUtil.sanitize("/dang-nhap/sub")).isNull();
		assertThat(SafeRedirectUtil.sanitize("/dang-xuat")).isNull();
		assertThat(SafeRedirectUtil.sanitize("/dang-xuat?reason=manual")).isNull();
		assertThat(SafeRedirectUtil.sanitize("/san-pham/xoai?openSupport=1")).isEqualTo("/san-pham/xoai?openSupport=1");
		assertThat(SafeRedirectUtil.sanitizeForRole("/admin/nguoi-dung", false)).isEqualTo("/");
		assertThat(SafeRedirectUtil.sanitizeForRole("/admin?tab=1", false)).isEqualTo("/");
		assertThat(SafeRedirectUtil.sanitizeForRole("/admin", false)).isEqualTo("/");
		assertThat(SafeRedirectUtil.sanitizeForRole("/admin/ho-tro?conversationId=5", true))
				.isEqualTo("/admin/ho-tro?conversationId=5");
		assertThat(SafeRedirectUtil.sanitizeForRole("/admin", true)).isEqualTo("/admin");
		assertThat(SafeRedirectUtil.sanitizeForRole("/san-pham/xoai", true)).isEqualTo("/admin/dashboard");
		assertThat(SafeRedirectUtil.sanitizeForRole("//evil.com", true)).isEqualTo("/admin/dashboard");
		assertThat(SafeRedirectUtil.sanitizeForRole("//evil.com", false)).isEqualTo("/");
	}

	@Test
	void loginPreservesValidNextAcrossFailureAndRedirectsCustomerOnSuccess() throws Exception {
		authService.register("Khách Hàng Next", "next-user@agritrace.vn", "Secret123!", "Secret123!");
		authService.createAdminUser("Admin Next", "next-admin@agritrace.vn", "Admin123!", null, "SYSTEM");

		String validNext = "/truy-xuat/AT-1?openSupport=1";
		String encodedNext = URLEncoder.encode(validNext, StandardCharsets.UTF_8);

		mockMvc.perform(get("/dang-nhap").param("next", validNext))
				.andExpect(status().isOk())
				.andExpect(content().string(org.hamcrest.Matchers.containsString(
						"name=\"next\" value=\"" + validNext + "\"")));

		mockMvc.perform(get("/dang-nhap").param("next", "//evil.com"))
				.andExpect(status().isOk())
				.andExpect(content().string(org.hamcrest.Matchers.not(
						org.hamcrest.Matchers.containsString("name=\"next\""))));

		mockMvc.perform(post("/dang-nhap")
						.with(csrf())
						.param("email", "next-user@agritrace.vn")
						.param("password", "WrongPass!")
						.param("next", validNext))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/dang-nhap?error&next=" + encodedNext));

		mockMvc.perform(post("/dang-nhap")
						.with(csrf())
						.param("email", "next-user@agritrace.vn")
						.param("password", "WrongPass!")
						.param("next", "//evil.com"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/dang-nhap?error"));

		mockMvc.perform(post("/dang-nhap")
						.with(csrf())
						.param("email", "next-user@agritrace.vn")
						.param("password", "Secret123!")
						.param("next", validNext))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl(validNext));

		mockMvc.perform(post("/dang-nhap")
						.with(csrf())
						.param("email", "next-user@agritrace.vn")
						.param("password", "Secret123!")
						.param("next", "//evil.com"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"));

		mockMvc.perform(post("/dang-nhap")
						.with(csrf())
						.param("email", "next-user@agritrace.vn")
						.param("password", "Secret123!")
						.param("next", "/admin/dashboard"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"));

		mockMvc.perform(post("/dang-nhap")
						.with(csrf())
						.param("email", "next-admin@agritrace.vn")
						.param("password", "Admin123!")
						.param("next", "/admin/ho-tro?conversationId=5"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/admin/ho-tro?conversationId=5"));

		mockMvc.perform(post("/dang-nhap")
						.with(csrf())
						.param("email", "next-admin@agritrace.vn")
						.param("password", "Admin123!")
						.param("next", "/san-pham/xoai"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/admin/dashboard"));
	}

	@Test
	void authServicePublishesUserSessionRevokedEventOnLockRoleChangeAndPasswordReset() {
		User user = authService.register("Khách Hàng Revoke", "revoke@agritrace.vn", "Secret123!", "Secret123!");
		User admin = authService.createAdminUser("Admin Revoke", "admin-revoke@agritrace.vn", "Admin123!", null, "SYSTEM");
		UserSessionRevokedEvent expected = new UserSessionRevokedEvent(user.getId());

		authService.setUserLocked(user.getId(), true, admin.getId(), admin.getEmail());
		assertThat(revocationEvents()).containsExactly(expected);

		// Already locked: no change, no duplicate event
		authService.setUserLocked(user.getId(), true, admin.getId(), admin.getEmail());
		assertThat(revocationEvents()).hasSize(1);

		// Unlock: must NOT publish revocation event
		authService.setUserLocked(user.getId(), false, admin.getId(), admin.getEmail());
		assertThat(revocationEvents()).hasSize(1);

		// Role change: publishes event
		authService.changeUserRole(user.getId(), Role.ROLE_ADMIN, admin.getId(), admin.getEmail());
		assertThat(revocationEvents()).hasSize(2).allMatch(expected::equals);

		// Same role: no change, no event
		authService.changeUserRole(user.getId(), Role.ROLE_ADMIN, admin.getId(), admin.getEmail());
		assertThat(revocationEvents()).hasSize(2);

		// Change password: publishes event
		authService.changePassword(user.getId(), "Secret123!", "NewSecret456!");
		assertThat(revocationEvents()).hasSize(3).allMatch(expected::equals);

		// Reset password: publishes event
		String rawToken = authService.createPasswordResetToken(user.getEmail()).orElseThrow();
		authService.resetPassword(rawToken, "ResetSecret789!");
		assertThat(revocationEvents()).hasSize(4).allMatch(expected::equals);
	}

	@Test
	void unauthenticatedRequestsToSupportEndpointsAreRejected() throws Exception {
		mockMvc.perform(get("/api/support/bootstrap"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

		mockMvc.perform(get("/ws/support"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/dang-nhap"));
	}

	private List<UserSessionRevokedEvent> revocationEvents() {
		return applicationEvents.stream(UserSessionRevokedEvent.class).toList();
	}
}
