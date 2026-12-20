package iostar.vn.cart;

import iostar.vn.auth.User;
import iostar.vn.auth.UserRepository;
import iostar.vn.catalog.DeliveryGroup;
import iostar.vn.catalog.Product;
import iostar.vn.catalog.ProductSku;
import iostar.vn.catalog.ProductSkuRepository;
import iostar.vn.catalog.ProductStatus;
import iostar.vn.common.BusinessException;
import iostar.vn.flashsale.FlashSaleCampaign;
import iostar.vn.flashsale.FlashSaleCampaignRepository;
import iostar.vn.flashsale.FlashSaleService;
import iostar.vn.inventory.BatchStatus;
import iostar.vn.inventory.BatchStatusResolver;
import iostar.vn.inventory.InventoryService;
import iostar.vn.inventory.ProductBatch;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class CartService {

	private final CartItemRepository cartItemRepository;
	private final UserRepository userRepository;
	private final ProductSkuRepository productSkuRepository;
	private final FlashSaleCampaignRepository flashSaleCampaignRepository;
	private final InventoryService inventoryService;
	private final FlashSaleService flashSaleService;
	private final BatchStatusResolver batchStatusResolver;
	private final Clock clock;

	@Transactional
	public CartDtos.CartView getCartView(Long userId) {
		if (userId == null) {
			return emptyCartView();
		}

		List<CartItem> items = cartItemRepository.findByUserIdOrderByCreatedAtAscIdAsc(userId);
		if (items.isEmpty()) {
			return emptyCartView();
		}

		LocalDateTime now = LocalDateTime.now(clock);
		LocalDate today = now.toLocalDate();

		Set<Long> regularSkuIds = new LinkedHashSet<>();
		for (CartItem item : items) {
			if (item.getSaleType() == SaleType.REGULAR) {
				regularSkuIds.add(item.getSku().getId());
			}
		}
		Map<Long, Integer> regularAvailableMap = regularSkuIds.isEmpty()
				? Map.of()
				: inventoryService.getRegularAvailableMapForSkus(regularSkuIds);

		List<CartDtos.CartLineView> lines = new ArrayList<>(items.size());
		int totalQuantity = 0;
		int selectedCount = 0;
		long subtotalVnd = 0L;
		int totalWeightGrams = 0;
		boolean containsFresh = false;
		boolean hasExceptions = false;
		int totalMaxSelectableMore = 0;

		for (CartItem item : items) {
			LineDiagnosis diagnosis = diagnoseItem(item, regularAvailableMap, now, today);
			boolean dirty = false;

			if (diagnosis.status() != CartLineStatus.OK) {
				hasExceptions = true;
				if (item.isSelected()) {
					item.setSelected(false);
					dirty = true;
				}
				if (diagnosis.status() == CartLineStatus.PRICE_CHANGED && item.isPriceChangeAcknowledged()) {
					item.setPriceChangeAcknowledged(false);
					dirty = true;
				}
			}

			if (dirty) {
				item.setUpdatedAt(now);
				cartItemRepository.save(item);
			}

			boolean effectiveSelected = item.isSelected() && diagnosis.status() == CartLineStatus.OK;
			long lineTotalVnd = diagnosis.liveUnitPriceVnd() * item.getQuantity();
			int maxSelectableMore = diagnosis.status() == CartLineStatus.OK
					? Math.max(0, diagnosis.maxSelectableQty() - item.getQuantity())
					: 0;

			totalQuantity += item.getQuantity();
			totalMaxSelectableMore += maxSelectableMore;

			if (effectiveSelected) {
				selectedCount++;
				subtotalVnd += lineTotalVnd;
				totalWeightGrams += item.getSku().getWeightGrams() * item.getQuantity();
				if (item.getSku().getProduct().getDeliveryGroup() == DeliveryGroup.FRESH) {
					containsFresh = true;
				}
			}

			ProductSku sku = item.getSku();
			Product product = sku.getProduct();
			FlashSaleCampaign campaign = item.getFlashSaleCampaign();

			lines.add(new CartDtos.CartLineView(
					item.getId(),
					item.getLineKey(),
					sku.getId(),
					sku.getSkuCode(),
					product.getId(),
					product.getName(),
					product.getSlug(),
					sku.getVariantName(),
					sku.getUnit(),
					product.getPrimaryImageUrl(),
					product.getDeliveryGroup(),
					sku.getWeightGrams(),
					item.getSaleType(),
					campaign != null ? campaign.getId() : null,
					campaign != null ? campaign.getTitle() : null,
					item.getQuantity(),
					effectiveSelected,
					item.getUnitPriceSnapshotVnd(),
					diagnosis.liveUnitPriceVnd(),
					lineTotalVnd,
					diagnosis.availableQty(),
					diagnosis.maxQtyPerUser(),
					diagnosis.maxSelectableQty(),
					maxSelectableMore,
					diagnosis.status(),
					diagnosis.message(),
					item.isPriceChangeAcknowledged(),
					diagnosis.status() == CartLineStatus.OK,
					campaign != null ? campaign.getEndAt() : null
			));
		}

		return new CartDtos.CartView(
				lines,
				lines.size(),
				totalQuantity,
				selectedCount,
				subtotalVnd,
				totalWeightGrams,
				containsFresh,
				hasExceptions,
				totalMaxSelectableMore
		);
	}

	@Transactional
	public CartDtos.CartView addItem(Long userId, Long skuId, SaleType saleType, Long flashSaleId, int qty) {
		User user = requireUser(userId);
		if (qty <= 0) {
			throw new BusinessException("INVALID_QTY", HttpStatus.BAD_REQUEST, "Số lượng phải lớn hơn 0");
		}
		if (skuId == null) {
			throw new BusinessException("INVALID_SKU", HttpStatus.BAD_REQUEST, "Vui lòng chọn phân loại sản phẩm");
		}

		ProductSku sku = productSkuRepository.findById(skuId)
				.orElseThrow(() -> new BusinessException("SKU_NOT_FOUND", HttpStatus.NOT_FOUND, "Không tìm thấy SKU sản phẩm"));
		Product product = sku.getProduct();
		if (!sku.isActive() || product.getStatus() != ProductStatus.ACTIVE) {
			throw new BusinessException("SKU_UNAVAILABLE", HttpStatus.BAD_REQUEST, "Sản phẩm hiện không còn kinh doanh");
		}

		SaleType effectiveSaleType = saleType != null ? saleType : SaleType.REGULAR;
		LocalDateTime now = LocalDateTime.now(clock);
		LocalDate today = now.toLocalDate();

		if (effectiveSaleType == SaleType.FLASH_SALE) {
			if (flashSaleId == null) {
				throw new BusinessException("INVALID_FLASH_SALE", HttpStatus.BAD_REQUEST, "Thiếu mã chiến dịch Flash Sale");
			}
			FlashSaleCampaign campaign = flashSaleCampaignRepository.findByIdWithDetails(flashSaleId)
					.orElseThrow(() -> new BusinessException("FLASH_SALE_NOT_FOUND", HttpStatus.NOT_FOUND,
							"Không tìm thấy chiến dịch Flash Sale"));

			if (!campaign.getBatch().getSku().getId().equals(sku.getId())) {
				throw new BusinessException("FLASH_SALE_SKU_MISMATCH", HttpStatus.BAD_REQUEST,
						"Chiến dịch Flash Sale không áp dụng cho SKU này");
			}
			if (!isCampaignActiveNow(campaign, sku, product, now, today)) {
				throw new BusinessException("FLASH_SALE_ENDED", HttpStatus.CONFLICT,
						"Chương trình Flash Sale đã kết thúc hoặc lô hàng không còn đủ điều kiện");
			}

			int available = flashSaleService.getSaleAvailable(campaign, campaign.getBatch());
			if (available <= 0) {
				throw new BusinessException("OUT_OF_STOCK", HttpStatus.CONFLICT, "Suất Flash Sale đã hết hàng");
			}

			String lineKey = CartItem.buildLineKey(SaleType.FLASH_SALE, sku.getId(), campaign.getId());
			CartItem existing = cartItemRepository.findByUserIdAndLineKey(userId, lineKey).orElse(null);
			long newQty = (existing != null ? existing.getQuantity() : 0L) + qty;
			if (newQty > campaign.getMaxQtyPerUser()) {
				throw new BusinessException("FLASH_SALE_QUOTA_EXCEEDED", HttpStatus.CONFLICT,
						"Mỗi khách hàng chỉ được mua tối đa " + campaign.getMaxQtyPerUser() + " sản phẩm Flash Sale này");
			}
			if (newQty > available) {
				throw new BusinessException("INSUFFICIENT_STOCK", HttpStatus.CONFLICT,
						"Chỉ còn " + available + " suất Flash Sale khả dụng");
			}

			if (existing == null) {
				existing = CartItem.builder()
						.user(user)
						.sku(sku)
						.saleType(SaleType.FLASH_SALE)
						.flashSaleCampaign(campaign)
						.lineKey(lineKey)
						.createdAt(now)
						.build();
			}
			existing.setQuantity((int) newQty);
			existing.setUnitPriceSnapshotVnd(campaign.getSalePriceVnd());
			existing.setPriceChangeAcknowledged(false);
			existing.setSelected(true);
			existing.setUpdatedAt(now);
			cartItemRepository.save(existing);
		} else {
			int available = inventoryService.getRegularAvailableBySku(sku.getId());
			if (available <= 0) {
				throw new BusinessException("OUT_OF_STOCK", HttpStatus.CONFLICT, "Sản phẩm tạm hết hàng");
			}

			String lineKey = CartItem.buildLineKey(SaleType.REGULAR, sku.getId(), null);
			CartItem existing = cartItemRepository.findByUserIdAndLineKey(userId, lineKey).orElse(null);
			long newQty = (existing != null ? existing.getQuantity() : 0L) + qty;
			if (newQty > available) {
				throw new BusinessException("INSUFFICIENT_STOCK", HttpStatus.CONFLICT,
						"Chỉ còn " + available + " sản phẩm khả dụng trong kho");
			}

			if (existing == null) {
				existing = CartItem.builder()
						.user(user)
						.sku(sku)
						.saleType(SaleType.REGULAR)
						.flashSaleCampaign(null)
						.lineKey(lineKey)
						.createdAt(now)
						.build();
			}
			existing.setQuantity((int) newQty);
			existing.setUnitPriceSnapshotVnd(sku.getPriceVnd());
			existing.setPriceChangeAcknowledged(false);
			existing.setSelected(true);
			existing.setUpdatedAt(now);
			cartItemRepository.save(existing);
		}

		return getCartView(userId);
	}

	@Transactional
	public CartDtos.CartView updateQuantity(Long userId, Long cartItemId, int qty) {
		CartItem item = requireOwnedItem(userId, cartItemId);
		if (qty <= 0) {
			throw new BusinessException("INVALID_QTY", HttpStatus.BAD_REQUEST, "Số lượng phải lớn hơn 0");
		}

		LocalDateTime now = LocalDateTime.now(clock);
		LocalDate today = now.toLocalDate();
		ProductSku sku = item.getSku();
		Product product = sku.getProduct();

		if (item.getSaleType() == SaleType.FLASH_SALE) {
			FlashSaleCampaign campaign = item.getFlashSaleCampaign();
			if (!isCampaignActiveNow(campaign, sku, product, now, today)) {
				throw new BusinessException("FLASH_SALE_ENDED", HttpStatus.CONFLICT,
						"Chương trình Flash Sale đã kết thúc");
			}
			int available = flashSaleService.getSaleAvailable(campaign, campaign.getBatch());
			if (available <= 0) {
				throw new BusinessException("OUT_OF_STOCK", HttpStatus.CONFLICT, "Suất Flash Sale đã hết hàng");
			}
			int maxAllowed = Math.min(available, campaign.getMaxQtyPerUser());
			if (qty > maxAllowed) {
				throw new BusinessException("FLASH_SALE_QUOTA_EXCEEDED", HttpStatus.CONFLICT,
						"Số lượng Flash Sale tối đa được chọn là " + maxAllowed);
			}
		} else {
			if (!sku.isActive() || product.getStatus() != ProductStatus.ACTIVE) {
				throw new BusinessException("OUT_OF_STOCK", HttpStatus.CONFLICT, "Sản phẩm hiện không còn kinh doanh");
			}
			int available = inventoryService.getRegularAvailableBySku(sku.getId());
			if (available <= 0) {
				throw new BusinessException("OUT_OF_STOCK", HttpStatus.CONFLICT, "Sản phẩm tạm hết hàng");
			}
			if (qty > available) {
				throw new BusinessException("INSUFFICIENT_STOCK", HttpStatus.CONFLICT,
						"Chỉ còn " + available + " sản phẩm khả dụng trong kho");
			}
		}

		item.setQuantity(qty);
		item.setUpdatedAt(now);
		cartItemRepository.save(item);
		return getCartView(userId);
	}

	@Transactional
	public CartDtos.CartView toggleSelected(Long userId, Long cartItemId, boolean selected) {
		CartItem item = requireOwnedItem(userId, cartItemId);
		LocalDateTime now = LocalDateTime.now(clock);
		LocalDate today = now.toLocalDate();

		if (selected) {
			Map<Long, Integer> stockMap = item.getSaleType() == SaleType.REGULAR
					? Map.of(item.getSku().getId(), inventoryService.getRegularAvailableBySku(item.getSku().getId()))
					: Map.of();
			LineDiagnosis diagnosis = diagnoseItem(item, stockMap, now, today);
			if (diagnosis.status() != CartLineStatus.OK) {
				throw new BusinessException("CART_LINE_NOT_SELECTABLE", HttpStatus.BAD_REQUEST, diagnosis.message());
			}
		}

		item.setSelected(selected);
		item.setUpdatedAt(now);
		cartItemRepository.save(item);
		return getCartView(userId);
	}

	@Transactional
	public CartDtos.CartView acknowledgePriceChange(Long userId, Long cartItemId) {
		CartItem item = requireOwnedItem(userId, cartItemId);
		LocalDateTime now = LocalDateTime.now(clock);

		long livePrice = resolveLivePrice(item);
		item.setUnitPriceSnapshotVnd(livePrice);
		item.setPriceChangeAcknowledged(true);
		item.setSelected(true);
		item.setUpdatedAt(now);
		cartItemRepository.save(item);

		return getCartView(userId);
	}

	@Transactional
	public CartDtos.CartView removeItem(Long userId, Long cartItemId) {
		CartItem item = requireOwnedItem(userId, cartItemId);
		cartItemRepository.delete(item);
		return getCartView(userId);
	}

	@Transactional
	public CartDtos.CartView mergeGuestCart(Long userId, List<CartDtos.GuestCartItem> guestItems) {
		User user = requireUser(userId);
		if (guestItems == null || guestItems.isEmpty()) {
			return getCartView(userId);
		}

		LocalDateTime now = LocalDateTime.now(clock);
		LocalDate today = now.toLocalDate();

		Map<String, CartItem> existingByLineKey = new HashMap<>();
		for (CartItem item : cartItemRepository.findByUserIdOrderByCreatedAtAscIdAsc(userId)) {
			existingByLineKey.put(item.getLineKey(), item);
		}

		for (CartDtos.GuestCartItem guest : guestItems) {
			if (guest == null || guest.qty() <= 0 || guest.skuId() == null) {
				continue;
			}

			ProductSku sku = productSkuRepository.findById(guest.skuId()).orElse(null);
			if (sku == null || !sku.isActive() || sku.getProduct() == null
					|| sku.getProduct().getStatus() != ProductStatus.ACTIVE) {
				continue;
			}

			Product product = sku.getProduct();
			SaleType saleType = guest.saleType() != null ? guest.saleType() : SaleType.REGULAR;

			if (saleType == SaleType.FLASH_SALE) {
				if (guest.flashSaleId() == null) {
					continue;
				}
				FlashSaleCampaign campaign = flashSaleCampaignRepository.findByIdWithDetails(guest.flashSaleId())
						.orElse(null);
				if (campaign == null || !campaign.getBatch().getSku().getId().equals(sku.getId())) {
					continue;
				}
				if (!isCampaignActiveNow(campaign, sku, product, now, today)) {
					continue;
				}

				int available = flashSaleService.getSaleAvailable(campaign, campaign.getBatch());
				int maxAllowed = Math.min(available, campaign.getMaxQtyPerUser());
				if (maxAllowed <= 0) {
					continue;
				}

				long livePrice = campaign.getSalePriceVnd();
				String lineKey = CartItem.buildLineKey(SaleType.FLASH_SALE, sku.getId(), campaign.getId());
				CartItem existing = existingByLineKey.get(lineKey);
				int existingQty = existing != null ? existing.getQuantity() : 0;
				int clampedQty = (int) Math.min((long) existingQty + guest.qty(), maxAllowed);

				CartItem merged = applyGuestMerge(
						user, existing, sku, SaleType.FLASH_SALE, campaign, lineKey,
						clampedQty, livePrice, guest.unitPriceSnapshotVnd(), now);
				CartItem saved = cartItemRepository.save(merged);
				existingByLineKey.put(lineKey, saved);
			} else {
				int available = inventoryService.getRegularAvailableBySku(sku.getId());
				if (available <= 0) {
					continue;
				}

				long livePrice = sku.getPriceVnd();
				String lineKey = CartItem.buildLineKey(SaleType.REGULAR, sku.getId(), null);
				CartItem existing = existingByLineKey.get(lineKey);
				int existingQty = existing != null ? existing.getQuantity() : 0;
				int clampedQty = (int) Math.min((long) existingQty + guest.qty(), available);

				CartItem merged = applyGuestMerge(
						user, existing, sku, SaleType.REGULAR, null, lineKey,
						clampedQty, livePrice, guest.unitPriceSnapshotVnd(), now);
				CartItem saved = cartItemRepository.save(merged);
				existingByLineKey.put(lineKey, saved);
			}
		}

		return getCartView(userId);
	}

	@Transactional(readOnly = true)
	public int countItems(Long userId) {
		if (userId == null) {
			return 0;
		}
		return cartItemRepository.sumQuantityByUserId(userId);
	}

	private CartItem applyGuestMerge(
			User user,
			CartItem existing,
			ProductSku sku,
			SaleType saleType,
			FlashSaleCampaign campaign,
			String lineKey,
			int clampedQty,
			long livePrice,
			Long guestSnapshotVnd,
			LocalDateTime now
	) {
		boolean guestPriceMismatch = guestSnapshotVnd != null && guestSnapshotVnd != livePrice;
		boolean existingPriceMismatch = existing != null && existing.getUnitPriceSnapshotVnd() != livePrice;

		CartItem target = existing != null
				? existing
				: CartItem.builder()
						.user(user)
						.sku(sku)
						.saleType(saleType)
						.flashSaleCampaign(campaign)
						.lineKey(lineKey)
						.createdAt(now)
						.build();

		target.setQuantity(clampedQty);
		if (guestPriceMismatch) {
			target.setUnitPriceSnapshotVnd(guestSnapshotVnd);
			target.setPriceChangeAcknowledged(false);
			target.setSelected(false);
		} else if (existingPriceMismatch) {
			target.setPriceChangeAcknowledged(false);
			target.setSelected(false);
		} else {
			target.setUnitPriceSnapshotVnd(livePrice);
			target.setPriceChangeAcknowledged(false);
			target.setSelected(existing == null || existing.isSelected());
		}
		target.setUpdatedAt(now);
		return target;
	}

	private LineDiagnosis diagnoseItem(
			CartItem item,
			Map<Long, Integer> regularAvailableMap,
			LocalDateTime now,
			LocalDate today
	) {
		ProductSku sku = item.getSku();
		Product product = sku.getProduct();
		boolean skuActive = sku.isActive() && product.getStatus() == ProductStatus.ACTIVE;

		if (item.getSaleType() == SaleType.FLASH_SALE) {
			FlashSaleCampaign campaign = item.getFlashSaleCampaign();
			long livePrice = campaign != null ? campaign.getSalePriceVnd() : sku.getPriceVnd();
			Integer maxQtyPerUser = campaign != null ? campaign.getMaxQtyPerUser() : null;

			if (!isCampaignActiveNow(campaign, sku, product, now, today)) {
				return new LineDiagnosis(
						CartLineStatus.FLASH_SALE_ENDED,
						"Chương trình Flash Sale đã kết thúc hoặc lô hàng đã hết hạn",
						livePrice, 0, maxQtyPerUser, 0);
			}

			int available = flashSaleService.getSaleAvailable(campaign, campaign.getBatch());
			int maxSelectable = Math.max(0, Math.min(available, campaign.getMaxQtyPerUser()));

			if (available <= 0) {
				return new LineDiagnosis(
						CartLineStatus.OUT_OF_STOCK,
						"Suất Flash Sale đã hết hàng",
						livePrice, 0, maxQtyPerUser, 0);
			}
			if (item.getUnitPriceSnapshotVnd() != livePrice) {
				return new LineDiagnosis(
						CartLineStatus.PRICE_CHANGED,
						"Giá Flash Sale đã thay đổi. Vui lòng xác nhận giá mới trước khi đặt hàng",
						livePrice, available, maxQtyPerUser, maxSelectable);
			}
			if (item.getQuantity() > maxSelectable) {
				return new LineDiagnosis(
						CartLineStatus.QUOTA_EXCEEDED,
						"Số lượng vượt quá giới hạn khả dụng (" + maxSelectable + ")",
						livePrice, available, maxQtyPerUser, maxSelectable);
			}
			return new LineDiagnosis(CartLineStatus.OK, null, livePrice, available, maxQtyPerUser, maxSelectable);
		}

		long livePrice = sku.getPriceVnd();
		int available = skuActive ? Math.max(0, regularAvailableMap.getOrDefault(sku.getId(), 0)) : 0;

		if (!skuActive || available <= 0) {
			return new LineDiagnosis(
					CartLineStatus.OUT_OF_STOCK,
					"Sản phẩm tạm hết hàng hoặc ngừng kinh doanh",
					livePrice, 0, null, 0);
		}
		if (item.getUnitPriceSnapshotVnd() != livePrice) {
			return new LineDiagnosis(
					CartLineStatus.PRICE_CHANGED,
					"Giá sản phẩm đã thay đổi. Vui lòng xác nhận giá mới trước khi đặt hàng",
					livePrice, available, null, available);
		}
		if (item.getQuantity() > available) {
			return new LineDiagnosis(
					CartLineStatus.QUOTA_EXCEEDED,
					"Số lượng vượt quá tồn kho khả dụng (" + available + ")",
					livePrice, available, null, available);
		}
		return new LineDiagnosis(CartLineStatus.OK, null, livePrice, available, null, available);
	}

	private boolean isCampaignActiveNow(
			FlashSaleCampaign campaign,
			ProductSku sku,
			Product product,
			LocalDateTime now,
			LocalDate today
	) {
		if (campaign == null || !campaign.isActive()) {
			return false;
		}
		if (!sku.isActive() || product.getStatus() != ProductStatus.ACTIVE) {
			return false;
		}
		if (now.isBefore(campaign.getStartAt()) || now.isAfter(campaign.getEndAt())) {
			return false;
		}
		ProductBatch batch = campaign.getBatch();
		if (batch == null) {
			return false;
		}
		// Dynamically resolve batch status instead of trusting only persisted batch.status
		BatchStatus resolvedStatus = batchStatusResolver.resolveStatus(batch, sku, product, today);
		return resolvedStatus == BatchStatus.NEAR_EXPIRY;
	}

	private long resolveLivePrice(CartItem item) {
		if (item.getSaleType() == SaleType.FLASH_SALE && item.getFlashSaleCampaign() != null) {
			return item.getFlashSaleCampaign().getSalePriceVnd();
		}
		return item.getSku().getPriceVnd();
	}

	private User requireUser(Long userId) {
		if (userId == null) {
			throw new BusinessException("UNAUTHENTICATED", HttpStatus.UNAUTHORIZED, "Vui lòng đăng nhập");
		}
		return userRepository.findById(userId)
				.orElseThrow(() -> new BusinessException("USER_NOT_FOUND", HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản"));
	}

	private CartItem requireOwnedItem(Long userId, Long cartItemId) {
		if (userId == null) {
			throw new BusinessException("UNAUTHENTICATED", HttpStatus.UNAUTHORIZED, "Vui lòng đăng nhập");
		}
		if (cartItemId == null) {
			throw new BusinessException("CART_ITEM_NOT_FOUND", HttpStatus.NOT_FOUND, "Không tìm thấy sản phẩm trong giỏ hàng");
		}
		CartItem item = cartItemRepository.findByIdWithDetails(cartItemId)
				.orElseThrow(() -> new BusinessException("CART_ITEM_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy sản phẩm trong giỏ hàng"));
		if (!item.getUser().getId().equals(userId)) {
			throw new BusinessException("FORBIDDEN", HttpStatus.FORBIDDEN,
					"Bạn không có quyền thao tác trên giỏ hàng của người dùng khác");
		}
		return item;
	}

	private static CartDtos.CartView emptyCartView() {
		return new CartDtos.CartView(List.of(), 0, 0, 0, 0L, 0, false, false, 0);
	}

	private record LineDiagnosis(
			CartLineStatus status,
			String message,
			long liveUnitPriceVnd,
			int availableQty,
			Integer maxQtyPerUser,
			int maxSelectableQty
	) {
	}
}
