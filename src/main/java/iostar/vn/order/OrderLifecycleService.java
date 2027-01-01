package iostar.vn.order;

import iostar.vn.analytics.AnalyticsTrackingService;
import iostar.vn.cart.SaleType;
import iostar.vn.catalog.Product;
import iostar.vn.catalog.ProductSku;
import iostar.vn.common.AuditService;
import iostar.vn.common.AuditSeverity;
import iostar.vn.common.BusinessException;
import iostar.vn.flashsale.FlashSaleCampaign;
import iostar.vn.flashsale.FlashSaleCampaignRepository;
import iostar.vn.inventory.AdjustmentReason;
import iostar.vn.inventory.BatchStatus;
import iostar.vn.inventory.BatchStatusResolver;
import iostar.vn.inventory.Br175Evaluator;
import iostar.vn.inventory.InventoryService;
import iostar.vn.inventory.ProductBatch;
import iostar.vn.inventory.ProductBatchRepository;
import iostar.vn.payment.PaymentTransaction;
import iostar.vn.payment.PaymentTransactionRepository;
import iostar.vn.payment.PaymentTransactionStatus;
import iostar.vn.voucher.VoucherService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

@Service
@RequiredArgsConstructor
public class OrderLifecycleService {

	private static final Collection<BatchStatus> REPLACEMENT_QUERY_STATUSES =
			EnumSet.of(BatchStatus.SAFE, BatchStatus.NEAR_EXPIRY);
	private static final Set<OrderStatus> ADMIN_CANCELLABLE_STATUSES =
			EnumSet.of(OrderStatus.PENDING, OrderStatus.CONFIRMED, OrderStatus.PACKING, OrderStatus.PACKED);

