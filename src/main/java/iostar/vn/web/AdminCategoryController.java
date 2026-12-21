package iostar.vn.web;

import iostar.vn.catalog.CatalogService;
import iostar.vn.catalog.Category;
import iostar.vn.catalog.CategoryRepository;
import iostar.vn.common.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/admin/danh-muc")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminCategoryController {

	private final CatalogService catalogService;
	private final CategoryRepository categoryRepository;

	@GetMapping
	public String list(@RequestParam(required = false) Long editId, Model model) {
		model.addAttribute("categories", catalogService.listCategories(false));
		Category editing = null;
		if (editId != null) {
			editing = categoryRepository.findById(editId).orElse(null);
		}
		model.addAttribute("editingCategory", editing);
		return "admin/categories";
	}

	@PostMapping
	public String save(
			@RequestParam(required = false) Long id,
			@RequestParam String name,
			@RequestParam(required = false) String slug,
			@RequestParam(required = false) String description,
			@RequestParam(required = false) String imageUrl,
			@RequestParam(required = false, defaultValue = "0") Integer sortOrder,
			@RequestParam(required = false, defaultValue = "false") Boolean active,
			RedirectAttributes redirectAttributes
	) {
		try {
			Category saved = catalogService.saveCategory(
					new CatalogService.CategoryCommand(id, name, slug, description, imageUrl, sortOrder, active),
					AdminActor.id(),
					AdminActor.email()
			);
			redirectAttributes.addFlashAttribute("successMessage",
					(id == null ? "Đã tạo danh mục: " : "Đã cập nhật danh mục: ") + saved.getName());
		} catch (BusinessException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/admin/danh-muc";
	}

	@PostMapping("/{id}/toggle")
	public String toggleActive(@PathVariable Long id, RedirectAttributes redirectAttributes) {
		try {
			Category category = categoryRepository.findById(id)
					.orElseThrow(() -> new BusinessException("CATEGORY_NOT_FOUND",
							org.springframework.http.HttpStatus.NOT_FOUND, "Không tìm thấy danh mục"));
			catalogService.saveCategory(
					new CatalogService.CategoryCommand(
							category.getId(),
							category.getName(),
							category.getSlug(),
							category.getDescription(),
							category.getImageUrl(),
							category.getSortOrder(),
							!category.isActive()
					),
					AdminActor.id(),
					AdminActor.email()
			);
			redirectAttributes.addFlashAttribute("successMessage",
					"Đã cập nhật trạng thái danh mục: " + category.getName());
		} catch (BusinessException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/admin/danh-muc";
	}
}
