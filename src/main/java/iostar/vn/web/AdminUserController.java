package iostar.vn.web;

import iostar.vn.auth.AuthService;
import iostar.vn.auth.Role;
import iostar.vn.auth.User;
import iostar.vn.auth.UserRepository;
import iostar.vn.common.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

@Controller
@RequestMapping("/admin/nguoi-dung")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminUserController {

	private final UserRepository userRepository;
	private final AuthService authService;

	@GetMapping
	public String list(Model model) {
		List<User> users = userRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt", "id"));
		model.addAttribute("users", users);
		model.addAttribute("roles", Role.values());
		model.addAttribute("currentActorId", AdminActor.id());
		return "admin/users";
	}

	@PostMapping("/create-admin")
	public String createAdmin(
			@RequestParam String fullName,
			@RequestParam String email,
			@RequestParam String password,
			RedirectAttributes redirectAttributes
	) {
		try {
			User created = authService.createAdminUser(
					fullName, email, password, AdminActor.id(), AdminActor.email());
			redirectAttributes.addFlashAttribute("successMessage",
					"Đã tạo tài khoản quản trị: " + created.getEmail());
		} catch (BusinessException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/admin/nguoi-dung";
	}

	@PostMapping("/{userId}/role")
	public String changeRole(
			@PathVariable Long userId,
			@RequestParam Role role,
			RedirectAttributes redirectAttributes
	) {
		try {
			User updated = authService.changeUserRole(userId, role, AdminActor.id(), AdminActor.email());
			redirectAttributes.addFlashAttribute("successMessage",
					"Đã đổi vai trò " + updated.getEmail() + " sang " + updated.getRole().name());
		} catch (BusinessException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/admin/nguoi-dung";
	}

	@PostMapping("/{userId}/lock")
	public String toggleLock(
			@PathVariable Long userId,
			@RequestParam boolean locked,
			RedirectAttributes redirectAttributes
	) {
		try {
			User updated = authService.setUserLocked(userId, locked, AdminActor.id(), AdminActor.email());
			redirectAttributes.addFlashAttribute("warningMessage",
					(updated.isLocked() ? "Đã khóa tài khoản " : "Đã mở khóa tài khoản ") + updated.getEmail());
		} catch (BusinessException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/admin/nguoi-dung";
	}
}
