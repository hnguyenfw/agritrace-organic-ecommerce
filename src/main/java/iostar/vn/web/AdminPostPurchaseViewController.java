package iostar.vn.web;

import iostar.vn.catalog.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
@RequestMapping("/admin/hau-mai")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminPostPurchaseViewController {

	private final ProductRepository productRepository;

	@GetMapping
	public String postPurchasePage(
			@RequestParam(defaultValue = "reviews") String tab,
			Model model
	) {
		String activeTab = "complaints".equalsIgnoreCase(tab) ? "complaints" : "reviews";
		model.addAttribute("pageTitle", "Hậu mãi");
		model.addAttribute("activeTab", activeTab);
		model.addAttribute("products", productRepository.findAllWithCategory());
		return "admin/post-purchase";
	}
}
