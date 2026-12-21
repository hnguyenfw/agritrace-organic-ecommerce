package iostar.vn.web;

import iostar.vn.auth.CustomUserDetails;
import iostar.vn.common.BusinessException;
import iostar.vn.order.Order;
import iostar.vn.order.OrderLifecycleService;
import iostar.vn.order.OrderRepository;
import iostar.vn.order.OrderStatus;
import iostar.vn.order.PaymentMethod;
import iostar.vn.order.PaymentStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

@Controller
@RequestMapping("/tai-khoan/don-hang")
@RequiredArgsConstructor
public class CustomerOrderController {

	private final OrderRepository orderRepository;
	private final OrderLifecycleService orderLifecycleService;

	@GetMapping
	public String orderList(
			@AuthenticationPrincipal CustomUserDetails principal,
			Model model
	) {
		List<Order> orders = orderRepository.findByUserIdOrderByCreatedAtDescIdDesc(principal.getId());
		model.addAttribute("orders", orders);
		return "storefront/orders";
	}

	@GetMapping("/{orderCode}")
	public String orderDetail(
			@PathVariable String orderCode,
			@AuthenticationPrincipal CustomUserDetails principal,
			Model model
	) {
		Order order;
		try {
			order = orderLifecycleService.getOrderForCustomer(orderCode, principal.getId());
		} catch (BusinessException ex) {
			throw new ResponseStatusException(ex.getStatus(), ex.getMessage());
		}
		boolean canSelfCancel = order.getPaymentMethod() == PaymentMethod.COD
				&& order.getOrderStatus() == OrderStatus.PENDING
				&& order.getPaymentStatus() == PaymentStatus.UNPAID;
		model.addAttribute("order", order);
		model.addAttribute("canSelfCancel", canSelfCancel);
		return "storefront/order-detail";
	}

	@PostMapping("/{orderCode}/cancel")
	public String cancelOrder(
			@PathVariable String orderCode,
			@RequestParam(required = false, defaultValue = "Khách hàng đổi ý") String reason,
			@AuthenticationPrincipal CustomUserDetails principal,
			RedirectAttributes redirectAttributes
	) {
		try {
			Order order = orderLifecycleService.getOrderForCustomer(orderCode, principal.getId());
			orderLifecycleService.cancelByCustomer(order.getId(), principal.getId(), reason);
			redirectAttributes.addFlashAttribute("successMessage", "Đã hủy đơn hàng " + orderCode + " thành công.");
		} catch (BusinessException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/tai-khoan/don-hang/" + orderCode;
	}
}
