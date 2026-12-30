package iostar.vn.web;

import iostar.vn.auth.CustomUserDetails;
import iostar.vn.catalog.DeliveryGroup;
import iostar.vn.catalog.Product;
import iostar.vn.common.BusinessException;
import iostar.vn.order.Order;
import iostar.vn.order.OrderItem;
import iostar.vn.order.OrderItemRepository;
import iostar.vn.order.OrderLifecycleService;
import iostar.vn.order.OrderRepository;
import iostar.vn.order.OrderStatus;
import iostar.vn.order.PaymentMethod;
import iostar.vn.order.PaymentStatus;
import iostar.vn.postpurchase.ComplaintStatus;
import iostar.vn.postpurchase.OrderComplaint;
import iostar.vn.postpurchase.OrderComplaintRepository;
import iostar.vn.postpurchase.ProductReview;
import iostar.vn.postpurchase.ProductReviewRepository;
import iostar.vn.postpurchase.ReviewStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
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
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Controller
@RequestMapping("/tai-khoan/don-hang")
@RequiredArgsConstructor
public class CustomerOrderController {

	private static final int ORDERS_PAGE_SIZE = 5;
	private static final String FALLBACK_IMG = "/images/products/agri_rice_st25_1797776546878.jpg";

	private final OrderRepository orderRepository;
	private final OrderItemRepository orderItemRepository;
	private final OrderLifecycleService orderLifecycleService;
	private final ProductReviewRepository productReviewRepository;
	private final OrderComplaintRepository orderComplaintRepository;
	private final ObjectMapper objectMapper;
	private final Clock clock;

