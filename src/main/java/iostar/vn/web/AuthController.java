package iostar.vn.web;

import iostar.vn.auth.AuthService;
import iostar.vn.auth.SafeRedirectUtil;
import iostar.vn.common.BusinessException;
import iostar.vn.config.HybridProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Optional;

@Controller
@RequiredArgsConstructor
public class AuthController {

	private final AuthService authService;
	private final HybridProperties hybridProperties;

	@GetMapping("/dang-nhap")
	public String loginPage(@RequestParam(required = false) String next, Model model) {
		model.addAttribute("nextUrl", SafeRedirectUtil.sanitize(next));
		return "storefront/login";
	}

	@GetMapping("/dang-ky")
	public String registerPage() {
		return "storefront/register";
	}

	@PostMapping("/dang-ky")
	public String register(
			@RequestParam String fullName,
			@RequestParam String email,
			@RequestParam String password,
			@RequestParam String confirmPassword,
			RedirectAttributes redirectAttributes,
			Model model
	) {
		try {
			authService.register(fullName, email, password, confirmPassword);
			redirectAttributes.addFlashAttribute("successMessage",
					"Đăng ký thành công! Vui lòng đăng nhập để bắt đầu mua sắm.");
			return "redirect:/dang-nhap";
		} catch (BusinessException ex) {
			model.addAttribute("errorMessage", ex.getMessage());
			model.addAttribute("fullName", fullName);
			model.addAttribute("email", email);
			return "storefront/register";
		}
	}

	@GetMapping("/quen-mat-khau")
	public String forgotPasswordPage() {
		return "storefront/forgot-password";
	}

	@PostMapping("/quen-mat-khau")
	public String forgotPassword(
			@RequestParam String email,
			Model model
	) {
		Optional<String> rawToken = authService.createPasswordResetToken(email);
		boolean simulatorMode = "simulator".equalsIgnoreCase(hybridProperties.getMail().getMode());

		model.addAttribute("submitted", true);
		model.addAttribute("submittedEmail", email);
		if (simulatorMode && rawToken.isPresent()) {
			String baseUrl = hybridProperties.getBaseUrl().replaceAll("/+$", "");
			model.addAttribute("demoResetUrl", baseUrl + "/dat-lai-mat-khau?token=" + rawToken.get());
		}
		return "storefront/forgot-password";
	}

	@GetMapping("/dat-lai-mat-khau")
	public String resetPasswordPage(@RequestParam(required = false) String token, Model model) {
		model.addAttribute("token", token);
		return "storefront/reset-password";
	}

	@PostMapping("/dat-lai-mat-khau")
	public String resetPassword(
			@RequestParam String token,
			@RequestParam String newPassword,
			@RequestParam String confirmPassword,
			RedirectAttributes redirectAttributes,
			Model model
	) {
		if (!newPassword.equals(confirmPassword)) {
			model.addAttribute("token", token);
			model.addAttribute("errorMessage", "Mật khẩu xác nhận không khớp.");
			return "storefront/reset-password";
		}
		try {
			authService.resetPassword(token, newPassword);
			redirectAttributes.addFlashAttribute("successMessage",
					"Đặt lại mật khẩu thành công. Vui lòng đăng nhập bằng mật khẩu mới.");
			return "redirect:/dang-nhap";
		} catch (BusinessException ex) {
			model.addAttribute("token", token);
			model.addAttribute("errorMessage", ex.getMessage());
			return "storefront/reset-password";
		}
	}
}
