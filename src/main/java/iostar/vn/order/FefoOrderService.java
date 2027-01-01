package iostar.vn.order;

import iostar.vn.auth.User;
import iostar.vn.auth.UserRepository;
import iostar.vn.cart.CartItemRepository;
import iostar.vn.cart.SaleType;
import iostar.vn.catalog.DeliveryGroup;
import iostar.vn.catalog.Product;
import iostar.vn.catalog.ProductSku;
import iostar.vn.catalog.ProductSkuRepository;
import iostar.vn.catalog.ProductStatus;
import iostar.vn.common.AuditService;
import iostar.vn.common.AuditSeverity;
import iostar.vn.common.BusinessException;
import iostar.vn.flashsale.FlashSaleCampaign;
import iostar.vn.flashsale.FlashSaleCampaignRepository;
import iostar.vn.inventory.BatchStatus;
import iostar.vn.inventory.BatchStatusResolver;
import iostar.vn.inventory.Br175Evaluator;
import iostar.vn.inventory.ProductBatch;
import iostar.vn.inventory.ProductBatchRepository;
import iostar.vn.settings.SystemSettingsService;
import iostar.vn.shipping.DeliveryMode;
import iostar.vn.shipping.ShippingQuote;
import iostar.vn.shipping.ShippingService;
import iostar.vn.voucher.VoucherService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class FefoOrderService {

	private static final DateTimeFormatter ORDER_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd");
	private static final Set<OrderStatus> EXCLUDED_FLASH_SALE_STATUSES =
			EnumSet.of(OrderStatus.CANCELLED, OrderStatus.FAILED);

	private static final Comparator<ProductBatch> FEFO_COMPARATOR = Comparator
			.comparing(ProductBatch::getExpiryDate)
			.thenComparing(ProductBatch::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder()))
			.thenComparing(ProductBatch::getId);

	private final OrderRepository orderRepository;
	private final CartItemRepository cartItemRepository;
	private final UserRepository userRepository;
	private final ProductSkuRepository productSkuRepository;
	private final ProductBatchRepository productBatchRepository;
	private final FlashSaleCampaignRepository flashSaleCampaignRepository;
	private final BatchStatusResolver batchStatusResolver;
	private final Br175Evaluator br175Evaluator;
	private final ShippingService shippingService;
	private final SystemSettingsService systemSettingsService;
	private final AuditService auditService;
	private final VoucherService voucherService;
	private final PlatformTransactionManager transactionManager;
	private final Clock clock;

	public String computeCanonicalCartHash(CheckoutDtos.CheckoutRequest req) {
		if (req == null) {
			throw new BusinessException("INVALID_CHECKOUT_REQUEST", HttpStatus.BAD_REQUEST,
					"Yêu cầu đặt hàng không hợp lệ");
		}

		List<CheckoutDtos.CheckoutLineRequest> sortedLines = new ArrayList<>();
		if (req.lines() != null) {
			for (CheckoutDtos.CheckoutLineRequest line : req.lines()) {
				if (line != null) {
					sortedLines.add(line);
				}
			}
		}
		sortedLines.sort(Comparator
				.comparing(CheckoutDtos.CheckoutLineRequest::canonicalLineKey)
				.thenComparing(l -> l.saleType() != null ? l.saleType().name() : "")
				.thenComparing(l -> l.skuId() != null ? l.skuId() : -1L)
				.thenComparing(l -> l.flashSaleId() != null ? l.flashSaleId() : -1L)
				.thenComparingInt(CheckoutDtos.CheckoutLineRequest::quantity));

		StringBuilder canonical = new StringBuilder(512);
		appendField(canonical, "recipientName", norm(req.recipientName()));
		appendField(canonical, "recipientPhone", norm(req.recipientPhone()));
		appendField(canonical, "provinceId", req.provinceId() != null ? req.provinceId().toString() : "");
		appendField(canonical, "provinceName", norm(req.provinceName()));
		appendField(canonical, "districtId", req.districtId() != null ? req.districtId().toString() : "");
		appendField(canonical, "districtName", norm(req.districtName()));
		appendField(canonical, "wardCode", norm(req.wardCode()));
		appendField(canonical, "wardName", norm(req.wardName()));
		appendField(canonical, "addressLine", norm(req.addressLine()));
		appendField(canonical, "deliveryMode", req.deliveryMode() != null ? req.deliveryMode().name() : "");
		appendField(canonical, "paymentMethod", req.paymentMethod() != null ? req.paymentMethod().name() : "");
		appendField(canonical, "note", norm(req.note()));
		appendField(canonical, "voucherCode", norm(req.voucherCode()).toUpperCase(Locale.ROOT));

		StringBuilder linesPayload = new StringBuilder(256);
		for (int i = 0; i < sortedLines.size(); i++) {
			CheckoutDtos.CheckoutLineRequest line = sortedLines.get(i);
			if (i > 0) {
				linesPayload.append(';');
			}
			SaleType saleType = line.saleType() != null ? line.saleType() : SaleType.REGULAR;
			linesPayload.append(line.canonicalLineKey())
					.append('|').append(saleType.name())
					.append('|').append(line.skuId() != null ? line.skuId() : "")
					.append('|').append(line.flashSaleId() != null ? line.flashSaleId() : "")
					.append('|').append(line.quantity())
					.append('|').append(line.unitPriceSnapshotVnd() != null ? line.unitPriceSnapshotVnd() : "");
		}
		appendField(canonical, "lines", linesPayload.toString());

		return sha256Hex(canonical.toString());
	}

	/**
	 * Deliberately NOT annotated with @Transactional so that a DataIntegrityViolationException
	 * caused by simultaneous double-click inserts hitting UNIQUE(user_id, idempotency_key)
	 * can be caught outside the aborted transaction and resolved in a clean REQUIRES_NEW read.
	 */
	public CheckoutDtos.CheckoutResult placeOrder(Long userId, CheckoutDtos.CheckoutRequest req) {
		validateBasicRequest(userId, req);
		String normalizedIdemKey = req.idempotencyKey().trim();

		// Step (1a): Compute canonical cart_hash DIRECTLY from request payload BEFORE reading cart_items
		String cartHash = computeCanonicalCartHash(req);

		TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
		try {
			return txTemplate.execute(status -> placeOrderInTransaction(userId, normalizedIdemKey, req, cartHash));
		} catch (DataIntegrityViolationException ex) {
			return resolveConcurrentIdempotencyConflict(userId, normalizedIdemKey, cartHash, ex);
		}
	}

	@Transactional(readOnly = true)
	public int countUserFlashSaleQty(Long userId, Long flashSaleId) {
		if (userId == null || flashSaleId == null) {
			return 0;
		}
		return orderRepository.sumFlashSaleQuantityByUserAndCampaignExcludingStatuses(
				userId, flashSaleId, EXCLUDED_FLASH_SALE_STATUSES);
	}

	private CheckoutDtos.CheckoutResult placeOrderInTransaction(
			Long userId,
			String idempotencyKey,
			CheckoutDtos.CheckoutRequest req,
			String cartHash
	) {
		// Step (1b): Check (userId, idempotencyKey) BEFORE reading cart_items
		Order existing = orderRepository.findByUserIdAndIdempotencyKey(userId, idempotencyKey).orElse(null);
		if (existing != null) {
			return verifyReplayOrConflict(existing, cartHash);
		}

		User user = userRepository.findById(userId)
				.orElseThrow(() -> new BusinessException("USER_NOT_FOUND", HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản"));

		// Step (2): Enforce PENDING order cap independently per PaymentMethod
		String limitKey = req.paymentMethod() == PaymentMethod.COD
				? "LIMIT_MAX_PENDING_COD"
				: "LIMIT_MAX_PENDING_VNPAY";
		int maxPending = systemSettingsService.getInt(limitKey);
		long currentPending = orderRepository.countByUserIdAndOrderStatusAndPaymentMethod(
				userId, OrderStatus.PENDING, req.paymentMethod());
		if (currentPending >= maxPending) {
			throw new BusinessException(
					"PENDING_ORDER_CAP_EXCEEDED",
					HttpStatus.BAD_REQUEST,
					"Bạn đang có tối đa " + maxPending + " đơn hàng " + req.paymentMethod().name()
							+ " ở trạng thái chờ xử lý (PENDING). Vui lòng hoàn tất hoặc hủy đơn trước khi đặt thêm."
			);
		}

		LocalDateTime now = LocalDateTime.now(clock);
		LocalDate today = now.toLocalDate();

		// Normalize and validate requested lines (reject duplicate lineKeys)
		List<PreparedLine> preparedLines = prepareLines(req.lines());
		Set<Long> regularSkuIds = new LinkedHashSet<>();
		Set<Long> candidateCampaignIds = new TreeSet<>();
		Set<Long> candidateBatchIds = new TreeSet<>();

		long subtotalVnd = 0L;
		int totalWeightGrams = 0;
		boolean containsFresh = false;

		for (PreparedLine pl : preparedLines) {
			ProductSku sku = productSkuRepository.findById(pl.skuId)
					.orElseThrow(() -> new BusinessException("SKU_NOT_FOUND", HttpStatus.NOT_FOUND,
							"Không tìm thấy SKU sản phẩm"));
			Product product = sku.getProduct();
			if (!sku.isActive() || product.getStatus() != ProductStatus.ACTIVE) {
				throw new BusinessException("SKU_UNAVAILABLE", HttpStatus.BAD_REQUEST,
						"Sản phẩm " + product.getName() + " hiện không còn kinh doanh");
			}
			pl.sku = sku;
			pl.product = product;

			if (pl.saleType == SaleType.FLASH_SALE) {
				if (pl.flashSaleId == null) {
					throw new BusinessException("INVALID_FLASH_SALE", HttpStatus.BAD_REQUEST,
							"Thiếu mã chiến dịch Flash Sale");
				}
				// Scalar projection avoids loading ProductBatch / FlashSaleCampaign into L1 cache before locking
				FlashSaleCampaignRepository.FlashSaleCheckoutRef ref = flashSaleCampaignRepository
						.findCheckoutRefById(pl.flashSaleId)
						.orElseThrow(() -> new BusinessException("FLASH_SALE_NOT_FOUND", HttpStatus.NOT_FOUND,
								"Không tìm thấy chiến dịch Flash Sale"));
				if (!ref.skuId().equals(sku.getId())) {
					throw new BusinessException("FLASH_SALE_SKU_MISMATCH", HttpStatus.BAD_REQUEST,
							"Chiến dịch Flash Sale không áp dụng cho SKU này");
				}
				candidateCampaignIds.add(ref.campaignId());
				candidateBatchIds.add(ref.batchId());
				pl.unitPriceVnd = ref.salePriceVnd();
			} else {
				regularSkuIds.add(sku.getId());
				pl.unitPriceVnd = sku.getPriceVnd();
			}

			if (pl.unitPriceSnapshotVnd != null && pl.unitPriceSnapshotVnd != pl.unitPriceVnd) {
				throw new BusinessException("PRICE_CHANGED", HttpStatus.CONFLICT,
						"Giá sản phẩm " + product.getName() + " đã thay đổi. Vui lòng cập nhật giỏ hàng");
			}

			subtotalVnd += pl.unitPriceVnd * pl.quantity;
			totalWeightGrams += sku.getWeightGrams() * pl.quantity;
			if (product.getDeliveryGroup() == DeliveryGroup.FRESH) {
				containsFresh = true;
			}
		}

		// Step (3): Quote shipping and validate D4 rules
		int effectiveDistrictId = req.districtId() != null ? req.districtId() : 0;
		if (req.deliveryMode() != DeliveryMode.WAREHOUSE_PICKUP && req.districtId() == null) {
			throw new BusinessException("MISSING_DISTRICT", HttpStatus.BAD_REQUEST,
					"Vui lòng chọn quận/huyện nhận hàng");
		}
		ShippingQuote shippingQuote = shippingService.quote(
				effectiveDistrictId,
				req.wardCode(),
				totalWeightGrams,
				subtotalVnd,
				containsFresh,
				req.deliveryMode()
		);

		// Gather candidate SAFE batch IDs (scalar IDs only so L1 cache is never populated before locking!)
		if (!regularSkuIds.isEmpty()) {
			candidateBatchIds.addAll(
					productBatchRepository.findAvailableIdsBySkuIdsAndStatus(regularSkuIds, BatchStatus.SAFE)
			);
		}

		// Step (4): Strictly acquire locks in order: ALL product_batches (id ASC), THEN ALL flash_sale_campaigns (id ASC)
		Map<Long, ProductBatch> lockedBatchesById = new HashMap<>();
		if (!candidateBatchIds.isEmpty()) {
			List<ProductBatch> lockedBatches = productBatchRepository
					.findByIdInForUpdateOrderByIdAsc(candidateBatchIds);
			for (ProductBatch batch : lockedBatches) {
				lockedBatchesById.put(batch.getId(), batch);
			}
		}

		Map<Long, FlashSaleCampaign> lockedCampaignsById = new HashMap<>();
		if (!candidateCampaignIds.isEmpty()) {
			List<FlashSaleCampaign> lockedCampaigns = flashSaleCampaignRepository
					.findByIdInForUpdateOrderByIdAsc(candidateCampaignIds);
			for (FlashSaleCampaign campaign : lockedCampaigns) {
				lockedCampaignsById.put(campaign.getId(), campaign);
			}
		}

		// Step (5): Validate BR-175, maxQtyPerUser, allocate FEFO, increment R, save order, delete purchased cart_items
		PaymentStatus initialPaymentStatus = req.paymentMethod() == PaymentMethod.COD
				? PaymentStatus.UNPAID
				: PaymentStatus.PENDING;
		LocalDateTime paymentExpiresAt = req.paymentMethod() == PaymentMethod.VNPAY
				? now.plusMinutes(systemSettingsService.getInt("D1_VNPAY_EXPIRE_MINUTES"))
				: null;

		Order order = Order.builder()
				.orderCode(generateUniqueOrderCode(today))
				.user(user)
				.idempotencyKey(idempotencyKey)
				.cartHash(cartHash)
				.orderStatus(OrderStatus.PENDING)
				.paymentMethod(req.paymentMethod())
				.paymentStatus(initialPaymentStatus)
				.deliveryMode(req.deliveryMode())
				.shipmentStatus(ShipmentStatus.NOT_CREATED)
				.recipientName(req.recipientName().trim())
				.recipientPhone(req.recipientPhone().trim())
				.provinceId(req.provinceId())
				.provinceName(trimToNull(req.provinceName()))
				.districtId(req.districtId())
				.districtName(trimToNull(req.districtName()))
				.wardCode(trimToNull(req.wardCode()))
				.wardName(trimToNull(req.wardName()))
				.addressLine(trimToNull(req.addressLine()))
				.note(trimToNull(req.note()))
				.containsFresh(containsFresh)
				.totalWeightGrams(totalWeightGrams)
				.subtotalVnd(subtotalVnd)
				.shippingFeeVnd(shippingQuote.feeVnd())
				.totalAmountVnd(subtotalVnd + shippingQuote.feeVnd())
				.carrierLabel(shippingQuote.carrierLabel())
				.ghnExpectedDate(shippingQuote.ghnExpectedDate())
				.expectedDeliveryAt(shippingQuote.expectedDeliveryUtc7())
				.paymentExpiresAt(paymentExpiresAt)
				.createdAt(now)
				.updatedAt(now)
				.build();

		// Pre-sort locked batches in FEFO order: expiryDate ASC, createdAt ASC, id ASC
		List<ProductBatch> fefoLockedBatches = new ArrayList<>(lockedBatchesById.values());
		fefoLockedBatches.sort(FEFO_COMPARATOR);

		Set<String> purchasedLineKeys = new LinkedHashSet<>();

		for (PreparedLine pl : preparedLines) {
			purchasedLineKeys.add(pl.lineKey);
			ProductSku sku = pl.sku;
			Product product = pl.product;

			OrderItem item = OrderItem.builder()
					.sku(sku)
					.saleType(pl.saleType)
					.lineKey(pl.lineKey)
					.productNameSnapshot(product.getName())
					.skuCodeSnapshot(sku.getSkuCode())
					.variantNameSnapshot(sku.getVariantName())
					.unitSnapshot(sku.getUnit())
					.deliveryGroupSnapshot(product.getDeliveryGroup())
					.weightGramsSnapshot(sku.getWeightGrams())
					.quantity(pl.quantity)
					.unitPriceVnd(pl.unitPriceVnd)
					.lineTotalVnd(pl.unitPriceVnd * pl.quantity)
					.build();

			if (pl.saleType == SaleType.FLASH_SALE) {
				FlashSaleCampaign campaign = lockedCampaignsById.get(pl.flashSaleId);
				if (campaign == null || !campaign.isActive()
						|| now.isBefore(campaign.getStartAt()) || now.isAfter(campaign.getEndAt())) {
					throw new BusinessException("FLASH_SALE_ENDED", HttpStatus.CONFLICT,
							"Chương trình Flash Sale đã kết thúc");
				}
				ProductBatch batch = lockedBatchesById.get(campaign.getBatch().getId());
				if (batch == null) {
					throw new BusinessException("BATCH_NOT_FOUND", HttpStatus.CONFLICT,
							"Không tìm thấy lô hàng Flash Sale");
				}
				BatchStatus resolvedStatus = batchStatusResolver.resolveStatus(batch, sku, product, today);
				if (resolvedStatus != BatchStatus.NEAR_EXPIRY) {
					throw new BusinessException("FLASH_SALE_ENDED", HttpStatus.CONFLICT,
							"Lô hàng Flash Sale không còn ở trạng thái cận hạn (hiện tại: "
									+ resolvedStatus.getDisplayName() + ")");
				}
				if (!br175Evaluator.isBatchEligible(
						batch.getExpiryDate(), product.getDeliveryGroup(), shippingQuote.expectedDeliveryUtc7())) {
					throw new BusinessException("BR175_INELIGIBLE_BATCH", HttpStatus.BAD_REQUEST,
							"Lô hàng Flash Sale " + batch.getBatchCode()
									+ " không đáp ứng thời hạn an toàn giao hàng (BR-175)");
				}

				int alreadyBought = orderRepository.sumFlashSaleQuantityByUserAndCampaignExcludingStatuses(
						userId, campaign.getId(), EXCLUDED_FLASH_SALE_STATUSES);
				if (alreadyBought + pl.quantity > campaign.getMaxQtyPerUser()) {
					throw new BusinessException(
							"FLASH_SALE_QUOTA_EXCEEDED",
							HttpStatus.BAD_REQUEST,
							"Mỗi khách hàng chỉ được mua tối đa " + campaign.getMaxQtyPerUser()
									+ " sản phẩm Flash Sale này (đã mua " + alreadyBought + ")"
					);
				}

				int remainingQuota = campaign.getQuotaQty() - campaign.getReservedQty() - campaign.getSoldQty();
				if (pl.quantity > remainingQuota) {
					throw new BusinessException("FLASH_SALE_OUT_OF_STOCK", HttpStatus.CONFLICT,
							"Suất Flash Sale chỉ còn " + Math.max(0, remainingQuota) + " sản phẩm");
				}
				if (pl.quantity > batch.getFreeQty()) {
					throw new BusinessException("INSUFFICIENT_STOCK", HttpStatus.CONFLICT,
							"Lô hàng Flash Sale chỉ còn " + Math.max(0, batch.getFreeQty()) + " sản phẩm khả dụng");
				}

				// Re-verify live sale price after lock
				if (campaign.getSalePriceVnd() != pl.unitPriceVnd
						|| (pl.unitPriceSnapshotVnd != null && pl.unitPriceSnapshotVnd != campaign.getSalePriceVnd())) {
					throw new BusinessException("PRICE_CHANGED", HttpStatus.CONFLICT,
							"Giá Flash Sale đã thay đổi. Vui lòng cập nhật giỏ hàng.");
				}

				batch.setReservedQty(batch.getReservedQty() + pl.quantity);
				batch.setUpdatedAt(now);
				productBatchRepository.save(batch);

				campaign.setReservedQty(campaign.getReservedQty() + pl.quantity);
				campaign.setUpdatedAt(now);
				flashSaleCampaignRepository.save(campaign);

				item.setFlashSaleCampaign(campaign);
				item.setUnitPriceVnd(campaign.getSalePriceVnd());
				item.setLineTotalVnd(campaign.getSalePriceVnd() * pl.quantity);
				item.addAllocation(OrderBatchAllocation.builder()
						.batch(batch)
						.batchCodeSnapshot(batch.getBatchCode())
						.expiryDateSnapshot(batch.getExpiryDate())
						.allocatedQty(pl.quantity)
						.status(AllocationStatus.RESERVED)
						.createdAt(now)
						.updatedAt(now)
						.build());
			} else {
				int remaining = pl.quantity;
				for (ProductBatch batch : fefoLockedBatches) {
					if (remaining <= 0) {
						break;
					}
					if (!batch.getSku().getId().equals(sku.getId())) {
						continue;
					}
					int freeQty = batch.getFreeQty();
					if (freeQty <= 0) {
						continue;
					}
					// Dynamically verify status to skip expired/recalled/disposed/near-expiry lots even if stale
					BatchStatus resolvedStatus = batchStatusResolver.resolveStatus(batch, sku, product, today);
					if (resolvedStatus != BatchStatus.SAFE) {
						continue;
					}
					// Enforce BR-175 safety buffer against expected delivery time
					if (!br175Evaluator.isBatchEligible(
							batch.getExpiryDate(), product.getDeliveryGroup(), shippingQuote.expectedDeliveryUtc7())) {
						continue;
					}

					int take = Math.min(remaining, freeQty);
					batch.setReservedQty(batch.getReservedQty() + take);
					batch.setUpdatedAt(now);
					productBatchRepository.save(batch);

					item.addAllocation(OrderBatchAllocation.builder()
							.batch(batch)
							.batchCodeSnapshot(batch.getBatchCode())
							.expiryDateSnapshot(batch.getExpiryDate())
							.allocatedQty(take)
							.status(AllocationStatus.RESERVED)
							.createdAt(now)
							.updatedAt(now)
							.build());

					remaining -= take;
				}

				if (remaining > 0) {
					throw new BusinessException(
							"INSUFFICIENT_STOCK",
							HttpStatus.CONFLICT,
							"Sản phẩm " + product.getName() + " không đủ tồn kho an toàn khả dụng (thiếu " + remaining + ")"
					);
				}
			}

			order.addItem(item);
		}

		// saveAndFlush ensures UNIQUE(user_id, idempotency_key) violations trigger immediately inside the try block
		Order saved = orderRepository.saveAndFlush(order);

		if (req.voucherCode() != null && !req.voucherCode().isBlank()) {
			voucherService.reserveForOrder(userId, saved, req.voucherCode());
			saved = orderRepository.saveAndFlush(saved);
		}

		if (!purchasedLineKeys.isEmpty()) {
			cartItemRepository.deleteByUserIdAndLineKeyIn(userId, purchasedLineKeys);
		}

		auditService.record(
				userId,
				user.getEmail(),
				"ORDER",
				"CREATE_ORDER",
				"order:" + saved.getOrderCode(),
				AuditSeverity.INFO,
				"method=" + saved.getPaymentMethod()
						+ "; delivery=" + saved.getDeliveryMode()
						+ "; subtotal=" + saved.getSubtotalVnd()
						+ "; ship=" + saved.getShippingFeeVnd()
						+ "; total=" + saved.getTotalAmountVnd()
		);

		initializeOrderGraph(saved);
		return new CheckoutDtos.CheckoutResult(saved, false);
	}

	private CheckoutDtos.CheckoutResult resolveConcurrentIdempotencyConflict(
			Long userId,
			String idempotencyKey,
			String cartHash,
			DataIntegrityViolationException originalEx
	) {
		TransactionTemplate requiresNewRead = new TransactionTemplate(transactionManager);
		requiresNewRead.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		requiresNewRead.setReadOnly(true);

		Order winning = requiresNewRead.execute(status -> {
			Order found = orderRepository.findByUserIdAndIdempotencyKey(userId, idempotencyKey).orElse(null);
			if (found != null) {
				initializeOrderGraph(found);
			}
			return found;
		});

		if (winning == null) {
			throw originalEx;
		}
		return verifyReplayOrConflict(winning, cartHash);
	}

	private CheckoutDtos.CheckoutResult verifyReplayOrConflict(Order existing, String cartHash) {
		if (!existing.getCartHash().equals(cartHash)) {
			throw new BusinessException(
					"IDEMPOTENCY_CONFLICT",
					HttpStatus.CONFLICT,
					"Khóa chống trùng lặp (idempotencyKey) đã được sử dụng cho một nội dung đơn hàng khác"
			);
		}
		initializeOrderGraph(existing);
		return new CheckoutDtos.CheckoutResult(existing, true);
	}

	private void initializeOrderGraph(Order order) {
		order.getItems().size();
		for (OrderItem item : order.getItems()) {
			item.getAllocations().size();
			for (OrderBatchAllocation alloc : item.getAllocations()) {
				alloc.getBatch().getBatchCode();
			}
		}
	}

	private void validateBasicRequest(Long userId, CheckoutDtos.CheckoutRequest req) {
		if (userId == null) {
			throw new BusinessException("UNAUTHENTICATED", HttpStatus.UNAUTHORIZED, "Vui lòng đăng nhập");
		}
		if (req == null) {
			throw new BusinessException("INVALID_CHECKOUT_REQUEST", HttpStatus.BAD_REQUEST,
					"Yêu cầu đặt hàng không hợp lệ");
		}
		if (isBlank(req.idempotencyKey())) {
			throw new BusinessException("MISSING_IDEMPOTENCY_KEY", HttpStatus.BAD_REQUEST,
					"Thiếu khóa chống trùng lặp (idempotencyKey)");
		}
		if (req.lines() == null || req.lines().isEmpty()) {
			throw new BusinessException("EMPTY_CHECKOUT_LINES", HttpStatus.BAD_REQUEST,
					"Vui lòng chọn ít nhất một sản phẩm để đặt hàng");
		}
		if (isBlank(req.recipientName())) {
			throw new BusinessException("MISSING_RECIPIENT_NAME", HttpStatus.BAD_REQUEST,
					"Vui lòng nhập họ tên người nhận");
		}
		if (isBlank(req.recipientPhone())) {
			throw new BusinessException("MISSING_RECIPIENT_PHONE", HttpStatus.BAD_REQUEST,
					"Vui lòng nhập số điện thoại người nhận");
		}
		if (req.deliveryMode() == null) {
			throw new BusinessException("INVALID_DELIVERY_MODE", HttpStatus.BAD_REQUEST,
					"Vui lòng chọn phương thức giao hàng");
		}
		if (req.deliveryMode() != DeliveryMode.WAREHOUSE_PICKUP) {
			if (req.districtId() == null || req.districtId() <= 0) {
				throw new BusinessException("MISSING_DELIVERY_DISTRICT", HttpStatus.BAD_REQUEST,
						"Vui lòng chọn Tỉnh/Thành phố và Quận/Huyện nhận hàng");
			}
			if (isBlank(req.addressLine()) || req.addressLine().trim().length() < 4) {
				throw new BusinessException("MISSING_ADDRESS_LINE", HttpStatus.BAD_REQUEST,
						"Vui lòng nhập địa chỉ giao hàng chi tiết (số nhà, tên đường)");
			}
		}
		if (req.paymentMethod() == null) {
			throw new BusinessException("INVALID_PAYMENT_METHOD", HttpStatus.BAD_REQUEST,
					"Vui lòng chọn phương thức thanh toán");
		}
	}

	private List<PreparedLine> prepareLines(List<CheckoutDtos.CheckoutLineRequest> rawLines) {
		Map<String, PreparedLine> byLineKey = new LinkedHashMap<>();
		for (CheckoutDtos.CheckoutLineRequest line : rawLines) {
			if (line == null || line.skuId() == null) {
				throw new BusinessException("INVALID_SKU", HttpStatus.BAD_REQUEST,
						"Dòng sản phẩm đặt hàng không hợp lệ");
			}
			if (line.quantity() <= 0) {
				throw new BusinessException("INVALID_QTY", HttpStatus.BAD_REQUEST,
						"Số lượng đặt mua phải lớn hơn 0");
			}
			SaleType saleType = line.saleType() != null ? line.saleType() : SaleType.REGULAR;
			if (saleType == SaleType.FLASH_SALE && line.flashSaleId() == null) {
				throw new BusinessException("INVALID_FLASH_SALE", HttpStatus.BAD_REQUEST,
						"Thiếu mã chiến dịch Flash Sale");
			}
			String lineKey = line.canonicalLineKey();
			if (byLineKey.containsKey(lineKey)) {
				throw new BusinessException("DUPLICATE_CHECKOUT_LINE", HttpStatus.BAD_REQUEST,
						"Trùng dòng sản phẩm trong yêu cầu đặt hàng: " + lineKey);
			}
			byLineKey.put(lineKey, new PreparedLine(
					lineKey, line.skuId(), saleType, line.flashSaleId(), line.quantity(), line.unitPriceSnapshotVnd()));
		}
		return new ArrayList<>(byLineKey.values());
	}

	private String generateUniqueOrderCode(LocalDate today) {
		String prefix = "AT-" + today.format(ORDER_DATE_FORMAT) + "-";
		String candidate;
		do {
			candidate = prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
		} while (orderRepository.existsByOrderCode(candidate));
		return candidate;
	}

	private static void appendField(StringBuilder sb, String key, String value) {
		String safe = value != null ? value : "";
		sb.append(key).append('=').append(safe.length()).append(':').append(safe).append('\n');
	}

	private static String norm(String value) {
		return value == null ? "" : value.trim();
	}

	private static String trimToNull(String value) {
		if (value == null) {
			return null;
		}
		String trimmed = value.trim();
		return trimmed.isEmpty() ? null : trimmed;
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}

	private static String sha256Hex(String input) {
		try {
			MessageDigest md = MessageDigest.getInstance("SHA-256");
			byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		} catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
		}
	}

	private static final class PreparedLine {
		final String lineKey;
		final Long skuId;
		final SaleType saleType;
		final Long flashSaleId;
		final int quantity;
		final Long unitPriceSnapshotVnd;
		ProductSku sku;
		Product product;
		long unitPriceVnd;

		PreparedLine(
				String lineKey,
				Long skuId,
				SaleType saleType,
				Long flashSaleId,
				int quantity,
				Long unitPriceSnapshotVnd
		) {
			this.lineKey = lineKey;
			this.skuId = skuId;
			this.saleType = saleType;
			this.flashSaleId = flashSaleId;
			this.quantity = quantity;
			this.unitPriceSnapshotVnd = unitPriceSnapshotVnd;
		}
	}
}