	@GetMapping
	public String orderList(
			@RequestParam(defaultValue = "all") String tab,
			@RequestParam(required = false) String q,
			@RequestParam(defaultValue = "0") Integer page,
			@AuthenticationPrincipal CustomUserDetails principal,
			Model model
	) {
		Long userId = principal.getId();
		List<Order> allOrders = orderRepository.findByUserIdOrderByCreatedAtDescIdDesc(userId);
		Map<Long, List<OrderItem>> itemsByOrder = loadItemsByOrder(allOrders);

		String normalizedTab = normalizeTab(tab);
		String keyword = (q == null) ? "" : q.trim();
		String keywordLower = keyword.toLowerCase(Locale.ROOT);

		List<Order> filtered = new ArrayList<>();
		for (Order order : allOrders) {
			if (!matchesTab(order.getOrderStatus(), normalizedTab)) {
				continue;
			}
			if (!keywordLower.isEmpty() && !matchesKeyword(order, itemsByOrder.getOrDefault(order.getId(), List.of()), keywordLower)) {
				continue;
			}
			filtered.add(order);
		}

		int totalOrders = filtered.size();
		int totalPages = totalOrders == 0 ? 1 : (int) Math.ceil((double) totalOrders / ORDERS_PAGE_SIZE);
		int safePage = Math.max(0, Math.min(page == null ? 0 : page, totalPages - 1));
		int fromIndex = safePage * ORDERS_PAGE_SIZE;
		int toIndex = Math.min(fromIndex + ORDERS_PAGE_SIZE, totalOrders);
		List<Order> pageOrders = fromIndex < toIndex ? filtered.subList(fromIndex, toIndex) : List.of();

		Map<Long, ProductReview> reviewByProduct = loadReviewByProduct(userId);
		Map<Long, List<OrderComplaint>> complaintsByItem = loadComplaintsByItem(userId);
		LocalDateTime now = LocalDateTime.now(clock);

		List<OrderCardView> orderCards = new ArrayList<>();
		Map<String, List<OrderItemView>> itemsJsonMap = new LinkedHashMap<>();
		for (Order order : pageOrders) {
			List<OrderItemView> itemViews = buildItemViews(
					order,
					itemsByOrder.getOrDefault(order.getId(), List.of()),
					reviewByProduct,
					complaintsByItem,
					now
			);
			orderCards.add(buildOrderCard(order, itemViews));
			itemsJsonMap.put(order.getOrderCode(), itemViews);
		}

		model.addAttribute("orders", pageOrders);
		model.addAttribute("orderCards", orderCards);
		model.addAttribute("activeTab", normalizedTab);
		model.addAttribute("q", keyword);
		model.addAttribute("currentPage", safePage);
		model.addAttribute("totalPages", totalPages);
		model.addAttribute("totalOrders", totalOrders);
		model.addAttribute("orderItemsJson", toJson(itemsJsonMap));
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

		Long userId = principal.getId();
		List<OrderItem> loadedItems = orderItemRepository.findByOrderIdInWithProduct(List.of(order.getId()));
		Map<Long, ProductReview> reviewByProduct = loadReviewByProduct(userId);
		Map<Long, List<OrderComplaint>> complaintsByItem = loadComplaintsByItem(userId);
		LocalDateTime now = LocalDateTime.now(clock);

		List<OrderItemView> itemViews = buildItemViews(order, loadedItems, reviewByProduct, complaintsByItem, now);
		Map<Long, OrderItem> itemEntityById = new LinkedHashMap<>();
		for (OrderItem oi : order.getItems()) {
			itemEntityById.put(oi.getId(), oi);
		}

		boolean canSelfCancel = order.getPaymentMethod() == PaymentMethod.COD
				&& order.getOrderStatus() == OrderStatus.PENDING
				&& order.getPaymentStatus() == PaymentStatus.UNPAID;

		model.addAttribute("order", order);
		model.addAttribute("orderStatusClass", resolveStatusClass(order.getOrderStatus()));
		model.addAttribute("paymentStatusColor", resolvePaymentColor(order.getPaymentStatus()));
		model.addAttribute("itemViews", itemViews);
		model.addAttribute("itemEntityById", itemEntityById);
		model.addAttribute("timeline", buildTimeline(order));
		model.addAttribute("canSelfCancel", canSelfCancel);
		model.addAttribute("orderItemsJson", toJson(Map.of(order.getOrderCode(), itemViews)));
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

	private Map<Long, List<OrderItem>> loadItemsByOrder(List<Order> orders) {
		Map<Long, List<OrderItem>> map = new LinkedHashMap<>();
		if (orders.isEmpty()) {
			return map;
		}
		List<Long> orderIds = orders.stream().map(Order::getId).toList();
		List<OrderItem> allItems = orderItemRepository.findByOrderIdInWithProduct(orderIds);
		for (OrderItem item : allItems) {
			map.computeIfAbsent(item.getOrder().getId(), ignored -> new ArrayList<>()).add(item);
		}
		return map;
	}

	private Map<Long, ProductReview> loadReviewByProduct(Long userId) {
		Map<Long, ProductReview> map = new LinkedHashMap<>();
		for (ProductReview r : productReviewRepository.findByCustomerIdOrderByCreatedAtDesc(userId)) {
			map.putIfAbsent(r.getProduct().getId(), r);
		}
		return map;
	}

	private Map<Long, List<OrderComplaint>> loadComplaintsByItem(Long userId) {
		Map<Long, List<OrderComplaint>> map = new LinkedHashMap<>();
		List<OrderComplaint> list = orderComplaintRepository
				.findByOrderItemOrderUserIdOrderByCreatedAtDesc(userId, Pageable.unpaged())
				.getContent();
		for (OrderComplaint c : list) {
			map.computeIfAbsent(c.getOrderItem().getId(), ignored -> new ArrayList<>()).add(c);
		}
		return map;
	}

	private List<OrderItemView> buildItemViews(
			Order order,
			List<OrderItem> items,
			Map<Long, ProductReview> reviewByProduct,
			Map<Long, List<OrderComplaint>> complaintsByItem,
			LocalDateTime now
	) {
		boolean completed = order.getOrderStatus() == OrderStatus.COMPLETED;
		List<OrderItemView> result = new ArrayList<>();
		for (OrderItem item : items) {
			Product product = item.getSku().getProduct();
			String imageUrl = (product.getPrimaryImageUrl() != null && !product.getPrimaryImageUrl().isBlank())
					? product.getPrimaryImageUrl()
					: FALLBACK_IMG;

			ProductReview review = reviewByProduct.get(product.getId());
			Long reviewId = review != null ? review.getId() : null;
			String reviewStatus = review != null ? review.getStatus().name() : "NONE";
			boolean canCreateReview = completed && review == null;
			boolean canViewReview = review != null && review.getStatus() != ReviewStatus.DELETED;
			boolean reviewDeleted = review != null && review.getStatus() == ReviewStatus.DELETED;

			boolean withinWindow = false;
			if (completed && order.getCompletedAt() != null) {
				LocalDateTime deadline = (item.getDeliveryGroupSnapshot() == DeliveryGroup.FRESH)
						? order.getCompletedAt().plusHours(48)
						: order.getCompletedAt().plusDays(7);
				withinWindow = !now.isAfter(deadline);
			}

			List<OrderComplaint> itemComplaints = complaintsByItem.getOrDefault(item.getId(), List.of());
			Long activeComplaintId = null;
			List<Long> complaintIds = new ArrayList<>();
			for (OrderComplaint c : itemComplaints) {
				complaintIds.add(c.getId());
				if (activeComplaintId == null
						&& (c.getStatus() == ComplaintStatus.OPEN || c.getStatus() == ComplaintStatus.IN_REVIEW)) {
					activeComplaintId = c.getId();
				}
			}
			Long latestComplaintId = complaintIds.isEmpty() ? null : complaintIds.get(0);
			boolean canCreateComplaint = withinWindow && activeComplaintId == null;

			result.add(new OrderItemView(
					item.getId(),
					order.getOrderCode(),
					product.getId(),
					item.getProductNameSnapshot(),
					product.getSlug(),
					imageUrl,
					item.getVariantNameSnapshot(),
					item.getDeliveryGroupSnapshot().name(),
					item.getQuantity(),
					item.getLineTotalVnd(),
					reviewId,
					reviewStatus,
					canCreateReview,
					canViewReview,
					reviewDeleted,
					withinWindow,
					activeComplaintId,
					latestComplaintId,
					complaintIds,
					canCreateComplaint,
					!complaintIds.isEmpty()
			));
		}
		return result;
	}

	private OrderCardView buildOrderCard(Order order, List<OrderItemView> items) {
		OrderStatus st = order.getOrderStatus();
		String statusLabel = resolveStatusLabel(st);
		String statusClass = resolveStatusClass(st);

		String paymentAlert = null;
		boolean paymentAlertDanger = false;
		if (order.getPaymentStatus() == PaymentStatus.FAILED || order.getPaymentStatus() == PaymentStatus.EXPIRED) {
			paymentAlert = "Thanh toán " + order.getPaymentStatus().getDisplayName().toLowerCase(Locale.ROOT);
			paymentAlertDanger = true;
		} else if (order.getPaymentMethod() == PaymentMethod.VNPAY
				&& order.getPaymentStatus() == PaymentStatus.UNPAID
				&& st == OrderStatus.PENDING) {
			paymentAlert = "Chờ thanh toán VNPay";
		}

		boolean completed = st == OrderStatus.COMPLETED;
		boolean anyCanCreateReview = items.stream().anyMatch(OrderItemView::canCreateReview);
		boolean anyCanViewReview = items.stream().anyMatch(OrderItemView::canViewReview);
		boolean anyCanCreateComplaint = items.stream().anyMatch(OrderItemView::canCreateComplaint);
		boolean anyHasComplaints = items.stream().anyMatch(OrderItemView::hasComplaints);

		String reviewBtnLabel = null;
		boolean reviewBtnPrimary = false;
		if (completed) {
			if (anyCanCreateReview) {
				reviewBtnLabel = "Đánh giá";
				reviewBtnPrimary = true;
			} else if (anyCanViewReview) {
				reviewBtnLabel = "Xem đánh giá";
			}
		}

		String complaintBtnLabel = null;
		if (completed) {
			if (anyCanCreateComplaint) {
				complaintBtnLabel = "Khiếu nại";
			} else if (anyHasComplaints) {
				complaintBtnLabel = "Xem khiếu nại";
			}
		}

		return new OrderCardView(
				order,
				items,
				statusLabel,
				statusClass,
				paymentAlert,
				paymentAlertDanger,
				reviewBtnLabel,
				reviewBtnPrimary,
				complaintBtnLabel
		);
	}

	private String resolveStatusLabel(OrderStatus st) {
		if (st == OrderStatus.COMPLETED) {
			return "Giao hàng thành công";
		}
		if (st == OrderStatus.SHIPPING) {
			return "Đơn hàng đang được giao";
		}
		if (st == OrderStatus.CANCELLED) {
			return "Đã hủy";
		}
		if (st == OrderStatus.FAILED) {
			return "Giao thất bại";
		}
		return st.getDisplayName();
	}

	private String resolveStatusClass(OrderStatus st) {
		if (st == OrderStatus.COMPLETED) {
			return "completed";
		}
		if (st == OrderStatus.SHIPPING) {
			return "shipping";
		}
		if (st == OrderStatus.CANCELLED || st == OrderStatus.FAILED) {
			return "cancelled";
		}
		return "processing";
	}

	private String resolvePaymentColor(PaymentStatus paymentStatus) {
		if (paymentStatus == PaymentStatus.PAID) {
			return "#1B7A4B";
		}
		if (paymentStatus == PaymentStatus.FAILED || paymentStatus == PaymentStatus.EXPIRED) {
			return "#C62828";
		}
		return "#8A5300";
	}

	private OrderTimelineView buildTimeline(Order order) {
		OrderStatus st = order.getOrderStatus();
		boolean terminated = (st == OrderStatus.CANCELLED || st == OrderStatus.FAILED);

		LocalDateTime prepTime = order.getPackingStartedAt();
		if (prepTime == null) {
			prepTime = order.getPackedAt();
		}
		if (prepTime == null) {
			prepTime = order.getConfirmedAt();
		}
		boolean prepDone = !terminated && (prepTime != null
				|| st == OrderStatus.CONFIRMED || st == OrderStatus.PACKING
				|| st == OrderStatus.PACKED || st == OrderStatus.SHIPPING || st == OrderStatus.COMPLETED);

		LocalDateTime shipTime = order.getShippedAt();
		boolean shipDone = !terminated && (shipTime != null
				|| st == OrderStatus.SHIPPING || st == OrderStatus.COMPLETED);

		LocalDateTime doneTime = order.getCompletedAt() != null ? order.getCompletedAt() : order.getDeliveredAt();
		boolean completedDone = st == OrderStatus.COMPLETED;

		return new OrderTimelineView(
				order.getCreatedAt(),
				prepTime,
				prepDone,
				shipTime,
				shipDone,
				doneTime,
				completedDone,
				terminated
		);
	}

	private String normalizeTab(String tab) {
		if (tab == null) {
			return "all";
		}
		return switch (tab.trim().toLowerCase(Locale.ROOT)) {
			case "processing", "shipping", "completed", "cancelled" -> tab.trim().toLowerCase(Locale.ROOT);
			default -> "all";
		};
	}

	private boolean matchesTab(OrderStatus st, String tab) {
		return switch (tab) {
			case "processing" -> st == OrderStatus.PENDING || st == OrderStatus.CONFIRMED
					|| st == OrderStatus.PACKING || st == OrderStatus.PACKED;
			case "shipping" -> st == OrderStatus.SHIPPING;
			case "completed" -> st == OrderStatus.COMPLETED;
			case "cancelled" -> st == OrderStatus.CANCELLED || st == OrderStatus.FAILED;
			default -> true;
		};
	}

	private boolean matchesKeyword(Order order, List<OrderItem> items, String keywordLower) {
		if (order.getOrderCode() != null && order.getOrderCode().toLowerCase(Locale.ROOT).contains(keywordLower)) {
			return true;
		}
		for (OrderItem item : items) {
			if (item.getProductNameSnapshot() != null
					&& item.getProductNameSnapshot().toLowerCase(Locale.ROOT).contains(keywordLower)) {
				return true;
			}
		}
		return false;
	}

	private String toJson(Object value) {
		try {
			return objectMapper.writeValueAsString(value);
		} catch (Exception ex) {
			return "{}";
		}
	}

	public record OrderItemView(
			Long orderItemId,
			String orderCode,
			Long productId,
			String productName,
			String productSlug,
			String productImageUrl,
			String variantName,
			String deliveryGroup,
			int quantity,
			long lineTotalVnd,
			Long reviewId,
			String reviewStatus,
			boolean canCreateReview,
			boolean canViewReview,
			boolean reviewDeleted,
			boolean withinComplaintWindow,
			Long activeComplaintId,
			Long latestComplaintId,
			List<Long> complaintIds,
			boolean canCreateComplaint,
			boolean hasComplaints
	) {
	}

	public record OrderCardView(
			Order order,
			List<OrderItemView> items,
			String statusLabel,
			String statusClass,
			String paymentAlert,
			boolean paymentAlertDanger,
			String reviewBtnLabel,
			boolean reviewBtnPrimary,
			String complaintBtnLabel
	) {
	}

	public record OrderTimelineView(
			LocalDateTime placedAt,
			LocalDateTime preparingAt,
			boolean preparingDone,
			LocalDateTime shippingAt,
			boolean shippingDone,
			LocalDateTime completedAt,
			boolean completedDone,
			boolean terminated
	) {
	}
}
