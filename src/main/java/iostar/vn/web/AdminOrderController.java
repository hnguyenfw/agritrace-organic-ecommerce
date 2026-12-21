package iostar.vn.web;

import iostar.vn.cart.SaleType;
import iostar.vn.common.BusinessException;
import iostar.vn.inventory.BatchStatus;
import iostar.vn.inventory.BatchStatusResolver;
import iostar.vn.order.AllocationStatus;
import iostar.vn.order.DeliveryFailReason;
import iostar.vn.order.Order;
import iostar.vn.order.OrderBatchAllocation;
import iostar.vn.order.OrderItem;
import iostar.vn.order.OrderLifecycleService;
import iostar.vn.order.OrderRepository;
import iostar.vn.order.OrderStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Controller
@RequestMapping("/admin/don-hang")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminOrderController {

	private final OrderRepository orderRepository;
	private final OrderLifecycleService orderLifecycleService;
	private final BatchStatusResolver batchStatusResolver;
	private final Clock clock;

	@GetMapping
	@Transactional(readOnly = true)
	public String list(@RequestParam(required = false) OrderStatus status, Model model) {
		List<Order> allOrders = orderRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt", "id"));
		for (Order o : allOrders) {
			o.getUser().getEmail();
			o.getItems().size();
		}

		List<Order> filtered = status == null
				? allOrders
				: allOrders.stream().filter(o -> o.getOrderStatus() == status).toList();

		Map<String, Long> countsByStatus = new LinkedHashMap<>();
		for (OrderStatus s : OrderStatus.values()) {
			long count = allOrders.stream().filter(o -> o.getOrderStatus() == s).count();
			countsByStatus.put(s.name(), count);
		}

		model.addAttribute("orders", filtered);
		model.addAttribute("allCount", allOrders.size());
		model.addAttribute("selectedStatus", status);
		model.addAttribute("orderStatuses", OrderStatus.values());
		model.addAttribute("countsByStatus", countsByStatus);
		return "admin/orders";
	}

	@GetMapping("/{id}")
	@Transactional(readOnly = true)
	public String detail(@PathVariable Long id, Model model) {
		Order order = orderRepository.findById(id)
				.orElseThrow(() -> new BusinessException("ORDER_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy đơn hàng"));
		orderLifecycleService.initializeOrderGraph(order);
		order.getUser().getEmail();

		LocalDate today = LocalDate.now(clock);
		Map<Long, BatchStatus> liveBatchStatuses = new LinkedHashMap<>();
		boolean hasRegularNearExpiryRisk = false;
		boolean hasRecalledOrExpiredRisk = false;

		for (OrderItem item : order.getItems()) {
			for (OrderBatchAllocation alloc : item.getAllocations()) {
				BatchStatus live = batchStatusResolver.resolveStatus(
						alloc.getBatch(), item.getSku(), item.getSku().getProduct(), today);
				liveBatchStatuses.put(alloc.getId(), live);
				if (alloc.getStatus() == AllocationStatus.RESERVED) {
					if (item.getSaleType() == SaleType.REGULAR && live == BatchStatus.NEAR_EXPIRY) {
						hasRegularNearExpiryRisk = true;
					}
					if (live == BatchStatus.RECALLED || live == BatchStatus.EXPIRED || live == BatchStatus.DISPOSED) {
						hasRecalledOrExpiredRisk = true;
					}
				}
			}
		}

		model.addAttribute("order", order);
		model.addAttribute("liveBatchStatuses", liveBatchStatuses);
		model.addAttribute("hasRegularNearExpiryRisk", hasRegularNearExpiryRisk);
		model.addAttribute("hasRecalledOrExpiredRisk", hasRecalledOrExpiredRisk);
		model.addAttribute("deliveryFailReasons", DeliveryFailReason.values());
		return "admin/order-detail";
	}

	@PostMapping("/{id}/approve-cod")
	public String approveCod(@PathVariable Long id, RedirectAttributes redirectAttributes) {
		return executeOrderAction(id, redirectAttributes,
				() -> orderLifecycleService.approveCodOrder(id, AdminActor.id(), AdminActor.email()),
				"Đã duyệt đơn COD sang trạng thái CONFIRMED.");
	}

	@PostMapping("/{id}/start-packing")
	public String startPacking(@PathVariable Long id, RedirectAttributes redirectAttributes) {
		return executeOrderAction(id, redirectAttributes,
				() -> orderLifecycleService.startPacking(id, AdminActor.id(), AdminActor.email()),
				"Đã chuyển đơn hàng sang trạng thái đóng gói (PACKING).");
	}

	@PostMapping("/{id}/allocations/{allocationId}/damage-swap")
	public String damageSwap(
			@PathVariable Long id,
			@PathVariable Long allocationId,
			@RequestParam int damagedQty,
			@RequestParam(required = false) String note,
			RedirectAttributes redirectAttributes
	) {
		return executeOrderAction(id, redirectAttributes,
				() -> orderLifecycleService.reportDamagedAndSwapInPacking(
						id, allocationId, damagedQty, note, AdminActor.id(), AdminActor.email()),
				"Đã báo gói hỏng và đổi sang lô thay thế theo chuẩn FEFO/BR-175.");
	}

	@PostMapping("/{id}/allocations/{allocationId}/swap-safe")
	public String swapToSafe(
			@PathVariable Long id,
			@PathVariable Long allocationId,
			RedirectAttributes redirectAttributes
	) {
		return executeOrderAction(id, redirectAttributes,
				() -> orderLifecycleService.swapNearExpiryBatchToSafe(
						id, allocationId, AdminActor.id(), AdminActor.email()),
				"Đã đổi lô cận hạn sang lô an toàn (SAFE).");
	}

	@PostMapping("/{id}/handover")
	public String confirmHandover(
			@PathVariable Long id,
			@RequestParam(defaultValue = "false") boolean confirmNearExpiryAcceptedByCustomer,
			@RequestParam(required = false) String overrideNote,
			RedirectAttributes redirectAttributes
	) {
		return executeOrderAction(id, redirectAttributes,
				() -> orderLifecycleService.confirmHandover(
						id, confirmNearExpiryAcceptedByCustomer, overrideNote, AdminActor.id(), AdminActor.email()),
				"Đã xác nhận bàn giao vận chuyển và xuất kho theo lô FEFO.");
	}

	@PostMapping("/{id}/deliver")
	public String markDelivered(@PathVariable Long id, RedirectAttributes redirectAttributes) {
		return executeOrderAction(id, redirectAttributes,
				() -> orderLifecycleService.markDelivered(id, AdminActor.id(), AdminActor.email()),
				"Đã cập nhật trạng thái giao hàng thành công (DELIVERED).");
	}

	@PostMapping("/{id}/cod-collected")
	public String confirmCodCollected(@PathVariable Long id, RedirectAttributes redirectAttributes) {
		return executeOrderAction(id, redirectAttributes,
				() -> orderLifecycleService.confirmCodCollected(id, AdminActor.id(), AdminActor.email()),
				"Đã xác nhận thu tiền COD thành công.");
	}

	@PostMapping("/{id}/cancel")
	public String cancel(
			@PathVariable Long id,
			@RequestParam String reason,
			RedirectAttributes redirectAttributes
	) {
		return executeOrderAction(id, redirectAttributes,
				() -> orderLifecycleService.cancelByAdmin(id, reason, AdminActor.id(), AdminActor.email()),
				"Đã hủy đơn hàng và giải phóng tồn kho giữ chỗ.");
	}

	@PostMapping("/{id}/delivery-failed")
	public String markDeliveryFailed(
			@PathVariable Long id,
			@RequestParam DeliveryFailReason reason,
			RedirectAttributes redirectAttributes
	) {
		return executeOrderAction(id, redirectAttributes,
				() -> orderLifecycleService.markDeliveryFailed(id, reason, AdminActor.id(), AdminActor.email()),
				"Đã ghi nhận giao hàng thất bại (không tự động hoàn nhập kho hàng tươi sống).");
	}

	private String executeOrderAction(
			Long orderId,
			RedirectAttributes redirectAttributes,
			Runnable action,
			String successMessage
	) {
		try {
			action.run();
			redirectAttributes.addFlashAttribute("successMessage", successMessage);
		} catch (BusinessException ex) {
			redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
		}
		return "redirect:/admin/don-hang/" + orderId;
	}
}
