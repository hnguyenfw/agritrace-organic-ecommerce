package iostar.vn.web;

import iostar.vn.catalog.ProductSku;
import iostar.vn.catalog.ProductSkuRepository;
import iostar.vn.common.BusinessException;
import iostar.vn.farm.FarmService;
import iostar.vn.inventory.AdjustmentReason;
import iostar.vn.inventory.CultivationLog;
import iostar.vn.inventory.CultivationLogRepository;
import iostar.vn.inventory.CultivationStage;
import iostar.vn.inventory.InventoryAdjustmentRepository;
import iostar.vn.inventory.InventoryService;
import iostar.vn.inventory.ProductBatch;
import iostar.vn.inventory.ProductBatchRepository;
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
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

@Controller
@RequestMapping("/admin/lo-hang")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminBatchController {

	private static final Set<String> VALID_TABS = Set.of("batches", "timeline", "qr", "adjustments");

	private final InventoryService inventoryService;
	private final ProductBatchRepository productBatchRepository;
	private final CultivationLogRepository cultivationLogRepository;
	private final InventoryAdjustmentRepository inventoryAdjustmentRepository;
	private final FarmService farmService;
	private final ProductSkuRepository productSkuRepository;
	private final Clock clock;

	@GetMapping
	@Transactional(readOnly = true)
	public String page(
			@RequestParam(defaultValue = "batches") String tab,
			@RequestParam(required = false) Long batchId,
			@RequestParam(required = false) Long editBatchId,
			Model model
	) {
		String activeTab = VALID_TABS.contains(tab) ? tab : "batches";
		List<ProductBatch> batches = productBatchRepository.findAllWithDetails();
		Long effectiveBatchId = batchId;
		if (effectiveBatchId == null && !batches.isEmpty()) {
			effectiveBatchId = batches.get(0).getId();
		}
		final Long selectedBatchId = effectiveBatchId;

		ProductBatch selectedBatch = selectedBatchId != null
				? batches.stream().filter(b -> b.getId().equals(selectedBatchId)).findFirst().orElse(null)
				: null;
		ProductBatch editingBatch = editBatchId != null
				? batches.stream().filter(b -> b.getId().equals(editBatchId)).findFirst().orElse(null)
				: null;

		List<CultivationLog> logs = selectedBatch != null
				? cultivationLogRepository.findByBatchIdOrderByActivityDateAscLogGroupIdAscVersionAsc(selectedBatch.getId())
				: List.of();

		List<ProductSku> skus = productSkuRepository.findAll();
		skus.forEach(s -> s.getProduct().getName());

		model.addAttribute("activeTab", activeTab);
		model.addAttribute("batches", batches);
		model.addAttribute("selectedBatch", selectedBatch);
		model.addAttribute("editingBatch", editingBatch);
		model.addAttribute("farms", farmService.listFarms(false));
		model.addAttribute("skus", skus);
		model.addAttribute("stages", CultivationStage.values());
		model.addAttribute("logs", logs);
		model.addAttribute("adjustments", inventoryAdjustmentRepository.findAllByOrderByCreatedAtDescIdDesc());
		model.addAttribute("adjustmentReasons", AdjustmentReason.values());
		model.addAttribute("today", LocalDate.now(clock));
		return "admin/batches";
	}

	@PostMapping
	public String saveBatch(
			@RequestParam(required = false) Long id,
			@RequestParam(required = false) String batchCode,
			@RequestParam Long farmId,
			@RequestParam Long skuId,
			@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate harvestDate,
			@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate expiryDate,
			@RequestParam(required = false, defaultValue = "1") int receivedQty,
			@RequestParam(required = false) String note,
			RedirectAttributes redirectAttributes
	) {
		try {
			// Task 4 deferred note: ALWAYS pass null for dataSourceLabel so it remains fixed to
			// "Thông tin do AgriTrace ghi nhận" without exposing free-text override on Admin forms.
			if (id == null) {
				ProductBatch created = inventoryService.createBatch(
						new InventoryService.CreateBatchCommand(
								batchCode, farmId, skuId, harvestDate, expiryDate, receivedQty, null, note
						),
						AdminActor.id(),
						AdminActor.email()
				);
				redirectAttributes.addFlashAttribute("successMessage",
						"Đã nhập lô hàng " + created.getBatchCode() + " và sinh mã QR thành công.");
			} else {
				ProductBatch updated = inventoryService.updateBatch(
						id,
						new InventoryService.UpdateBatchCommand(farmId, skuId, harvestDate, expiryDate, note),
						AdminActor.id(),
						AdminActor.email()
				);
				redirectAttributes.addFlashAttribute("successMessage",
						"Đã cập nhật lô hàng " + updated.getBatchCode());
			}
		} catch (BusinessException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/admin/lo-hang?tab=batches";
	}

	@PostMapping("/{batchId}/recall")
	public String recallBatch(
			@PathVariable Long batchId,
			@RequestParam String reason,
			RedirectAttributes redirectAttributes
	) {
		try {
			ProductBatch recalled = inventoryService.markBatchRecalled(
					batchId, reason, AdminActor.id(), AdminActor.email());
			redirectAttributes.addFlashAttribute("warningMessage",
					"Đã đánh dấu thu hồi khẩn cấp lô " + recalled.getBatchCode());
		} catch (BusinessException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/admin/lo-hang?tab=batches";
	}

	@PostMapping("/timeline")
	public String appendTimeline(
			@RequestParam Long batchId,
			@RequestParam CultivationStage stage,
			@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate activityDate,
			@RequestParam String description,
			@RequestParam(required = false) MultipartFile evidence,
			RedirectAttributes redirectAttributes
	) {
		try {
			inventoryService.appendCultivationLog(
					new InventoryService.AppendLogCommand(batchId, stage, activityDate, description, null),
					evidence,
					AdminActor.id(),
					AdminActor.email()
			);
			redirectAttributes.addFlashAttribute("successMessage",
					"Đã ghi nối tiếp mốc nhật ký canh tác (append-only).");
		} catch (BusinessException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/admin/lo-hang?tab=timeline&batchId=" + batchId;
	}

	@PostMapping("/timeline/{previousLogId}/correct")
	public String correctTimeline(
			@PathVariable Long previousLogId,
			@RequestParam Long batchId,
			@RequestParam CultivationStage stage,
			@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate activityDate,
			@RequestParam String description,
			@RequestParam(required = false) String correctionReason,
			@RequestParam(required = false) MultipartFile evidence,
			RedirectAttributes redirectAttributes
	) {
		try {
			inventoryService.correctCultivationLog(
					previousLogId,
					new InventoryService.AppendLogCommand(batchId, stage, activityDate, description, correctionReason),
					evidence,
					AdminActor.id(),
					AdminActor.email()
			);
			redirectAttributes.addFlashAttribute("successMessage",
					"Đã tạo phiên bản đính chính mới (giữ nguyên lịch sử bất biến).");
		} catch (BusinessException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/admin/lo-hang?tab=timeline&batchId=" + batchId;
	}

	@PostMapping("/adjustments")
	public String createAdjustment(
			@RequestParam Long batchId,
			@RequestParam AdjustmentReason reason,
			@RequestParam int deltaQty,
			@RequestParam(required = false) String note,
			RedirectAttributes redirectAttributes
	) {
		try {
			var adj = inventoryService.adjustStock(
					new InventoryService.StockAdjustCommand(batchId, reason, deltaQty, note, null),
					AdminActor.id(),
					AdminActor.email()
			);
			redirectAttributes.addFlashAttribute("successMessage",
					"Đã lập phiếu điều chỉnh " + adj.getVoucherCode()
							+ " (H: " + adj.getBeforeOnHandQty() + " → " + adj.getAfterOnHandQty() + ").");
		} catch (BusinessException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/admin/lo-hang?tab=adjustments&batchId=" + batchId;
	}
}
