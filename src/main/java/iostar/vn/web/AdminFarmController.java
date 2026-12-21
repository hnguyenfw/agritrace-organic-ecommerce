package iostar.vn.web;

import iostar.vn.catalog.CatalogService;
import iostar.vn.catalog.ProductRepository;
import iostar.vn.common.BusinessException;
import iostar.vn.farm.CertificationScopeType;
import iostar.vn.farm.CertificationType;
import iostar.vn.farm.Farm;
import iostar.vn.farm.FarmCertification;
import iostar.vn.farm.FarmService;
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

import java.time.LocalDate;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Controller
@RequestMapping("/admin/nong-trai")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminFarmController {

	private final FarmService farmService;
	private final CatalogService catalogService;
	private final ProductRepository productRepository;

	@GetMapping
	@Transactional(readOnly = true)
	public String list(
			@RequestParam(required = false) Long farmId,
			@RequestParam(required = false) Long editFarmId,
			Model model
	) {
		List<Farm> farms = farmService.listFarms(false);
		Long effectiveFarmId = farmId;
		if (effectiveFarmId == null && !farms.isEmpty()) {
			effectiveFarmId = farms.get(0).getId();
		}
		final Long selectedFarmId = effectiveFarmId;

		Farm selectedFarm = selectedFarmId != null
				? farms.stream().filter(f -> f.getId().equals(selectedFarmId)).findFirst().orElse(null)
				: null;
		Farm editingFarm = editFarmId != null
				? farms.stream().filter(f -> f.getId().equals(editFarmId)).findFirst().orElse(null)
				: null;
		List<FarmCertification> certifications = selectedFarm != null
				? farmService.listCertifications(selectedFarm.getId())
				: List.of();

		model.addAttribute("farms", farms);
		model.addAttribute("selectedFarm", selectedFarm);
		model.addAttribute("editingFarm", editingFarm);
		model.addAttribute("certifications", certifications);
		model.addAttribute("certTypes", CertificationType.values());
		model.addAttribute("scopeTypes", CertificationScopeType.values());
		model.addAttribute("categories", catalogService.listCategories(false));
		model.addAttribute("products", productRepository.findAllWithCategory());
		return "admin/farms";
	}

	@PostMapping
	public String saveFarm(
			@RequestParam(required = false) Long id,
			@RequestParam String code,
			@RequestParam String name,
			@RequestParam(required = false) String province,
			@RequestParam(required = false) String address,
			@RequestParam(required = false) String farmingArea,
			@RequestParam(required = false) String contactName,
			@RequestParam(required = false) String contactPhone,
			@RequestParam(required = false) String contactEmail,
			@RequestParam(required = false) String description,
			@RequestParam(required = false, defaultValue = "false") Boolean active,
			RedirectAttributes redirectAttributes
	) {
		try {
			Farm saved = farmService.saveFarm(
					new FarmService.FarmCommand(
							id, code, name, province, address, farmingArea,
							contactName, contactPhone, contactEmail, description, active
					),
					AdminActor.id(),
					AdminActor.email()
			);
			redirectAttributes.addFlashAttribute("successMessage",
					(id == null ? "Đã tạo nông trại: " : "Đã cập nhật nông trại: ") + saved.getName());
			return "redirect:/admin/nong-trai?farmId=" + saved.getId();
		} catch (BusinessException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
			return "redirect:/admin/nong-trai";
		}
	}

	@PostMapping("/chung-nhan")
	public String saveCertification(
			@RequestParam(required = false) Long id,
			@RequestParam Long farmId,
			@RequestParam CertificationType type,
			@RequestParam String certificateNumber,
			@RequestParam(required = false) String issuer,
			@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate issueDate,
			@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate expiryDate,
			@RequestParam CertificationScopeType scopeType,
			@RequestParam(required = false) List<Long> categoryIds,
			@RequestParam(required = false) List<Long> productIds,
			@RequestParam(required = false) String note,
			@RequestParam(required = false) MultipartFile document,
			RedirectAttributes redirectAttributes
	) {
		try {
			Set<Long> catSet = categoryIds != null ? new LinkedHashSet<>(categoryIds) : Collections.emptySet();
			Set<Long> prodSet = productIds != null ? new LinkedHashSet<>(productIds) : Collections.emptySet();
			FarmCertification saved = farmService.saveCertification(
					new FarmService.CertificationCommand(
							id, farmId, type, certificateNumber, issuer,
							issueDate, expiryDate, scopeType, catSet, prodSet, null, note
					),
					document,
					AdminActor.id(),
					AdminActor.email()
			);
			redirectAttributes.addFlashAttribute("successMessage",
					"Đã lưu chứng nhận " + saved.getType().getDisplayName() + " (" + saved.getCertificateNumber() + ")");
		} catch (BusinessException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/admin/nong-trai?farmId=" + farmId;
	}

	@PostMapping("/chung-nhan/{certId}/revoke")
	public String revokeCertification(
			@PathVariable Long certId,
			@RequestParam Long farmId,
			@RequestParam String reason,
			RedirectAttributes redirectAttributes
	) {
		try {
			FarmCertification revoked = farmService.revokeCertification(
					certId, reason, AdminActor.id(), AdminActor.email());
			redirectAttributes.addFlashAttribute("warningMessage",
					"Đã thu hồi chứng nhận " + revoked.getCertificateNumber());
		} catch (BusinessException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/admin/nong-trai?farmId=" + farmId;
	}
}
