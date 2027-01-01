package iostar.vn.web;

import iostar.vn.analytics.AnalyticsTrackingService;
import iostar.vn.auth.CustomUserDetails;
import iostar.vn.cart.CartDtos;
import iostar.vn.cart.CartService;
import iostar.vn.cart.SaleType;
import iostar.vn.common.ApiResponse;
import iostar.vn.common.BusinessException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/cart")
@RequiredArgsConstructor
public class CartRestController {

	public static final int MAX_GUEST_MERGE_ITEMS = 50;

	private final CartService cartService;
	private final AnalyticsTrackingService analyticsTrackingService;

	public record AddCartItemRequest(Long skuId, SaleType saleType, Long flashSaleId, int qty) {
	}

	public record UpdateQtyRequest(int qty) {
	}

	public record ToggleSelectRequest(boolean selected) {
	}

	@GetMapping
	public ResponseEntity<ApiResponse<CartDtos.CartView>> getCart(
			@AuthenticationPrincipal CustomUserDetails principal
	) {
		if (principal == null) {
			CartDtos.CartView empty = new CartDtos.CartView(List.of(), 0, 0, 0, 0L, 0, false, false, 0);
			return ResponseEntity.ok(ApiResponse.ok(empty));
		}
		return ResponseEntity.ok(ApiResponse.ok(cartService.getCartView(principal.getId())));
	}

	@PostMapping("/items")
	public ResponseEntity<ApiResponse<CartDtos.CartView>> addItem(
			@AuthenticationPrincipal CustomUserDetails principal,
			@RequestBody AddCartItemRequest req,
			HttpServletRequest servletRequest
	) {
		Long userId = requireUserId(principal);
		if (req == null) {
			throw new BusinessException("INVALID_REQUEST", HttpStatus.BAD_REQUEST, "Dữ liệu không hợp lệ");
		}
		CartDtos.CartView view = cartService.addItem(userId, req.skuId(), req.saleType(), req.flashSaleId(), req.qty());
		Long productId = view.items().stream()
				.filter(item -> req.skuId() != null && req.skuId().equals(item.skuId()))
				.map(CartDtos.CartLineView::productId)
				.findFirst()
				.orElse(null);
		analyticsTrackingService.trackAddToCart(servletRequest, userId, productId);
		return ResponseEntity.ok(ApiResponse.ok("Đã thêm vào giỏ hàng", view));
	}

	@PatchMapping("/items/{id}")
	public ResponseEntity<ApiResponse<CartDtos.CartView>> updateQty(
			@AuthenticationPrincipal CustomUserDetails principal,
			@PathVariable Long id,
			@RequestBody UpdateQtyRequest req
	) {
		Long userId = requireUserId(principal);
		if (req == null) {
			throw new BusinessException("INVALID_REQUEST", HttpStatus.BAD_REQUEST, "Dữ liệu không hợp lệ");
		}
		return ResponseEntity.ok(ApiResponse.ok(cartService.updateQuantity(userId, id, req.qty())));
	}

	@PatchMapping("/items/{id}/select")
	public ResponseEntity<ApiResponse<CartDtos.CartView>> toggleSelect(
			@AuthenticationPrincipal CustomUserDetails principal,
			@PathVariable Long id,
			@RequestBody ToggleSelectRequest req
	) {
		Long userId = requireUserId(principal);
		if (req == null) {
			throw new BusinessException("INVALID_REQUEST", HttpStatus.BAD_REQUEST, "Dữ liệu không hợp lệ");
		}
		return ResponseEntity.ok(ApiResponse.ok(cartService.toggleSelected(userId, id, req.selected())));
	}

	@PostMapping("/items/{id}/acknowledge-price")
	public ResponseEntity<ApiResponse<CartDtos.CartView>> acknowledgePrice(
			@AuthenticationPrincipal CustomUserDetails principal,
			@PathVariable Long id
	) {
		Long userId = requireUserId(principal);
		return ResponseEntity.ok(ApiResponse.ok(cartService.acknowledgePriceChange(userId, id)));
	}

	@DeleteMapping("/items/{id}")
	public ResponseEntity<ApiResponse<CartDtos.CartView>> removeItem(
			@AuthenticationPrincipal CustomUserDetails principal,
			@PathVariable Long id
	) {
		Long userId = requireUserId(principal);
		return ResponseEntity.ok(ApiResponse.ok(cartService.removeItem(userId, id)));
	}

	@PostMapping("/sync/merge")
	public ResponseEntity<ApiResponse<CartDtos.CartView>> mergeGuestCart(
			@AuthenticationPrincipal CustomUserDetails principal,
			@RequestBody List<CartDtos.GuestCartItem> guestItems
	) {
		Long userId = requireUserId(principal);
		if (guestItems != null && guestItems.size() > MAX_GUEST_MERGE_ITEMS) {
			throw new BusinessException(
					"GUEST_CART_TOO_LARGE",
					HttpStatus.BAD_REQUEST,
					"Giỏ hàng tạm vượt quá giới hạn tối đa " + MAX_GUEST_MERGE_ITEMS + " dòng sản phẩm"
			);
		}
		CartDtos.CartView merged = cartService.mergeGuestCart(userId, guestItems);
		return ResponseEntity.ok(ApiResponse.ok("Đã đồng bộ giỏ hàng", merged));
	}

	private static Long requireUserId(CustomUserDetails principal) {
		if (principal == null) {
			throw new BusinessException("UNAUTHORIZED", HttpStatus.UNAUTHORIZED, "Vui lòng đăng nhập để tiếp tục");
		}
		return principal.getId();
	}
}
