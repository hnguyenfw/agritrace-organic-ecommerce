package iostar.vn.web;

import iostar.vn.common.BusinessException;
import iostar.vn.settings.SystemSettingsService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.LinkedHashMap;
import java.util.Map;

@Controller
@RequestMapping("/admin/cau-hinh")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminSettingsController {

	private static final Map<String, String> GROUP_LABELS = Map.of(
			"D1", "D1 · Thanh toán VNPay & QueryDR",
			"D2", "D2 · Ngưỡng cận hạn FEFO",
			"D3", "D3 · Múi giờ & Giờ hết hạn chuẩn",
			"D4", "D4 · Kho trung tâm & Vận chuyển nội thành",
			"D5", "D5 · Mẫu Flash Sale cận hạn 1-chạm",
			"D6", "D6 · Đệm an toàn BR-175",
			"LIMIT", "Giới hạn đơn PENDING mỗi tài khoản"
	);

	private final SystemSettingsService systemSettingsService;

	@GetMapping
	public String settings(Model model) {
		systemSettingsService.ensureDefaults();
		model.addAttribute("groupedSettings", systemSettingsService.getAllGrouped());
		model.addAttribute("groupLabels", GROUP_LABELS);
		return "admin/settings";
	}

	@PostMapping
	public String save(
			@RequestParam Map<String, String> allParams,
			RedirectAttributes redirectAttributes
	) {
		Map<String, String> updates = new LinkedHashMap<>();
		for (Map.Entry<String, String> entry : allParams.entrySet()) {
			if (entry.getKey().startsWith("setting_")) {
				updates.put(entry.getKey().substring("setting_".length()), entry.getValue());
			}
		}
		try {
			systemSettingsService.updateSettings(updates, AdminActor.id(), AdminActor.email());
			redirectAttributes.addFlashAttribute("successMessage",
					"Đã lưu cấu hình hệ thống D1–D6 thành công.");
		} catch (BusinessException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/admin/cau-hinh";
	}
}
