package iostar.vn.web;

import iostar.vn.analytics.AnalyticsTrackingService;
import iostar.vn.auth.CustomUserDetails;
import iostar.vn.auth.User;
import iostar.vn.auth.UserRepository;
import iostar.vn.cart.CartDtos;
import iostar.vn.cart.CartService;
import iostar.vn.common.ApiResponse;
import iostar.vn.order.CheckoutDtos;
import iostar.vn.order.FefoOrderService;
import iostar.vn.order.Order;
import iostar.vn.order.OrderStatus;
import iostar.vn.order.PaymentMethod;
import iostar.vn.order.PaymentStatus;
import iostar.vn.payment.VnpayService;
import iostar.vn.shipping.GoogleMapsDistanceService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseBody;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Controller
@RequiredArgsConstructor
public class CheckoutController {

	private final CartService cartService;
	private final FefoOrderService fefoOrderService;
	private final VnpayService vnpayService;
	private final GoogleMapsDistanceService googleMapsDistanceService;
	private final AnalyticsTrackingService analyticsTrackingService;
	private final UserRepository userRepository;
	private final ObjectMapper objectMapper;

	@GetMapping("/thanh-toan")
	public String checkoutPage(
			@AuthenticationPrincipal CustomUserDetails principal,
			HttpServletRequest servletRequest,
			Model model
	) {
		CartDtos.CartView cart = cartService.getCartView(principal.getId());
		List<CartDtos.CartLineView> selectedLines = cart.items().stream()
				.filter(CartDtos.CartLineView::selected)
				.toList();

		if (!selectedLines.isEmpty()) {
			analyticsTrackingService.trackBeginCheckout(servletRequest, principal.getId());
		}

		List<Map<String, Object>> linePayload = new ArrayList<>();
		for (CartDtos.CartLineView line : selectedLines) {
			Map<String, Object> m = new LinkedHashMap<>();
			m.put("skuId", line.skuId());
			m.put("saleType", line.saleType().name());
			m.put("flashSaleId", line.flashSaleId());
			m.put("quantity", line.quantity());
			m.put("unitPriceSnapshotVnd", line.liveUnitPriceVnd());
			linePayload.add(m);
		}

		User user = userRepository.findById(principal.getId()).orElse(null);

		model.addAttribute("cart", cart);
		model.addAttribute("selectedLines", selectedLines);
		model.addAttribute("linesJson", objectMapper.writeValueAsString(linePayload));
		model.addAttribute("user", user);
		model.addAttribute("googleMapsKey", googleMapsDistanceService.getPublicJsKey());
		return "storefront/checkout";
	}

	@PostMapping("/api/checkout/orders")
	@ResponseBody
	public ResponseEntity<ApiResponse<Map<String, Object>>> placeOrder(
			@AuthenticationPrincipal CustomUserDetails principal,
			@RequestBody CheckoutDtos.CheckoutRequest req,
			HttpServletRequest servletRequest
	) {
		CheckoutDtos.CheckoutResult result = fefoOrderService.placeOrder(principal.getId(), req);
		Order order = result.order();
		if (!result.idempotentReplay()) {
			analyticsTrackingService.linkOrderToCheckout(servletRequest, principal.getId(), order.getId());
		}

		String paymentUrl = null;
		if (order.getPaymentMethod() == PaymentMethod.VNPAY
				&& order.getOrderStatus() == OrderStatus.PENDING
				&& order.getPaymentStatus() == PaymentStatus.PENDING) {
			String clientIp = servletRequest.getRemoteAddr();
			paymentUrl = vnpayService.createPaymentUrl(order, clientIp);
		}

		Map<String, Object> data = new LinkedHashMap<>();
		data.put("orderCode", order.getOrderCode());
		data.put("orderStatus", order.getOrderStatus().name());
		data.put("paymentStatus", order.getPaymentStatus().name());
		data.put("paymentMethod", order.getPaymentMethod().name());
		data.put("totalAmountVnd", order.getTotalAmountVnd());
		data.put("idempotentReplay", result.idempotentReplay());
		data.put("paymentUrl", paymentUrl);

		return ResponseEntity.ok(ApiResponse.ok("Đặt hàng thành công", data));
	}
}
