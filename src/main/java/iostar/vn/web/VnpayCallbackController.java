package iostar.vn.web;

import iostar.vn.payment.VnpayService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import java.util.Map;

@Controller
@RequiredArgsConstructor
public class VnpayCallbackController {

	private final VnpayService vnpayService;

	/**
	 * Strictly READ-ONLY Return URL: NEVER mutates orderStatus or paymentStatus!
	 */
	@GetMapping({ "/payment/vnpay/return", "/thanh-toan/vnpay-return" })
	public String returnUrl(@RequestParam Map<String, String> params, Model model) {
		VnpayService.VnpayReturnView view = vnpayService.handleReturnUrl(params);
		model.addAttribute("result", view);
		return "storefront/vnpay-return";
	}

	/**
	 * Server-to-server IPN callback (accepts GET or POST, CSRF-exempt in SecurityConfig).
	 */
	@RequestMapping(
			value = "/payment/vnpay/ipn",
			method = { RequestMethod.GET, RequestMethod.POST },
			produces = MediaType.APPLICATION_JSON_VALUE
	)
	@ResponseBody
	public ResponseEntity<Map<String, String>> ipnCallback(@RequestParam Map<String, String> params) {
		return ResponseEntity.ok(vnpayService.handleIpnCallback(params));
	}
}
