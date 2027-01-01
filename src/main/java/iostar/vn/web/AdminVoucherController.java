package iostar.vn.web;

import iostar.vn.voucher.VoucherDiscountType;
import iostar.vn.voucher.VoucherService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDateTime;

@Controller
@RequestMapping("/admin/ma-giam-gia")
@RequiredArgsConstructor
public class AdminVoucherController {

	private final VoucherService voucherService;

	@GetMapping
	public String listPage(Model model) {
		model.addAttribute("vouchers", voucherService.listAllForAdmin());
		model.addAttribute("discountTypes", VoucherDiscountType.values());
		return "admin/vouchers";
	}

	@PostMapping
	public String create(
			@RequestParam String code,
			@RequestParam(required = false) String description,
			@RequestParam VoucherDiscountType discountType,
			@RequestParam long discountValue,
			@RequestParam(required = false) Long maxDiscountVnd,
			@RequestParam(defaultValue = "0") long minSubtotalVnd,
			@RequestParam(defaultValue = "100") int totalQuota,
			@RequestParam(defaultValue = "1") int maxPerUser,
			@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime startAt,
			@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime endAt,
			RedirectAttributes redirectAttributes
	) {
		try {
			voucherService.createVoucher(
					code, description, discountType, discountValue,
					maxDiscountVnd, minSubtotalVnd, totalQuota, maxPerUser, startAt, endAt);
			redirectAttributes.addFlashAttribute("successMessage", "Đã tạo mã giảm giá " + code.trim().toUpperCase());
		} catch (Exception ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/admin/ma-giam-gia";
	}

	@PostMapping("/{id}/toggle")
	public String toggle(@PathVariable Long id, RedirectAttributes redirectAttributes) {
		voucherService.toggleActive(id);
		redirectAttributes.addFlashAttribute("successMessage", "Đã cập nhật trạng thái mã giảm giá.");
		return "redirect:/admin/ma-giam-gia";
	}
}
