package iostar.vn.web;

import iostar.vn.flashsale.FlashSaleCampaign;
import iostar.vn.flashsale.FlashSaleService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.util.List;

@Controller
@RequiredArgsConstructor
public class StorefrontFlashSaleController {

	private final FlashSaleService flashSaleService;

	@GetMapping("/flash-sale")
	public String flashSale(Model model) {
		List<FlashSaleCampaign> campaigns = flashSaleService.findActiveCampaignsForStorefront();
		model.addAttribute("campaigns", campaigns);
		model.addAttribute("flashSaleService", flashSaleService);
		return "storefront/flash-sale";
	}
}