	private static final Comparator<ProductBatch> FEFO_COMPARATOR = Comparator
			.comparing(ProductBatch::getExpiryDate)
			.thenComparing(ProductBatch::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder()))
			.thenComparing(ProductBatch::getId);

	private final OrderRepository orderRepository;
	private final OrderBatchAllocationRepository orderBatchAllocationRepository;
	private final ProductBatchRepository productBatchRepository;
	private final FlashSaleCampaignRepository flashSaleCampaignRepository;
	private final PaymentTransactionRepository paymentTransactionRepository;
	private final BatchStatusResolver batchStatusResolver;
	private final Br175Evaluator br175Evaluator;
	private final InventoryService inventoryService;
	private final AuditService auditService;
	private final AnalyticsTrackingService analyticsTrackingService;
	private final VoucherService voucherService;
	private final Clock clock;

	@Transactional
	public Order approveCodOrder(Long orderId, Long actorId, String actorEmail) {
		Order order = lockOrderOnlyOrThrow(orderId);
		if (order.getPaymentMethod() != PaymentMethod.COD) {
			throw new BusinessException("NOT_COD_ORDER", HttpStatus.BAD_REQUEST,
					"Chỉ đơn hàng COD mới được duyệt thủ công");
		}
		if (order.getOrderStatus() != OrderStatus.PENDING) {
			throw new BusinessException("INVALID_ORDER_STATE", HttpStatus.CONFLICT,
					"Chỉ có thể duyệt đơn hàng đang ở trạng thái PENDING (hiện tại: " + order.getOrderStatus() + ")");
		}
		LocalDateTime now = LocalDateTime.now(clock);
		order.setOrderStatus(OrderStatus.CONFIRMED);
		order.setConfirmedAt(now);
		order.setUpdatedAt(now);
		orderRepository.save(order);

		auditService.record(actorId, actorEmail, "ORDER", "APPROVE_COD",
				"order:" + order.getOrderCode(), AuditSeverity.INFO, "PENDING -> CONFIRMED");
		initializeOrderGraph(order);
		return order;
	}

	@Transactional
	public Order startPacking(Long orderId, Long actorId, String actorEmail) {
		Order order = lockOrderOnlyOrThrow(orderId);
		if (order.getOrderStatus() != OrderStatus.CONFIRMED) {
			throw new BusinessException("INVALID_ORDER_STATE", HttpStatus.CONFLICT,
					"Chỉ có thể bắt đầu đóng gói đơn hàng đã xác nhận CONFIRMED (hiện tại: " + order.getOrderStatus() + ")");
		}
		LocalDateTime now = LocalDateTime.now(clock);
		order.setOrderStatus(OrderStatus.PACKING);
		order.setPackingStartedAt(now);
		order.setUpdatedAt(now);
		orderRepository.save(order);

		auditService.record(actorId, actorEmail, "ORDER", "START_PACKING",
				"order:" + order.getOrderCode(), AuditSeverity.INFO, "CONFIRMED -> PACKING");
		initializeOrderGraph(order);
		return order;
	}

	@Transactional
	public Order reportDamagedAndSwapInPacking(
			Long orderId,
			Long allocationId,
			int damagedQty,
			String note,
			Long actorId,
			String actorEmail
	) {
		if (damagedQty <= 0) {
			throw new BusinessException("INVALID_DAMAGED_QTY", HttpStatus.BAD_REQUEST,
					"Số lượng hư hỏng phải lớn hơn 0");
		}
		OrderBatchAllocationRepository.AllocationRef ref = orderBatchAllocationRepository.findRefById(allocationId)
				.orElseThrow(() -> new BusinessException("ALLOCATION_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy phân bổ lô hàng"));
		if (!ref.orderId().equals(orderId)) {
			throw new BusinessException("ALLOCATION_ORDER_MISMATCH", HttpStatus.BAD_REQUEST,
					"Phân bổ lô hàng không thuộc đơn hàng này");
		}

		// Lock order strictly: product_batches (id ASC) -> order
		Set<Long> batchIdsToLock = new TreeSet<>();
		batchIdsToLock.add(ref.batchId());
		batchIdsToLock.addAll(productBatchRepository.findReplacementCandidateIdsBySkuId(
				ref.skuId(), ref.batchId(), REPLACEMENT_QUERY_STATUSES));
		Map<Long, ProductBatch> lockedBatches = lockBatchesById(batchIdsToLock);

		Order order = lockOrderOnlyOrThrow(orderId);
		if (order.getOrderStatus() != OrderStatus.PACKING) {
			throw new BusinessException("INVALID_ORDER_STATE", HttpStatus.CONFLICT,
					"Chỉ được báo hỏng và đổi lô khi đơn đang ở trạng thái PACKING");
		}

		OrderBatchAllocation oldAlloc = findAllocationOrThrow(order, allocationId);
		if (oldAlloc.getStatus() != AllocationStatus.RESERVED) {
			throw new BusinessException("INVALID_ALLOCATION_STATUS", HttpStatus.CONFLICT,
					"Phân bổ lô không còn ở trạng thái RESERVED");
		}
		if (damagedQty > oldAlloc.getAllocatedQty()) {
			throw new BusinessException("INVALID_DAMAGED_QTY", HttpStatus.BAD_REQUEST,
					"Số lượng hư hỏng vượt quá số lượng đã phân bổ (" + oldAlloc.getAllocatedQty() + ")");
		}

		LocalDateTime now = LocalDateTime.now(clock);
		LocalDate today = now.toLocalDate();
		OrderItem item = oldAlloc.getOrderItem();
		ProductSku sku = item.getSku();
		Product product = sku.getProduct();
		ProductBatch oldBatch = lockedBatches.get(ref.batchId());

		// Release R before reducing H so 0 <= R <= H always holds
		if (oldBatch.getReservedQty() < damagedQty) {
			throw new BusinessException("INVALID_RESERVED_STATE", HttpStatus.CONFLICT,
					"Số lượng giữ chỗ của lô cũ không đủ để hoàn tác");
		}
		oldBatch.setReservedQty(oldBatch.getReservedQty() - damagedQty);
		oldBatch.setUpdatedAt(now);
		productBatchRepository.save(oldBatch);

		inventoryService.adjustStock(
				new InventoryService.StockAdjustCommand(
						oldBatch.getId(),
						AdjustmentReason.DAMAGED,
						-damagedQty,
						trimToNull(note) != null ? note.trim() : "Hư hỏng trong quá trình đóng gói",
						order.getId()
				),
				actorId,
				actorEmail
		);

		markAllocationSwapped(item, oldAlloc, damagedQty, now);

		boolean allowNearExpiry = item.getSaleType() == SaleType.FLASH_SALE;
		List<String> replacementSummary = allocateReplacementBatches(
				order, item, sku, product, oldBatch.getId(), damagedQty, allowNearExpiry,
				"NO_REPLACEMENT_BATCH", lockedBatches, today, now);

		order.setUpdatedAt(now);
		orderRepository.saveAndFlush(order);

		auditService.record(actorId, actorEmail, "ORDER", "PACKING_DAMAGED_SWAP",
				"order:" + order.getOrderCode(), AuditSeverity.WARNING,
				"oldBatch=" + oldBatch.getBatchCode()
						+ "; damagedQty=" + damagedQty
						+ "; replacements=" + String.join(",", replacementSummary)
						+ "; note=" + (note != null ? note.trim() : ""));
		initializeOrderGraph(order);
		return order;
	}

	@Transactional
	public Order swapNearExpiryBatchToSafe(Long orderId, Long allocationId, Long actorId, String actorEmail) {
		OrderBatchAllocationRepository.AllocationRef ref = orderBatchAllocationRepository.findRefById(allocationId)
				.orElseThrow(() -> new BusinessException("ALLOCATION_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy phân bổ lô hàng"));
		if (!ref.orderId().equals(orderId)) {
			throw new BusinessException("ALLOCATION_ORDER_MISMATCH", HttpStatus.BAD_REQUEST,
					"Phân bổ lô hàng không thuộc đơn hàng này");
		}

		Set<Long> batchIdsToLock = new TreeSet<>();
		batchIdsToLock.add(ref.batchId());
		batchIdsToLock.addAll(productBatchRepository.findReplacementCandidateIdsBySkuId(
				ref.skuId(), ref.batchId(), REPLACEMENT_QUERY_STATUSES));
		Map<Long, ProductBatch> lockedBatches = lockBatchesById(batchIdsToLock);

		Order order = lockOrderOnlyOrThrow(orderId);
		if (order.getOrderStatus() != OrderStatus.CONFIRMED && order.getOrderStatus() != OrderStatus.PACKING) {
			throw new BusinessException("INVALID_ORDER_STATE", HttpStatus.CONFLICT,
					"Chỉ được đổi lô cận hạn sang lô an toàn ở trạng thái CONFIRMED hoặc PACKING");
		}

		OrderBatchAllocation oldAlloc = findAllocationOrThrow(order, allocationId);
		if (oldAlloc.getStatus() != AllocationStatus.RESERVED) {
			throw new BusinessException("INVALID_ALLOCATION_STATUS", HttpStatus.CONFLICT,
					"Phân bổ lô không còn ở trạng thái RESERVED");
		}

		LocalDateTime now = LocalDateTime.now(clock);
		LocalDate today = now.toLocalDate();
		OrderItem item = oldAlloc.getOrderItem();
		ProductSku sku = item.getSku();
		Product product = sku.getProduct();
		ProductBatch oldBatch = lockedBatches.get(ref.batchId());
		int qtyToSwap = oldAlloc.getAllocatedQty();
		if (oldBatch.getReservedQty() < qtyToSwap) {
			throw new BusinessException("INVARIANT_VIOLATION", HttpStatus.CONFLICT,
					"Số lượng giữ chỗ của lô " + oldBatch.getBatchCode()
							+ " nhỏ hơn số lượng cần đổi (" + oldBatch.getReservedQty() + " < " + qtyToSwap + ")");
		}
		oldBatch.setReservedQty(oldBatch.getReservedQty() - qtyToSwap);
		oldBatch.setUpdatedAt(now);
		productBatchRepository.save(oldBatch);

		oldAlloc.setStatus(AllocationStatus.SWAPPED);
		oldAlloc.setUpdatedAt(now);

		List<String> replacementSummary = allocateReplacementBatches(
				order, item, sku, product, oldBatch.getId(), qtyToSwap, false,
				"NO_SAFE_REPLACEMENT_BATCH", lockedBatches, today, now);

		order.setUpdatedAt(now);
		orderRepository.saveAndFlush(order);

		auditService.record(actorId, actorEmail, "ORDER", "SWAP_NEAR_EXPIRY_TO_SAFE",
				"order:" + order.getOrderCode(), AuditSeverity.INFO,
				"oldBatch=" + oldBatch.getBatchCode()
						+ "; qty=" + qtyToSwap
						+ "; replacements=" + String.join(",", replacementSummary));
		initializeOrderGraph(order);
		return order;
	}

	@Transactional
	public Order confirmHandover(
			Long orderId,
			boolean confirmNearExpiryAcceptedByCustomer,
			String overrideNote,
			Long actorId,
			String actorEmail
	) {
		List<Long> batchIds = orderBatchAllocationRepository.findDistinctBatchIdsByOrderId(orderId);
		List<Long> campaignIds = orderBatchAllocationRepository.findDistinctFlashSaleCampaignIdsByOrderId(orderId);

		// Strict lock order: product_batches (id ASC) -> flash_sale_campaigns (id ASC) -> order
		Map<Long, ProductBatch> lockedBatches = lockBatchesById(batchIds);
		Map<Long, FlashSaleCampaign> lockedCampaigns = lockCampaignsById(campaignIds);
		Order order = lockOrderOnlyOrThrow(orderId);

		// Idempotent via stock_deducted
		if (order.isStockDeducted()) {
			initializeOrderGraph(order);
			return order;
		}
		if (order.isStockReleased()) {
			throw new BusinessException("STOCK_ALREADY_RELEASED", HttpStatus.CONFLICT,
					"Không thể bàn giao đơn hàng đã giải phóng tồn kho");
		}
		if (order.getOrderStatus() != OrderStatus.PACKING && order.getOrderStatus() != OrderStatus.PACKED) {
			throw new BusinessException("INVALID_ORDER_STATE", HttpStatus.CONFLICT,
					"Chỉ có thể bàn giao đơn hàng đang đóng gói PACKING (hiện tại: " + order.getOrderStatus() + ")");
		}
		if (order.getPaymentMethod() == PaymentMethod.VNPAY && order.getPaymentStatus() != PaymentStatus.PAID) {
			throw new BusinessException("VNPAY_NOT_PAID", HttpStatus.CONFLICT,
					"Đơn hàng VNPay chưa được thanh toán, không thể bàn giao");
		}

		LocalDateTime now = LocalDateTime.now(clock);
		LocalDate today = now.toLocalDate();

		List<OrderBatchAllocation> reservedAllocations = new ArrayList<>();
		for (OrderItem item : order.getItems()) {
			for (OrderBatchAllocation alloc : item.getAllocations()) {
				if (alloc.getStatus() == AllocationStatus.RESERVED) {
					reservedAllocations.add(alloc);
				}
			}
		}
		if (reservedAllocations.isEmpty()) {
			throw new BusinessException("NO_RESERVED_ALLOCATIONS", HttpStatus.CONFLICT,
					"Đơn hàng không còn phân bổ lô hàng đang giữ chỗ");
		}

		// Recompute BR-175 / batch status at Clock.now() for every RESERVED allocation before mutating
		LocalDate ghnDate = order.getGhnExpectedDate() != null
				? order.getGhnExpectedDate()
				: (order.getExpectedDeliveryAt() != null ? order.getExpectedDeliveryAt().toLocalDate() : today);
		LocalDateTime handoverEta = br175Evaluator.calculateExpectedDelivery(order.getDeliveryMode(), ghnDate, now);

		List<String> overriddenBatches = new ArrayList<>();
		for (OrderBatchAllocation alloc : reservedAllocations) {
			OrderItem item = alloc.getOrderItem();
			ProductBatch batch = lockedBatches.get(alloc.getBatch().getId());
			if (batch == null) {
				throw new BusinessException("BATCH_LOCK_MISSING", HttpStatus.CONFLICT,
						"Không khóa được lô hàng " + alloc.getBatchCodeSnapshot());
			}
			ProductSku sku = item.getSku();
			Product product = sku.getProduct();
			BatchStatus liveStatus = batchStatusResolver.resolveStatus(batch, sku, product, today);

			// Hard-block RECALLED lots even if customer accepted near-expiry
			if (liveStatus == BatchStatus.RECALLED) {
				throw new BusinessException("BATCH_RECALLED_BLOCKED", HttpStatus.CONFLICT,
						"Lô hàng " + batch.getBatchCode() + " đã bị thu hồi (RECALLED), tuyệt đối không được xuất kho");
			}
			if (liveStatus == BatchStatus.EXPIRED || liveStatus == BatchStatus.DISPOSED) {
				throw new BusinessException("BATCH_EXPIRED_BLOCKED", HttpStatus.CONFLICT,
						"Lô hàng " + batch.getBatchCode() + " đã hết hạn hoặc tiêu hủy (" + liveStatus + ")");
			}
			// Re-verify BR-175 at Clock.now() handover ETA
			if (!br175Evaluator.isBatchEligible(batch.getExpiryDate(), product.getDeliveryGroup(), handoverEta)) {
				throw new BusinessException("BATCH_BR175_FAILED", HttpStatus.CONFLICT,
						"Lô hàng " + batch.getBatchCode()
								+ " không còn đáp ứng đệm an toàn BR-175 tại thời điểm bàn giao");
			}
			// Guard REGULAR lots that slipped into NEAR_EXPIRY
			if (item.getSaleType() == SaleType.REGULAR && liveStatus == BatchStatus.NEAR_EXPIRY) {
				if (!confirmNearExpiryAcceptedByCustomer || isBlank(overrideNote)) {
					throw new BusinessException("NEAR_EXPIRY_OVERRIDE_REQUIRED", HttpStatus.CONFLICT,
							"Lô hàng " + batch.getBatchCode()
									+ " của đơn thường đã chuyển sang NEAR_EXPIRY. Cần đổi lô hoặc xác nhận khách đồng ý kèm ghi chú.");
				}
				overriddenBatches.add(batch.getBatchCode());
			}
		}

		// Deduct H, R, increment issuedQty, move flashSale.reserved -> sold, mark allocations ISSUED
		for (OrderBatchAllocation alloc : reservedAllocations) {
			OrderItem item = alloc.getOrderItem();
			ProductBatch batch = lockedBatches.get(alloc.getBatch().getId());
			int qty = alloc.getAllocatedQty();
			if (batch.getOnHandQty() < qty || batch.getReservedQty() < qty) {
				throw new BusinessException("INSUFFICIENT_LOCKED_STOCK", HttpStatus.CONFLICT,
						"Tồn kho lô " + batch.getBatchCode() + " không đủ để xuất kho");
			}
			batch.setOnHandQty(batch.getOnHandQty() - qty);
			batch.setReservedQty(batch.getReservedQty() - qty);
			batch.setIssuedQty(batch.getIssuedQty() + qty);
			batch.setStatus(batchStatusResolver.resolveStatus(
					batch, item.getSku(), item.getSku().getProduct(), today));
			batch.setUpdatedAt(now);
			productBatchRepository.save(batch);

			if (item.getFlashSaleCampaign() != null) {
				FlashSaleCampaign campaign = lockedCampaigns.get(item.getFlashSaleCampaign().getId());
				if (campaign == null) {
					throw new BusinessException("CAMPAIGN_LOCK_MISSING", HttpStatus.CONFLICT,
							"Không khóa được chiến dịch Flash Sale #" + item.getFlashSaleCampaign().getId());
				}
				if (campaign.getReservedQty() < qty) {
					throw new BusinessException("INVARIANT_VIOLATION", HttpStatus.CONFLICT,
							"Số lượng giữ chỗ của Flash Sale #" + campaign.getId()
									+ " nhỏ hơn số lượng bàn giao (" + campaign.getReservedQty() + " < " + qty + ")");
				}
				campaign.setReservedQty(campaign.getReservedQty() - qty);
				campaign.setSoldQty(campaign.getSoldQty() + qty);
				campaign.setUpdatedAt(now);
				flashSaleCampaignRepository.save(campaign);
			}

			alloc.setStatus(AllocationStatus.ISSUED);
			alloc.setUpdatedAt(now);
		}

		if (!overriddenBatches.isEmpty()) {
			auditService.record(actorId, actorEmail, "ORDER", "HANDOVER_NEAR_EXPIRY_OVERRIDE",
					"order:" + order.getOrderCode(), AuditSeverity.WARNING,
					"batches=" + String.join(",", overriddenBatches) + "; note=" + overrideNote.trim());
		}

		order.setStockDeducted(true);
		order.setOrderStatus(OrderStatus.SHIPPING);
		order.setShipmentStatus(ShipmentStatus.IN_TRANSIT);
		if (order.getPackedAt() == null) {
			order.setPackedAt(now);
		}
		order.setShippedAt(now);
		order.setUpdatedAt(now);
		orderRepository.save(order);

		auditService.record(actorId, actorEmail, "ORDER", "HANDOVER_CONFIRMED",
				"order:" + order.getOrderCode(), AuditSeverity.INFO,
				"allocations=" + reservedAllocations.size() + "; shipment=IN_TRANSIT");
		initializeOrderGraph(order);
		return order;
	}

	@Transactional
	public Order markDelivered(Long orderId, Long actorId, String actorEmail) {
		Order order = lockOrderOnlyOrThrow(orderId);
		if (order.getOrderStatus() != OrderStatus.SHIPPING) {
			throw new BusinessException("INVALID_ORDER_STATE", HttpStatus.CONFLICT,
					"Chỉ có thể đánh dấu đã giao cho đơn hàng đang ở trạng thái SHIPPING");
		}
		LocalDateTime now = LocalDateTime.now(clock);
		order.setShipmentStatus(ShipmentStatus.DELIVERED);
		order.setDeliveredAt(now);
		if (order.getPaymentStatus() == PaymentStatus.PAID) {
			order.setOrderStatus(OrderStatus.COMPLETED);
			order.setCompletedAt(now);
			voucherService.markUsedForOrder(order.getId());
		}
		order.setUpdatedAt(now);
		orderRepository.save(order);
		analyticsTrackingService.recordPurchaseIfCompleted(order);

		auditService.record(actorId, actorEmail, "ORDER", "MARK_DELIVERED",
				"order:" + order.getOrderCode(), AuditSeverity.INFO,
				"status=" + order.getOrderStatus() + "; payment=" + order.getPaymentStatus());
		initializeOrderGraph(order);
		return order;
	}

	@Transactional
	public Order confirmCodCollected(Long orderId, Long actorId, String actorEmail) {
		Order order = lockOrderOnlyOrThrow(orderId);
		if (order.getPaymentMethod() != PaymentMethod.COD) {
			throw new BusinessException("NOT_COD_ORDER", HttpStatus.BAD_REQUEST,
					"Chỉ áp dụng xác nhận thu tiền COD cho đơn COD");
		}
		if (order.getOrderStatus() == OrderStatus.CANCELLED || order.getOrderStatus() == OrderStatus.FAILED) {
			throw new BusinessException("INVALID_ORDER_STATE", HttpStatus.CONFLICT,
					"Không thể thu tiền cho đơn đã hủy hoặc thất bại");
		}
		LocalDateTime now = LocalDateTime.now(clock);
		boolean changed = false;
		if (order.getPaymentStatus() != PaymentStatus.PAID) {
			order.setPaymentStatus(PaymentStatus.PAID);
			if (order.getPaidAt() == null) {
				order.setPaidAt(now);
			}
			changed = true;
		}
		if (order.getShipmentStatus() == ShipmentStatus.DELIVERED && order.getOrderStatus() != OrderStatus.COMPLETED) {
			order.setOrderStatus(OrderStatus.COMPLETED);
			if (order.getCompletedAt() == null) {
				order.setCompletedAt(now);
			}
			voucherService.markUsedForOrder(order.getId());
			changed = true;
		}
		if (changed) {
			order.setUpdatedAt(now);
			orderRepository.save(order);
			analyticsTrackingService.recordPurchaseIfCompleted(order);
			auditService.record(actorId, actorEmail, "ORDER", "COD_COLLECTED",
					"order:" + order.getOrderCode(), AuditSeverity.INFO,
					"status=" + order.getOrderStatus() + "; payment=PAID");
		}
		initializeOrderGraph(order);
		return order;
	}

	@Transactional
	public Order cancelByCustomer(Long orderId, Long userId, String reason) {
		List<Long> batchIds = orderBatchAllocationRepository.findDistinctBatchIdsByOrderId(orderId);
		List<Long> campaignIds = orderBatchAllocationRepository.findDistinctFlashSaleCampaignIdsByOrderId(orderId);

		Map<Long, ProductBatch> lockedBatches = lockBatchesById(batchIds);
		Map<Long, FlashSaleCampaign> lockedCampaigns = lockCampaignsById(campaignIds);
		Order order = lockOrderOnlyOrThrow(orderId);

		if (userId == null || !order.getUser().getId().equals(userId)) {
			throw new BusinessException("FORBIDDEN", HttpStatus.FORBIDDEN,
					"Bạn không có quyền hủy đơn hàng này");
		}
		if (order.getPaymentMethod() != PaymentMethod.COD
				|| order.getOrderStatus() != OrderStatus.PENDING
				|| order.getPaymentStatus() != PaymentStatus.UNPAID) {
			throw new BusinessException("CUSTOMER_CANCEL_NOT_ALLOWED", HttpStatus.BAD_REQUEST,
					"Khách hàng chỉ được tự hủy đơn COD đang ở trạng thái PENDING và chưa thanh toán");
		}

		LocalDateTime now = LocalDateTime.now(clock);
		order.setOrderStatus(OrderStatus.CANCELLED);
		order.setShipmentStatus(ShipmentStatus.CANCELLED);
		order.setCancelledAt(now);
		order.setCancelReason(trimToNull(reason));
		order.setUpdatedAt(now);
		voucherService.releaseForOrder(order.getId());

		releaseReservedStockForLockedOrder(order, lockedBatches, lockedCampaigns, now);
		orderRepository.save(order);

		auditService.record(userId, order.getUser().getEmail(), "ORDER", "CUSTOMER_CANCEL",
				"order:" + order.getOrderCode(), AuditSeverity.INFO,
				"reason=" + (reason != null ? reason.trim() : ""));
		initializeOrderGraph(order);
		return order;
	}

	@Transactional
	public Order cancelByAdmin(Long orderId, String reason, Long actorId, String actorEmail) {
		List<Long> batchIds = orderBatchAllocationRepository.findDistinctBatchIdsByOrderId(orderId);
		List<Long> campaignIds = orderBatchAllocationRepository.findDistinctFlashSaleCampaignIdsByOrderId(orderId);

		Map<Long, ProductBatch> lockedBatches = lockBatchesById(batchIds);
		Map<Long, FlashSaleCampaign> lockedCampaigns = lockCampaignsById(campaignIds);
		Order order = lockOrderOnlyOrThrow(orderId);

		if (!ADMIN_CANCELLABLE_STATUSES.contains(order.getOrderStatus())) {
			throw new BusinessException("INVALID_ORDER_STATE", HttpStatus.CONFLICT,
					"Chỉ có thể hủy đơn trước khi bàn giao vận chuyển (hiện tại: " + order.getOrderStatus() + ")");
		}

		LocalDateTime now = LocalDateTime.now(clock);
		order.setOrderStatus(OrderStatus.CANCELLED);
		order.setShipmentStatus(ShipmentStatus.CANCELLED);
		order.setCancelledAt(now);
		order.setCancelReason(trimToNull(reason));
		order.setUpdatedAt(now);
		voucherService.releaseForOrder(order.getId());

		if (order.getPaymentMethod() == PaymentMethod.VNPAY) {
			if (order.getPaymentStatus() == PaymentStatus.PAID) {
				order.setPaymentStatus(PaymentStatus.REFUND_PENDING);
				markLatestTxnRefundPending(order.getId(), reason, now);
			} else if (order.getPaymentStatus() == PaymentStatus.PENDING) {
				order.setPaymentStatus(PaymentStatus.FAILED);
				markLatestTxnFailed(order.getId(), now);
			}
		}

		releaseReservedStockForLockedOrder(order, lockedBatches, lockedCampaigns, now);
		orderRepository.save(order);

		auditService.record(actorId, actorEmail, "ORDER", "ADMIN_CANCEL",
				"order:" + order.getOrderCode(), AuditSeverity.WARNING,
				"payment=" + order.getPaymentStatus() + "; reason=" + (reason != null ? reason.trim() : ""));
		initializeOrderGraph(order);
		return order;
	}

	@Transactional
	public Order markDeliveryFailed(Long orderId, DeliveryFailReason reason, Long actorId, String actorEmail) {
		if (reason == null) {
			throw new BusinessException("MISSING_FAIL_REASON", HttpStatus.BAD_REQUEST,
					"Vui lòng chọn lý do giao hàng thất bại");
		}
		Order order = lockOrderOnlyOrThrow(orderId);
		if (order.getOrderStatus() != OrderStatus.SHIPPING) {
			throw new BusinessException("INVALID_ORDER_STATE", HttpStatus.CONFLICT,
					"Chỉ có thể báo giao thất bại cho đơn hàng đang ở trạng thái SHIPPING");
		}

		LocalDateTime now = LocalDateTime.now(clock);
		order.setOrderStatus(OrderStatus.FAILED);
		order.setShipmentStatus(ShipmentStatus.DELIVERY_FAILED);
		order.setDeliveryFailReason(reason);
		order.setFailedAt(now);
		order.setUpdatedAt(now);
		voucherService.releaseForOrder(order.getId());

		// Do NOT restock on delivery failure (perishable goods are not auto-returned to sellable inventory)
		if (order.getPaymentMethod() == PaymentMethod.VNPAY && order.getPaymentStatus() == PaymentStatus.PAID) {
			order.setPaymentStatus(PaymentStatus.REFUND_PENDING);
			markLatestTxnRefundPending(order.getId(), "Giao hàng thất bại: " + reason.getDisplayName(), now);
		}
		orderRepository.save(order);

		auditService.record(actorId, actorEmail, "ORDER", "DELIVERY_FAILED",
				"order:" + order.getOrderCode(), AuditSeverity.WARNING,
				"reason=" + reason + "; payment=" + order.getPaymentStatus());
		initializeOrderGraph(order);
		return order;
	}

	@Transactional(readOnly = true)
	public Order getOrderForCustomer(String orderCode, Long userId) {
		Order order = orderRepository.findByOrderCode(orderCode)
				.orElseThrow(() -> new BusinessException("ORDER_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy đơn hàng"));
		if (userId == null || !order.getUser().getId().equals(userId)) {
			throw new BusinessException("FORBIDDEN", HttpStatus.FORBIDDEN,
					"Bạn không có quyền xem đơn hàng này");
		}
		initializeOrderGraph(order);
		return order;
	}

	public boolean releaseReservedStockForLockedOrder(
			Order order,
			Map<Long, ProductBatch> lockedBatches,
			Map<Long, FlashSaleCampaign> lockedCampaigns,
			LocalDateTime now
	) {
		if (order.isStockReleased() || order.isStockDeducted()) {
			return false;
		}
		for (OrderItem item : order.getItems()) {
			for (OrderBatchAllocation alloc : item.getAllocations()) {
				if (alloc.getStatus() != AllocationStatus.RESERVED) {
					continue;
				}
				int qty = alloc.getAllocatedQty();
				ProductBatch batch = lockedBatches.get(alloc.getBatch().getId());
				if (batch == null) {
					throw new BusinessException("BATCH_LOCK_MISSING", HttpStatus.CONFLICT,
							"Không khóa được lô hàng " + alloc.getBatchCodeSnapshot());
				}
				if (batch.getReservedQty() < qty) {
					throw new BusinessException("INVARIANT_VIOLATION", HttpStatus.CONFLICT,
							"Số lượng giữ chỗ của lô " + batch.getBatchCode()
									+ " nhỏ hơn số lượng cần giải phóng (" + batch.getReservedQty() + " < " + qty + ")");
				}
				batch.setReservedQty(batch.getReservedQty() - qty);
				batch.setUpdatedAt(now);
				productBatchRepository.save(batch);

				if (item.getFlashSaleCampaign() != null) {
					FlashSaleCampaign campaign = lockedCampaigns.get(item.getFlashSaleCampaign().getId());
					if (campaign == null) {
						throw new BusinessException("CAMPAIGN_LOCK_MISSING", HttpStatus.CONFLICT,
								"Không khóa được chiến dịch Flash Sale #" + item.getFlashSaleCampaign().getId());
					}
					if (campaign.getReservedQty() < qty) {
						throw new BusinessException("INVARIANT_VIOLATION", HttpStatus.CONFLICT,
								"Số lượng giữ chỗ của Flash Sale #" + campaign.getId()
										+ " nhỏ hơn số lượng cần giải phóng (" + campaign.getReservedQty() + " < " + qty + ")");
					}
					campaign.setReservedQty(campaign.getReservedQty() - qty);
					campaign.setUpdatedAt(now);
					flashSaleCampaignRepository.save(campaign);
				}
				alloc.setStatus(AllocationStatus.RELEASED);
				alloc.setUpdatedAt(now);
			}
		}
		order.setStockReleased(true);
		return true;
	}

	public Map<Long, ProductBatch> lockBatchesById(Collection<Long> ids) {
		Map<Long, ProductBatch> map = new HashMap<>();
		if (ids == null || ids.isEmpty()) {
			return map;
		}
		TreeSet<Long> sorted = new TreeSet<>(ids);
		for (ProductBatch batch : productBatchRepository.findByIdInForUpdateOrderByIdAsc(sorted)) {
			map.put(batch.getId(), batch);
		}
		return map;
	}

	public Map<Long, FlashSaleCampaign> lockCampaignsById(Collection<Long> ids) {
		Map<Long, FlashSaleCampaign> map = new HashMap<>();
		if (ids == null || ids.isEmpty()) {
			return map;
		}
		TreeSet<Long> sorted = new TreeSet<>(ids);
		for (FlashSaleCampaign campaign : flashSaleCampaignRepository.findByIdInForUpdateOrderByIdAsc(sorted)) {
			map.put(campaign.getId(), campaign);
		}
		return map;
	}

	public void initializeOrderGraph(Order order) {
		order.getItems().size();
		for (OrderItem item : order.getItems()) {
			item.getAllocations().size();
			for (OrderBatchAllocation alloc : item.getAllocations()) {
				alloc.getBatch().getBatchCode();
			}
		}
	}

	private Order lockOrderOnlyOrThrow(Long orderId) {
		return orderRepository.findByIdForUpdate(orderId)
				.orElseThrow(() -> new BusinessException("ORDER_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy đơn hàng"));
	}

	private OrderBatchAllocation findAllocationOrThrow(Order order, Long allocationId) {
		for (OrderItem item : order.getItems()) {
			for (OrderBatchAllocation alloc : item.getAllocations()) {
				if (alloc.getId().equals(allocationId)) {
					return alloc;
				}
			}
		}
		throw new BusinessException("ALLOCATION_NOT_FOUND", HttpStatus.NOT_FOUND,
				"Không tìm thấy phân bổ lô hàng trong đơn");
	}

	private void markAllocationSwapped(
			OrderItem item,
			OrderBatchAllocation oldAlloc,
			int damagedQty,
			LocalDateTime now
	) {
		if (damagedQty == oldAlloc.getAllocatedQty()) {
			oldAlloc.setStatus(AllocationStatus.SWAPPED);
			oldAlloc.setUpdatedAt(now);
		} else {
			oldAlloc.setAllocatedQty(oldAlloc.getAllocatedQty() - damagedQty);
			oldAlloc.setUpdatedAt(now);
			item.addAllocation(OrderBatchAllocation.builder()
					.batch(oldAlloc.getBatch())
					.batchCodeSnapshot(oldAlloc.getBatchCodeSnapshot())
					.expiryDateSnapshot(oldAlloc.getExpiryDateSnapshot())
					.allocatedQty(damagedQty)
					.status(AllocationStatus.SWAPPED)
					.createdAt(now)
					.updatedAt(now)
					.build());
		}
	}

	private List<String> allocateReplacementBatches(
			Order order,
			OrderItem item,
			ProductSku sku,
			Product product,
			Long excludeBatchId,
			int qtyNeeded,
			boolean allowNearExpiry,
			String insufficientErrorCode,
			Map<Long, ProductBatch> lockedBatches,
			LocalDate today,
			LocalDateTime now
	) {
		List<ProductBatch> candidates = new ArrayList<>();
		for (ProductBatch candidate : lockedBatches.values()) {
			if (candidate.getId().equals(excludeBatchId)) {
				continue;
			}
			if (!candidate.getSku().getId().equals(sku.getId())) {
				continue;
			}
			if (candidate.getFreeQty() <= 0) {
				continue;
			}
			candidates.add(candidate);
		}
		candidates.sort(FEFO_COMPARATOR);

		int remaining = qtyNeeded;
		List<String> summary = new ArrayList<>();
		for (ProductBatch candidate : candidates) {
			if (remaining <= 0) {
				break;
			}
			BatchStatus liveStatus = batchStatusResolver.resolveStatus(candidate, sku, product, today);
			boolean statusOk = allowNearExpiry
					? (liveStatus == BatchStatus.NEAR_EXPIRY || liveStatus == BatchStatus.SAFE)
					: (liveStatus == BatchStatus.SAFE);
			if (!statusOk) {
				continue;
			}
			if (!br175Evaluator.isBatchEligible(
					candidate.getExpiryDate(), product.getDeliveryGroup(), order.getExpectedDeliveryAt())) {
				continue;
			}
			int take = Math.min(remaining, candidate.getFreeQty());
			candidate.setReservedQty(candidate.getReservedQty() + take);
			candidate.setUpdatedAt(now);
			productBatchRepository.save(candidate);

			item.addAllocation(OrderBatchAllocation.builder()
					.batch(candidate)
					.batchCodeSnapshot(candidate.getBatchCode())
					.expiryDateSnapshot(candidate.getExpiryDate())
					.allocatedQty(take)
					.status(AllocationStatus.RESERVED)
					.createdAt(now)
					.updatedAt(now)
					.build());
			summary.add(candidate.getBatchCode() + "x" + take);
			remaining -= take;
		}

		if (remaining > 0) {
			throw new BusinessException(
					insufficientErrorCode,
					HttpStatus.CONFLICT,
					"Không đủ tồn kho lô thay thế phù hợp theo BR-175 (thiếu " + remaining + ")"
			);
		}
		return summary;
	}

	private void markLatestTxnRefundPending(Long orderId, String reason, LocalDateTime now) {
		List<PaymentTransaction> txns = paymentTransactionRepository.findByOrderIdForUpdateOrderByLatest(orderId);
		for (PaymentTransaction txn : txns) {
			if (txn.getStatus() == PaymentTransactionStatus.PAID) {
				txn.setStatus(PaymentTransactionStatus.REFUND_PENDING);
				txn.setRefundReason(trimToNull(reason));
				txn.setUpdatedAt(now);
				paymentTransactionRepository.save(txn);
				break;
			}
		}
	}

	private void markLatestTxnFailed(Long orderId, LocalDateTime now) {
		List<PaymentTransaction> txns = paymentTransactionRepository.findByOrderIdForUpdateOrderByLatest(orderId);
		for (PaymentTransaction txn : txns) {
			if (txn.getStatus() == PaymentTransactionStatus.INITIATED) {
				txn.setStatus(PaymentTransactionStatus.FAILED);
				txn.setUpdatedAt(now);
				paymentTransactionRepository.save(txn);
			}
		}
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}

	private static String trimToNull(String value) {
		if (value == null) {
			return null;
		}
		String trimmed = value.trim();
		return trimmed.isEmpty() ? null : trimmed;
	}
}
