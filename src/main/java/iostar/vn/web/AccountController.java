package iostar.vn.web;

import iostar.vn.auth.AuthService;
import iostar.vn.auth.CustomUserDetails;
import iostar.vn.auth.User;
import iostar.vn.auth.UserRepository;
import iostar.vn.common.BusinessException;
import iostar.vn.loyalty.SocialShareService;
import iostar.vn.voucher.Voucher;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/tai-khoan")
@RequiredArgsConstructor
public class AccountController {

	private final UserRepository userRepository;
	private final AuthService authService;
	private final SocialShareService socialShareService;

	@GetMapping("/ho-so")
	public String profilePage(@AuthenticationPrincipal CustomUserDetails principal, Model model) {
		User user = userRepository.findById(principal.getId()).orElse(null);
		model.addAttribute("user", user);
		return "storefront/profile";
	}

	@PostMapping("/ho-so")
	public String updateProfile(
			@AuthenticationPrincipal CustomUserDetails principal,
			@RequestParam String fullName,
			@RequestParam(required = false) String phone,
			RedirectAttributes redirectAttributes
	) {
		try {
			authService.updateProfile(principal.getId(), fullName, phone);
			redirectAttributes.addFlashAttribute("successMessage", "Cập nhật hồ sơ thành công.");
		} catch (BusinessException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/tai-khoan/ho-so";
	}

	@PostMapping("/doi-mat-khau")
	public String changePassword(
			@AuthenticationPrincipal CustomUserDetails principal,
			@RequestParam String currentPassword,
			@RequestParam String newPassword,
			@RequestParam String confirmPassword,
			RedirectAttributes redirectAttributes
	) {
		if (!newPassword.equals(confirmPassword)) {
			redirectAttributes.addFlashAttribute("errorMessage", "Mật khẩu mới và xác nhận không khớp.");
			return "redirect:/tai-khoan/ho-so";
		}
		try {
			authService.changePassword(principal.getId(), currentPassword, newPassword);
			redirectAttributes.addFlashAttribute("successMessage",
					"Đổi mật khẩu thành công. Các phiên đăng nhập cũ đã được thu hồi.");
		} catch (BusinessException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/tai-khoan/ho-so";
	}

	@PostMapping("/doi-diem")
	public String redeemPoints(
			@AuthenticationPrincipal CustomUserDetails principal,
			@RequestParam(defaultValue = "TIER_15K") String tier,
			RedirectAttributes redirectAttributes
	) {
		try {
			Voucher voucher = socialShareService.redeemPointsForVoucher(principal.getId(), tier);
			redirectAttributes.addFlashAttribute("redeemedVoucherCode", voucher.getCode());
			redirectAttributes.addFlashAttribute("successMessage",
					"Đổi điểm thành công! Mã Voucher của bạn là: " + voucher.getCode()
							+ " (giảm " + String.format("%,d", voucher.getDiscountValue()).replace(',', '.') + "đ).");
		} catch (BusinessException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/tai-khoan/ho-so";
	}
}
