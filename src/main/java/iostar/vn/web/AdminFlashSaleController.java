package iostar.vn.web;

import iostar.vn.common.BusinessException;
import iostar.vn.flashsale.FlashSaleCampaign;
import iostar.vn.flashsale.FlashSaleCampaignRepository;
import iostar.vn.flashsale.FlashSaleService;
import iostar.vn.inventory.BatchStatus;
import iostar.vn.inventory.ProductBatch;
import iostar.vn.inventory.ProductBatchRepository;
import iostar.vn.settings.SystemSettingsService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

@Controller
@RequestMapping("/admin/flash-sale")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminFlashSaleController {

	private final FlashSaleService flashSaleService;
	private final FlashSaleCampaignRepository flashSaleCampaignRepository;
	private final ProductBatchRepository productBatchRepository;
	private final SystemSettingsService systemSettingsService;
	private final Clock clock;

	@GetMapping
	@Transactional(readOnly = true)
	public String list(Model model) {
		List<FlashSaleCampaign> campaigns = flashSaleCampaignRepository.findAllWithDetails();
		List<ProductBatch> nearExpiryBatches = productBatchRepository.findAllWithDetails().stream()
				.filter(b -> b.getStatus() == BatchStatus.NEAR_EXPIRY && b.getFreeQty() > 0)
				.toList();

		String startStr = systemSettingsService.getString("D5_TEMPLATE_START_TIME");
		String endStr = systemSettingsService.getString("D5_TEMPLATE_END_TIME");
		int discountPercent = systemSettingsService.getInt("D5_TEMPLATE_DISCOUNT_PERCENT");
		int maxPerUser = systemSettingsService.getInt("D5_TEMPLATE_MAX_QTY_PER_USER");

		LocalDate today = LocalDate.now(clock);
		LocalTime startTime = LocalTime.parse(startStr);
		LocalTime endTime = LocalTime.parse(endStr);
		LocalDateTime defaultStart = today.atTime(startTime);
		LocalDateTime defaultEnd = today.atTime(endTime);
		if (!defaultEnd.isAfter(defaultStart)) {
			defaultEnd = defaultEnd.plusDays(1);
		}

		model.addAttribute("campaigns", campaigns);
		model.addAttribute("nearExpiryBatches", nearExpiryBatches);
		model.addAttribute("d5StartTime", startStr);
		model.addAttribute("d5EndTime", endStr);
		model.addAttribute("d5DiscountPercent", discountPercent);
		model.addAttribute("d5MaxPerUser", maxPerUser);
		model.addAttribute("defaultStart", defaultStart);
		model.addAttribute("defaultEnd", defaultEnd);
		return "admin/flash-sales";
	}

	@PostMapping
	public String create(
			@RequestParam Long batchId,
			@RequestParam(required = false) String title,
			@RequestParam int discountPercent,
			@RequestParam int quotaQty,
			@RequestParam int maxQtyPerUser,
			@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime startAt,
			@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime endAt,
			RedirectAttributes redirectAttributes
	) {
		try {
			FlashSaleCampaign saved = flashSaleService.createCampaign(
					new FlashSaleService.CreateFlashSaleCommand(
							batchId, title, discountPercent, quotaQty, maxQtyPerUser, startAt, endAt
					),
					AdminActor.id(),
					AdminActor.email()
			);
			redirectAttributes.addFlashAttribute("successMessage",
					"Đã tạo chiến dịch Flash Sale: " + saved.getTitle());
		} catch (BusinessException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/admin/flash-sale";
	}

	@PostMapping("/d5-preset")
	public String launchD5Preset(@RequestParam Long batchId, RedirectAttributes redirectAttributes) {
		try {
			FlashSaleCampaign saved = flashSaleService.createFromD5Template(
					batchId, AdminActor.id(), AdminActor.email());
			redirectAttributes.addFlashAttribute("successMessage",
					"Đã kích hoạt mẫu D5 Flash Sale 1-chạm cho lô " + saved.getBatch().getBatchCode()
							+ " (giảm " + saved.getDiscountPercent() + "%).");
		} catch (BusinessException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/admin/flash-sale";
	}

	@PostMapping("/{campaignId}/toggle")
	public String toggle(
			@PathVariable Long campaignId,
			@RequestParam boolean active,
			RedirectAttributes redirectAttributes
	) {
		try {
			FlashSaleCampaign saved = flashSaleService.toggleActive(
					campaignId, active, AdminActor.id(), AdminActor.email());
			redirectAttributes.addFlashAttribute("successMessage",
					(saved.isActive() ? "Đã bật lại " : "Đã tạm dừng ") + "chiến dịch: " + saved.getTitle());
		} catch (BusinessException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/admin/flash-sale";
	}
}
