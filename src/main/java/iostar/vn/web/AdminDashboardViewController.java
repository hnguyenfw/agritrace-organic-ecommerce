package iostar.vn.web;

import iostar.vn.catalog.CatalogService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.time.Clock;
import java.time.LocalDate;

@Controller
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminDashboardViewController {

	private final CatalogService catalogService;
	private final Clock clock;

	@GetMapping({ "/admin", "/admin/dashboard" })
	public String dashboard(Model model) {
		LocalDate today = LocalDate.now(clock);
		model.addAttribute("defaultFrom", today.minusDays(29));
		model.addAttribute("defaultTo", today);
		model.addAttribute("categories", catalogService.listCategories(false));
		return "admin/dashboard";
	}
}
