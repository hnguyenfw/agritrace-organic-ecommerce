package iostar.vn.auth;

import iostar.vn.common.BusinessException;
import iostar.vn.mail.MailLog;
import iostar.vn.mail.MailLogRepository;
import iostar.vn.mail.MailMode;
import iostar.vn.mail.MailService;
import iostar.vn.mail.MailStatus;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.View;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(SecurityAndAuthTests.TestRoutesConfig.class)
class SecurityAndAuthTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private AuthService authService;

	@Autowired
	private MailService mailService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private PasswordResetTokenRepository passwordResetTokenRepository;

	@Autowired
	private MailLogRepository mailLogRepository;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@BeforeEach
	void cleanDatabase() {
		passwordResetTokenRepository.deleteAll();
		mailLogRepository.deleteAll();
		userRepository.deleteAll();
	}

	@Test
	void anonymousGetHomeAndTraceDoesNotCreateHttpSession() throws Exception {
		MvcResult homeResult = mockMvc.perform(get("/"))
				.andExpect(status().isOk())
				.andReturn();
		assertThat(homeResult.getRequest().getSession(false)).isNull();
		assertThat(homeResult.getModelAndView()).isNotNull();
		assertThat(homeResult.getModelAndView().getModel())
				.containsEntry("brandName", "AgriTrace")
				.containsEntry("isAuthenticated", false)
				.containsEntry("isAdmin", false)
				.containsEntry("activePath", "/");

		MvcResult traceResult = mockMvc.perform(get("/truy-xuat"))
				.andExpect(status().isOk())
				.andReturn();
		assertThat(traceResult.getRequest().getSession(false)).isNull();

		MvcResult traceTokenResult = mockMvc.perform(get("/truy-xuat/AT-DEMO-001"))
				.andExpect(status().isOk())
				.andReturn();
		assertThat(traceTokenResult.getRequest().getSession(false)).isNull();
	}

	@Test
	void roleUserReceives403OnAdminPagesAndApis() throws Exception {
		User normalUser = authService.register("Nguyễn Văn A", "user@agritrace.vn", "Secret123!", "Secret123!");
		CustomUserDetails userDetails = CustomUserDetails.from(normalUser);

		mockMvc.perform(get("/admin/dashboard").with(user(userDetails)))
				.andExpect(status().isForbidden());

		mockMvc.perform(get("/api/admin/dashboard/summary").with(user(userDetails)))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		User adminUser = authService.createAdminUser("Quản Trị Viên", "admin@agritrace.vn", "Admin123!", null, "SYSTEM");
		CustomUserDetails adminDetails = CustomUserDetails.from(adminUser);

		mockMvc.perform(get("/admin/dashboard").with(user(adminDetails)))
				.andExpect(status().isOk());

		mockMvc.perform(get("/api/admin/dashboard/summary").with(user(adminDetails)))
				.andExpect(status().isOk());
	}

	@Test
	void lockingUserIncrementsSessionVersionAndInvalidatesExistingSessionOnNextRequest() throws Exception {
		User registered = authService.register("Khách Hàng Khóa", "lockme@agritrace.vn", "Secret123!", "Secret123!");
		User admin = authService.createAdminUser("Admin", "admin2@agritrace.vn", "Admin123!", null, "SYSTEM");
		int initialVersion = registered.getSessionVersion();

		MvcResult loginResult = mockMvc.perform(post("/dang-nhap")
						.with(csrf())
						.param("email", "lockme@agritrace.vn")
						.param("password", "Secret123!"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/"))
				.andReturn();

		MockHttpSession session = (MockHttpSession) loginResult.getRequest().getSession(false);
		assertThat(session).isNotNull();

		// Authenticated request succeeds before locking
		mockMvc.perform(get("/tai-khoan").session(session))
				.andExpect(status().isOk());

		// Admin locks the user
		User lockedUser = authService.setUserLocked(registered.getId(), true, admin.getId(), admin.getEmail());
		assertThat(lockedUser.isLocked()).isTrue();
		assertThat(lockedUser.getSessionVersion()).isEqualTo(initialVersion + 1);

		// Next request with the existing session must invalidate it and redirect to /dang-nhap?locked
		mockMvc.perform(get("/tai-khoan").session(session))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/dang-nhap?locked"));
		assertThat(session.isInvalid()).isTrue();
	}

	@Test
	void passwordResetTokenIsSingleUseAndStoredHashed() throws Exception {
		User registered = authService.register("Trần Thị B", "reset@agritrace.vn", "OldPass123!", "OldPass123!");
		int initialVersion = registered.getSessionVersion();

		Optional<String> maybeToken = authService.createPasswordResetToken("reset@agritrace.vn");
		assertThat(maybeToken).isPresent();
		String rawToken = maybeToken.get();

		String expectedHash = sha256Hex(rawToken);
		assertThat(passwordResetTokenRepository.findByTokenHash(rawToken)).isEmpty();
		PasswordResetToken stored = passwordResetTokenRepository.findByTokenHash(expectedHash).orElseThrow();
		assertThat(stored.getTokenHash()).isEqualTo(expectedHash).isNotEqualTo(rawToken);
		assertThat(stored.isUsed()).isFalse();

		// First reset succeeds and increments sessionVersion
		authService.resetPassword(rawToken, "NewPass456!");
		User updated = userRepository.findById(registered.getId()).orElseThrow();
		assertThat(updated.getSessionVersion()).isEqualTo(initialVersion + 1);
		assertThat(passwordEncoder.matches("NewPass456!", updated.getPasswordHash())).isTrue();

		// Second use must fail
		assertThatThrownBy(() -> authService.resetPassword(rawToken, "AnotherPass789!"))
				.isInstanceOf(BusinessException.class);
	}

	@Test
	void registerValidatesPasswordMatchAndUniqueEmail() {
		assertThatThrownBy(() -> authService.register("Sai Mật Khẩu", "mismatch@agritrace.vn", "Secret123!", "Different123!"))
				.isInstanceOf(BusinessException.class);

		User created = authService.register("Người Dùng Hợp Lệ", "unique@agritrace.vn", "Secret123!", "Secret123!");
		assertThat(created.getRole()).isEqualTo(Role.ROLE_USER);
		assertThat(created.getSessionVersion()).isEqualTo(1);

		assertThatThrownBy(() -> authService.register("Trùng Email", "UNIQUE@agritrace.vn", "Secret123!", "Secret123!"))
				.isInstanceOf(BusinessException.class);
	}

	@Test
	void mailServiceSimulatorPersistsMailLogEntry() {
		MailLog saved = mailService.send("buyer@agritrace.vn", "Đặt lại mật khẩu AgriTrace", "Mã thử nghiệm");

		assertThat(saved.getId()).isNotNull();
		assertThat(saved.getMode()).isEqualTo(MailMode.SIMULATOR);
		assertThat(saved.getStatus()).isEqualTo(MailStatus.LOGGED);
		assertThat(mailLogRepository.findByToEmailIgnoreCaseOrderByCreatedAtDesc("buyer@agritrace.vn"))
				.hasSize(1)
				.first()
				.satisfies(entry -> {
					assertThat(entry.getSubject()).isEqualTo("Đặt lại mật khẩu AgriTrace");
					assertThat(entry.getBody()).isEqualTo("Mã thử nghiệm");
					assertThat(entry.getFromEmail()).isEqualTo("no-reply@agritrace.vn");
				});
	}

	@Test
	void csrfEndpointReturnsTokenAndVnpayIpnIgnoresCsrf() throws Exception {
		mockMvc.perform(get("/api/csrf"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.headerName").isNotEmpty())
				.andExpect(jsonPath("$.parameterName").isNotEmpty())
				.andExpect(jsonPath("$.token").isNotEmpty());

		// VNPay IPN server-to-server callback ignores CSRF
		mockMvc.perform(post("/payment/vnpay/ipn")
						.contentType(MediaType.APPLICATION_FORM_URLENCODED)
						.param("vnp_TxnRef", "TEST001"))
				.andExpect(status().isOk());

		// Unprotected state-changing endpoint still enforces CSRF
		mockMvc.perform(post("/api/trace/test-csrf"))
				.andExpect(status().isForbidden());
	}

	@Test
	void adminLoginRedirectsToDashboard() throws Exception {
		authService.createAdminUser("Admin Login", "admin-login@agritrace.vn", "Admin123!", null, "SYSTEM");

		mockMvc.perform(post("/dang-nhap")
						.with(csrf())
						.param("email", "admin-login@agritrace.vn")
						.param("password", "Admin123!"))
				.andExpect(status().is3xxRedirection())
				.andExpect(redirectedUrl("/admin/dashboard"));
	}

	private static String sha256Hex(String value) throws Exception {
		MessageDigest digest = MessageDigest.getInstance("SHA-256");
		return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
	}

	@TestConfiguration
	static class TestRoutesConfig {

		private static View plainOkView(String body) {
			return (model, request, response) -> {
				response.setStatus(HttpServletResponse.SC_OK);
				response.setContentType("text/plain;charset=UTF-8");
				response.getWriter().write(body);
			};
		}

		@Controller
		static class TestPageController {

			@GetMapping("/")
			View home() {
				return plainOkView("home");
			}

			@GetMapping("/truy-xuat")
			View traceIndex() {
				return plainOkView("trace");
			}

			@GetMapping("/truy-xuat/{qrToken}")
			View traceDetail(@PathVariable String qrToken) {
				return plainOkView("trace:" + qrToken);
			}

			@GetMapping("/tai-khoan")
			View account() {
				return plainOkView("account");
			}

			@GetMapping("/admin/dashboard")
			View adminDashboard() {
				return plainOkView("admin-dashboard");
			}
		}

		@RestController
		static class TestApiController {

			@GetMapping("/api/admin/dashboard/summary")
			@ResponseBody
			String adminSummary() {
				return "{\"ok\":true}";
			}

			@PostMapping("/payment/vnpay/ipn")
			@ResponseBody
			String vnpayIpn() {
				return "{\"RspCode\":\"00\"}";
			}

			@PostMapping("/api/trace/test-csrf")
			@ResponseBody
			String csrfCheck() {
				return "{\"ok\":true}";
			}
		}
	}
}
