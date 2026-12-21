package iostar.vn.web;

import iostar.vn.catalog.CatalogService;
import iostar.vn.catalog.DeliveryGroup;
import iostar.vn.catalog.Product;
import iostar.vn.catalog.ProductRepository;
import iostar.vn.catalog.ProductSku;
import iostar.vn.catalog.ProductSkuRepository;
import iostar.vn.catalog.ProductStatus;
import iostar.vn.common.BusinessException;
import iostar.vn.farm.FarmService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Controller
@RequestMapping("/admin/san-pham")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminProductController {

	private final CatalogService catalogService;
	private final ProductRepository productRepository;
	private final ProductSkuRepository productSkuRepository;
	private final FarmService farmService;

	@GetMapping
	@Transactional(readOnly = true)
	public String list(
			@RequestParam(required = false) Long editProductId,
			@RequestParam(required = false) Long skuProductId,
			@RequestParam(required = false) Long editSkuId,
			Model model
	) {
		List<Product> products = productRepository.findAllWithCategory();
		Map<Long, List<ProductSku>> skusByProduct = new LinkedHashMap<>();
		for (Product p : products) {
			skusByProduct.put(p.getId(), catalogService.listProductSkus(p.getId(), false));
		}

		Product editingProduct = editProductId != null
				? productRepository.findByIdWithCategory(editProductId).orElse(null)
				: null;
		ProductSku editingSku = editSkuId != null
				? productSkuRepository.findById(editSkuId).orElse(null)
				: null;
		Long selectedSkuProductId = skuProductId;
		if (selectedSkuProductId == null && editingSku != null) {
			selectedSkuProductId = editingSku.getProduct().getId();
		}
		if (selectedSkuProductId == null && !products.isEmpty()) {
			selectedSkuProductId = products.get(0).getId();
		}

		model.addAttribute("products", products);
		model.addAttribute("skusByProduct", skusByProduct);
		model.addAttribute("categories", catalogService.listCategories(false));
		model.addAttribute("farms", farmService.listFarms(false));
		model.addAttribute("deliveryGroups", DeliveryGroup.values());
		model.addAttribute("productStatuses", ProductStatus.values());
		model.addAttribute("editingProduct", editingProduct);
		model.addAttribute("editingSku", editingSku);
		model.addAttribute("selectedSkuProductId", selectedSkuProductId);
		return "admin/products";
	}

	@PostMapping
	public String saveProduct(
			@RequestParam(required = false) Long id,
			@RequestParam Long categoryId,
			@RequestParam String name,
			@RequestParam(required = false) String slug,
			@RequestParam(required = false) String shortDescription,
			@RequestParam(required = false) String description,
			@RequestParam(required = false) String origin,
			@RequestParam(required = false) String farmName,
			@RequestParam(required = false) String certifications,
			@RequestParam DeliveryGroup deliveryGroup,
			@RequestParam(defaultValue = "ACTIVE") ProductStatus status,
			@RequestParam(required = false, defaultValue = "false") Boolean featured,
			@RequestParam(required = false) List<MultipartFile> images,
			RedirectAttributes redirectAttributes
	) {
		try {
			Product saved = catalogService.saveProductWithImages(
					new CatalogService.ProductCommand(
							id, categoryId, name, slug, shortDescription, description,
							origin, farmName, certifications, deliveryGroup, status, featured
					),
					images,
					AdminActor.id(),
					AdminActor.email()
			);
			redirectAttributes.addFlashAttribute("successMessage",
					(id == null ? "Đã tạo sản phẩm: " : "Đã cập nhật sản phẩm: ") + saved.getName());
		} catch (BusinessException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/admin/san-pham";
	}

	@PostMapping("/sku")
	public String saveSku(
			@RequestParam(required = false) Long id,
			@RequestParam Long productId,
			@RequestParam String skuCode,
			@RequestParam String variantName,
			@RequestParam String unit,
			@RequestParam long priceVnd,
			@RequestParam(required = false) Long compareAtPriceVnd,
			@RequestParam(required = false, defaultValue = "500") Integer weightGrams,
			@RequestParam(required = false, defaultValue = "false") Boolean active,
			RedirectAttributes redirectAttributes
	) {
		try {
			ProductSku saved = catalogService.saveSku(
					new CatalogService.SkuCommand(
							id, productId, skuCode, variantName, unit,
							priceVnd, compareAtPriceVnd, weightGrams, active
					),
					AdminActor.id(),
					AdminActor.email()
			);
			redirectAttributes.addFlashAttribute("successMessage",
					(id == null ? "Đã thêm SKU: " : "Đã cập nhật SKU: ") + saved.getSkuCode());
		} catch (BusinessException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/admin/san-pham?skuProductId=" + productId;
	}
}
