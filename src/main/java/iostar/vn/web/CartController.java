package iostar.vn.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class CartController {

	@GetMapping("/gio-hang")
	public String cartPage() {
		return "storefront/cart";
	}
}
