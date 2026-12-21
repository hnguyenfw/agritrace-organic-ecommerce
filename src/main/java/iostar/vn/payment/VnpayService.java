package iostar.vn.payment;

import iostar.vn.common.AuditService;
import iostar.vn.common.AuditSeverity;
import iostar.vn.common.BusinessException;
import iostar.vn.config.HybridProperties;
import iostar.vn.flashsale.FlashSaleCampaign;
import iostar.vn.inventory.ProductBatch;
import iostar.vn.mail.MailService;
import iostar.vn.order.Order;
import iostar.vn.order.OrderBatchAllocationRepository;
import iostar.vn.order.OrderLifecycleService;
import iostar.vn.order.OrderRepository;
import iostar.vn.order.OrderStatus;
import iostar.vn.order.PaymentMethod;
import iostar.vn.order.PaymentStatus;
import iostar.vn.settings.SystemSettingsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClientException;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class VnpayService {

	private static final DateTimeFormatter TXN_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

	private final PaymentTransactionRepository paymentTransactionRepository;
	private final OrderRepository orderRepository;
	private final OrderBatchAllocationRepository orderBatchAllocationRepository;
	private final OrderLifecycleService orderLifecycleService;
	private final VnpayGateway vnpayGateway;
	private final HybridProperties hybridProperties;
	private final SystemSettingsService systemSettingsService;
	private final AuditService auditService;
	private final MailService mailService;
	private final PlatformTransactionManager transactionManager;
	private final Clock clock;

	public record VnpayReturnView(
			boolean signatureValid,
			String txnRef,
			String orderCode,
			String responseCode,
			String transactionStatus,
			OrderStatus orderStatus,
			PaymentStatus paymentStatus,
			long amountVnd,
			String message
	) {
	}

	@Transactional
	public String createPaymentUrl(Order order, String clientIp) {
		if (order == null || order.getId() == null) {
			throw new BusinessException("ORDER_NOT_FOUND", HttpStatus.NOT_FOUND, "Không tìm thấy đơn hàng");
		}
		Order managedOrder = orderRepository.findByIdForUpdate(order.getId())
				.orElseThrow(() -> new BusinessException("ORDER_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy đơn hàng"));

		if (managedOrder.getPaymentMethod() != PaymentMethod.VNPAY
				|| managedOrder.getOrderStatus() != OrderStatus.PENDING
				|| managedOrder.getPaymentStatus() != PaymentStatus.PENDING) {
			throw new BusinessException(
					"INVALID_ORDER_STATE",
					HttpStatus.CONFLICT,
					"Chỉ có thể tạo liên kết thanh toán VNPay cho đơn hàng đang chờ thanh toán"
			);
		}

		LocalDateTime now = LocalDateTime.now(clock);
		int expireMinutes = systemSettingsService.getInt("D1_VNPAY_EXPIRE_MINUTES");
		LocalDateTime expireAt = managedOrder.getPaymentExpiresAt() != null
				? managedOrder.getPaymentExpiresAt()
				: now.plusMinutes(expireMinutes);
		if (managedOrder.getPaymentExpiresAt() == null) {
			managedOrder.setPaymentExpiresAt(expireAt);
			managedOrder.setUpdatedAt(now);
			orderRepository.save(managedOrder);
		}

		List<PaymentTransaction> existingTxns = paymentTransactionRepository
				.findByOrderIdForUpdateOrderByLatest(managedOrder.getId());
		for (PaymentTransaction existing : existingTxns) {
			if (existing.getStatus() == PaymentTransactionStatus.INITIATED
					&& existing.getAmountVnd() == managedOrder.getTotalAmountVnd()) {
				return vnpayGateway.buildPaymentUrl(existing, managedOrder, existing.getClientIp());
			}
		}

		String txnRef = generateUniqueTxnRef(now);
		PaymentTransaction txn = PaymentTransaction.builder()
				.order(managedOrder)
				.provider("VNPAY")
				.txnRef(txnRef)
				.amountVnd(managedOrder.getTotalAmountVnd())
				.status(PaymentTransactionStatus.INITIATED)
				.clientIp((clientIp != null && !clientIp.isBlank()) ? clientIp.trim() : "127.0.0.1")
				.expireAt(expireAt)
				.querydrAttempts(0)
				.createdAt(now)
				.updatedAt(now)
				.build();
		paymentTransactionRepository.save(txn);

		return vnpayGateway.buildPaymentUrl(txn, managedOrder, txn.getClientIp());
	}

	/**
	 * STRICTLY READ-ONLY: NEVER mutates paymentStatus or orderStatus!
	 */
	@Transactional(readOnly = true)
	public VnpayReturnView handleReturnUrl(Map<String, String> params) {
		String secret = hybridProperties.getVnpay().getHashSecret();
		boolean signatureValid = VnpaySignatureUtil.verifyParams(params, secret);
		String txnRef = params != null ? params.get("vnp_TxnRef") : null;
		String responseCode = params != null ? params.get("vnp_ResponseCode") : null;
		String transactionStatus = params != null ? params.get("vnp_TransactionStatus") : null;

		if (txnRef == null || txnRef.isBlank()) {
			return new VnpayReturnView(false, null, null, responseCode, transactionStatus,
					null, null, 0L, "Thiếu mã giao dịch VNPay (vnp_TxnRef)");
		}

		PaymentTransaction txn = paymentTransactionRepository.findByTxnRef(txnRef.trim()).orElse(null);
		if (txn == null) {
			return new VnpayReturnView(signatureValid, txnRef, null, responseCode, transactionStatus,
					null, null, 0L, "Không tìm thấy giao dịch");
		}
		Order order = txn.getOrder();
		String message = !signatureValid
				? "Chữ ký phản hồi không hợp lệ"
				: "Đang chờ xác nhận chính thức từ hệ thống (IPN/QueryDR)";

		return new VnpayReturnView(
				signatureValid,
				txn.getTxnRef(),
				order.getOrderCode(),
				responseCode,
				transactionStatus,
				order.getOrderStatus(),
				order.getPaymentStatus(),
				txn.getAmountVnd(),
				message
		);
	}

	@Transactional
	public Map<String, String> handleIpnCallback(Map<String, String> params) {
		String secret = hybridProperties.getVnpay().getHashSecret();
		if (!VnpaySignatureUtil.verifyParams(params, secret)) {
			return ipnResponse("97", "Invalid Signature");
		}

		String txnRef = params.get("vnp_TxnRef");
		if (txnRef == null || txnRef.isBlank()) {
			return ipnResponse("01", "Order not found");
		}

		Long orderId = paymentTransactionRepository.findOrderIdByTxnRef(txnRef.trim()).orElse(null);
		if (orderId == null) {
			return ipnResponse("01", "Order not found");
		}

		// Strict lock order: product_batches (id ASC) -> flash_sale_campaigns (id ASC) -> order -> payment_txn
		List<Long> batchIds = orderBatchAllocationRepository.findDistinctBatchIdsByOrderId(orderId);
		List<Long> campaignIds = orderBatchAllocationRepository.findDistinctFlashSaleCampaignIdsByOrderId(orderId);
		Map<Long, ProductBatch> lockedBatches = orderLifecycleService.lockBatchesById(batchIds);
		Map<Long, FlashSaleCampaign> lockedCampaigns = orderLifecycleService.lockCampaignsById(campaignIds);
		Order order = orderRepository.findByIdForUpdate(orderId).orElse(null);
		PaymentTransaction txn = paymentTransactionRepository.findByTxnRefForUpdate(txnRef.trim()).orElse(null);
		if (order == null || txn == null) {
			return ipnResponse("01", "Order not found");
		}

		LocalDateTime now = LocalDateTime.now(clock);
		String responseCode = params.get("vnp_ResponseCode");
		String txnStatus = params.get("vnp_TransactionStatus");
		String amountStr = params.get("vnp_Amount");

		// Reject duplicate callbacks on already-settled transactions BEFORE mutating metadata
		if (txn.getStatus() == PaymentTransactionStatus.PAID && order.getPaymentStatus() == PaymentStatus.PAID) {
			return ipnResponse("02", "Order already confirmed");
		}

		Long amountMinor = parseLongOrNull(amountStr);
		long expectedMinor = txn.getAmountVnd() * 100L;
		if (amountMinor == null || amountMinor != expectedMinor) {
			applyIpnMetadata(txn, params, responseCode, txnStatus, now);
			txn.setStatus(PaymentTransactionStatus.NEEDS_RECONCILIATION);
			txn.setReconciliationNote("IPN amount mismatch: expected " + expectedMinor + ", got " + amountStr);
			paymentTransactionRepository.save(txn);
			auditService.record(null, "VNPAY_IPN", "PAYMENT", "VNPAY_IPN_AMOUNT_MISMATCH",
					"order:" + order.getOrderCode(), AuditSeverity.CRITICAL,
					"txnRef=" + txn.getTxnRef() + "; expected=" + expectedMinor + "; got=" + amountStr);
			return ipnResponse("04", "Invalid amount");
		}

		boolean success = "00".equals(responseCode)
				&& (txnStatus == null || txnStatus.isBlank() || "00".equals(txnStatus));
		boolean pending = "00".equals(responseCode) && "01".equals(txnStatus);

		if (pending) {
			// Non-terminal in-progress status (00/01): keep PENDING/INITIATED, do NOT release stock
			return ipnResponse("00", "Confirm Success");
		}

		if (success) {
			if (order.getOrderStatus() == OrderStatus.FAILED
					|| order.getOrderStatus() == OrderStatus.CANCELLED
					|| order.isStockReleased()) {
				// Late 00 IPN on already closed order: NEVER reopen order or re-reserve stock!
				applyIpnMetadata(txn, params, responseCode, txnStatus, now);
				txn.setStatus(PaymentTransactionStatus.NEEDS_RECONCILIATION);
				txn.setReconciliationNote("Late 00 IPN received on " + order.getOrderStatus()
						+ " order (stock_released=" + order.isStockReleased() + ")");
				paymentTransactionRepository.save(txn);

				auditService.record(null, "VNPAY_IPN", "PAYMENT", "VNPAY_LATE_SUCCESS_IPN",
						"order:" + order.getOrderCode(), AuditSeverity.CRITICAL,
						"txnRef=" + txn.getTxnRef() + "; orderStatus=" + order.getOrderStatus()
								+ "; stockReleased=" + order.isStockReleased());
				return ipnResponse("00", "Confirm Success");
			}
			if (order.getOrderStatus() == OrderStatus.PENDING) {
				applyIpnMetadata(txn, params, responseCode, txnStatus, now);
				txn.setStatus(PaymentTransactionStatus.PAID);
				paymentTransactionRepository.save(txn);

				order.setPaymentStatus(PaymentStatus.PAID);
				order.setPaidAt(now);
				order.setOrderStatus(OrderStatus.CONFIRMED);
				order.setConfirmedAt(now);
				order.setUpdatedAt(now);
				orderRepository.save(order);

				auditService.record(null, "VNPAY_IPN", "PAYMENT", "VNPAY_IPN_PAID",
						"order:" + order.getOrderCode(), AuditSeverity.INFO,
						"txnRef=" + txn.getTxnRef() + "; amountVnd=" + txn.getAmountVnd());
				mailService.send(
						order.getUser().getEmail(),
						"Xác nhận thanh toán đơn hàng " + order.getOrderCode(),
						"AgriTrace đã nhận thanh toán VNPay cho đơn hàng " + order.getOrderCode()
								+ " (" + txn.getAmountVnd() + " đ). Đơn hàng đã được xác nhận."
				);
				return ipnResponse("00", "Confirm Success");
			}
			return ipnResponse("02", "Order already confirmed");
		} else {
			if (txn.getStatus() == PaymentTransactionStatus.INITIATED
					&& order.getOrderStatus() == OrderStatus.PENDING) {
				applyIpnMetadata(txn, params, responseCode, txnStatus, now);
				txn.setStatus(PaymentTransactionStatus.FAILED);
				paymentTransactionRepository.save(txn);

				order.setPaymentStatus(PaymentStatus.FAILED);
				order.setOrderStatus(OrderStatus.FAILED);
				order.setFailedAt(now);
				order.setUpdatedAt(now);
				orderLifecycleService.releaseReservedStockForLockedOrder(order, lockedBatches, lockedCampaigns, now);
				orderRepository.save(order);

				auditService.record(null, "VNPAY_IPN", "PAYMENT", "VNPAY_IPN_FAILED",
						"order:" + order.getOrderCode(), AuditSeverity.INFO,
						"txnRef=" + txn.getTxnRef() + "; responseCode=" + responseCode);
			}
			return ipnResponse("00", "Confirm Success");
		}
	}

	public int runQueryDrSweep(boolean forceAllInitiatedForDemo) {
		int firstMinute = systemSettingsService.getInt("D1_QUERYDR_FIRST_MINUTE");
		int retryMinute = systemSettingsService.getInt("D1_QUERYDR_RETRY_MINUTE");
		List<Long> initiatedIds = paymentTransactionRepository.findIdsByStatus(PaymentTransactionStatus.INITIATED);
		if (initiatedIds.isEmpty()) {
			return 0;
		}

		int processed = 0;
		TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
		for (Long txnId : initiatedIds) {
			Boolean didProcess = txTemplate.execute(status ->
					processSingleQueryDr(txnId, forceAllInitiatedForDemo, firstMinute, retryMinute,
							null, "VNPAY_QUERYDR_SCHEDULER", false));
			if (Boolean.TRUE.equals(didProcess)) {
				processed++;
			}
		}
		return processed;
	}

	public PaymentTransaction manualQueryDr(Long txnId, Long actorId, String actorEmail) {
		TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
		PaymentTransaction result = txTemplate.execute(status -> {
			int firstMinute = systemSettingsService.getInt("D1_QUERYDR_FIRST_MINUTE");
			int retryMinute = systemSettingsService.getInt("D1_QUERYDR_RETRY_MINUTE");
			processSingleQueryDr(txnId, true, firstMinute, retryMinute, actorId, actorEmail, true);
			return paymentTransactionRepository.findById(txnId)
					.orElseThrow(() -> new BusinessException("TXN_NOT_FOUND", HttpStatus.NOT_FOUND,
							"Không tìm thấy giao dịch"));
		});
		if (result == null) {
			throw new BusinessException("TXN_NOT_FOUND", HttpStatus.NOT_FOUND, "Không tìm thấy giao dịch");
		}
		return result;
	}

	@Transactional
	public PaymentTransaction simulateRefund(Long txnId, String reason, Long actorId, String actorEmail) {
		if (reason == null || reason.isBlank()) {
			throw new BusinessException("REFUND_REASON_REQUIRED", HttpStatus.BAD_REQUEST,
					"Vui lòng nhập lý do hoàn tiền");
		}
		Long orderId = paymentTransactionRepository.findOrderIdById(txnId)
				.orElseThrow(() -> new BusinessException("TXN_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy giao dịch"));
		Order order = orderRepository.findByIdForUpdate(orderId)
				.orElseThrow(() -> new BusinessException("ORDER_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy đơn hàng"));
		PaymentTransaction txn = paymentTransactionRepository.findByIdForUpdate(txnId)
				.orElseThrow(() -> new BusinessException("TXN_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy giao dịch"));

		if (txn.getStatus() != PaymentTransactionStatus.REFUND_PENDING) {
			throw new BusinessException("INVALID_TXN_STATUS", HttpStatus.CONFLICT,
					"Chỉ được hoàn tiền cho giao dịch đang ở trạng thái REFUND_PENDING");
		}

		LocalDateTime now = LocalDateTime.now(clock);
		String refundRef = "REF-" + now.format(TXN_DATE_FORMAT) + "-"
				+ UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase(Locale.ROOT);

		txn.setStatus(PaymentTransactionStatus.REFUNDED);
		txn.setRefundReason(reason.trim());
		txn.setRefundRef(refundRef);
		txn.setRefundedAt(now);
		txn.setUpdatedAt(now);
		paymentTransactionRepository.save(txn);

		order.setPaymentStatus(PaymentStatus.REFUNDED);
		order.setUpdatedAt(now);
		orderRepository.save(order);

		auditService.record(actorId, actorEmail, "PAYMENT", "VNPAY_SIMULATED_REFUND",
				"txn:" + txn.getTxnRef(), AuditSeverity.WARNING,
				"order=" + order.getOrderCode() + "; refundRef=" + refundRef
						+ "; amountVnd=" + txn.getAmountVnd() + "; reason=" + reason.trim());

		mailService.send(
				order.getUser().getEmail(),
				"Thông báo hoàn tiền đơn hàng " + order.getOrderCode(),
				"AgriTrace đã thực hiện hoàn tiền mô phỏng cho đơn hàng " + order.getOrderCode()
						+ " (mã hoàn tiền: " + refundRef + ", số tiền: " + txn.getAmountVnd() + " đ). Lý do: " + reason.trim()
		);
		return txn;
	}

	private boolean processSingleQueryDr(
			Long txnId,
			boolean force,
			int firstMinute,
			int retryMinute,
			Long actorId,
			String actorEmail,
			boolean allowNeedsReconciliation
	) {
		Long orderId = paymentTransactionRepository.findOrderIdById(txnId).orElse(null);
		if (orderId == null) {
			return false;
		}

		// Strict lock order: product_batches (id ASC) -> flash_sale_campaigns (id ASC) -> order -> payment_txn
		List<Long> batchIds = orderBatchAllocationRepository.findDistinctBatchIdsByOrderId(orderId);
		List<Long> campaignIds = orderBatchAllocationRepository.findDistinctFlashSaleCampaignIdsByOrderId(orderId);
		Map<Long, ProductBatch> lockedBatches = orderLifecycleService.lockBatchesById(batchIds);
		Map<Long, FlashSaleCampaign> lockedCampaigns = orderLifecycleService.lockCampaignsById(campaignIds);
		Order order = orderRepository.findByIdForUpdate(orderId).orElse(null);
		PaymentTransaction txn = paymentTransactionRepository.findByIdForUpdate(txnId).orElse(null);
		if (order == null || txn == null) {
			return false;
		}

		boolean statusEligible = txn.getStatus() == PaymentTransactionStatus.INITIATED
				|| (allowNeedsReconciliation && txn.getStatus() == PaymentTransactionStatus.NEEDS_RECONCILIATION);
		if (!statusEligible) {
			return false;
		}

		LocalDateTime now = LocalDateTime.now(clock);
		if (!force) {
			long elapsedMinutes = Duration.between(txn.getCreatedAt(), now).toMinutes();
			if (txn.getQuerydrAttempts() == 0 && elapsedMinutes < firstMinute) {
				return false;
			}
			if (txn.getQuerydrAttempts() == 1 && elapsedMinutes < retryMinute) {
				return false;
			}
			if (txn.getQuerydrAttempts() >= 2) {
				return false;
			}
		}

		txn.setQuerydrAttempts(txn.getQuerydrAttempts() + 1);
		txn.setLastQuerydrAt(now);
		txn.setUpdatedAt(now);

		VnpayGateway.QueryDrResult result;
		try {
			result = vnpayGateway.queryTransaction(txn);
		} catch (VnpayNetworkException | RestClientException ex) {
			if (txn.getQuerydrAttempts() >= 2) {
				txn.setStatus(PaymentTransactionStatus.NEEDS_RECONCILIATION);
				txn.setReconciliationNote("QueryDR network error on attempt " + txn.getQuerydrAttempts()
						+ ": " + ex.getMessage());
				paymentTransactionRepository.save(txn);
				auditService.record(actorId, actorEmail, "PAYMENT", "VNPAY_QUERYDR_RECONCILE",
						"txn:" + txn.getTxnRef(), AuditSeverity.CRITICAL,
						"order=" + order.getOrderCode() + "; attempts=" + txn.getQuerydrAttempts()
								+ "; error=" + ex.getMessage());
			} else {
				txn.setReconciliationNote("QueryDR attempt " + txn.getQuerydrAttempts()
						+ " network error; retrying at minute " + retryMinute);
				paymentTransactionRepository.save(txn);
				auditService.record(actorId, actorEmail, "PAYMENT", "VNPAY_QUERYDR_RETRY_SCHEDULED",
						"txn:" + txn.getTxnRef(), AuditSeverity.WARNING,
						"order=" + order.getOrderCode() + "; attempt=" + txn.getQuerydrAttempts()
								+ "; retryMinute=" + retryMinute);
			}
			return true;
		}

		txn.setVnpResponseCode(result.responseCode());
		txn.setVnpTransactionStatus(result.transactionStatus());
		if (result.transactionNo() != null) {
			txn.setVnpTransactionNo(result.transactionNo());
		}
		if (result.bankCode() != null) {
			txn.setVnpBankCode(result.bankCode());
		}
		if (result.payDate() != null) {
			txn.setVnpPayDate(result.payDate());
		}
		if (result.rawPayload() != null) {
			txn.setRawPayload(truncate(result.rawPayload(), 4000));
		}

		if (!result.signatureValid()) {
			txn.setStatus(PaymentTransactionStatus.NEEDS_RECONCILIATION);
			txn.setReconciliationNote("QueryDR invalid signature");
			paymentTransactionRepository.save(txn);
			auditService.record(actorId, actorEmail, "PAYMENT", "VNPAY_QUERYDR_BAD_SIGNATURE",
					"txn:" + txn.getTxnRef(), AuditSeverity.CRITICAL,
					"order=" + order.getOrderCode());
			return true;
		}

		long expectedMinor = txn.getAmountVnd() * 100L;
		if (result.isPaid()) {
			if (result.vnpAmountMinor() == null || result.vnpAmountMinor() != expectedMinor) {
				txn.setStatus(PaymentTransactionStatus.NEEDS_RECONCILIATION);
				txn.setReconciliationNote("QueryDR amount mismatch: expected " + expectedMinor
						+ ", got " + result.vnpAmountMinor());
				paymentTransactionRepository.save(txn);
				auditService.record(actorId, actorEmail, "PAYMENT", "VNPAY_QUERYDR_AMOUNT_MISMATCH",
						"txn:" + txn.getTxnRef(), AuditSeverity.CRITICAL,
						"order=" + order.getOrderCode() + "; expected=" + expectedMinor
								+ "; got=" + result.vnpAmountMinor());
				return true;
			}
			if (order.getOrderStatus() == OrderStatus.PENDING) {
				txn.setStatus(PaymentTransactionStatus.PAID);
				paymentTransactionRepository.save(txn);

				order.setPaymentStatus(PaymentStatus.PAID);
				order.setPaidAt(now);
				order.setOrderStatus(OrderStatus.CONFIRMED);
				order.setConfirmedAt(now);
				order.setUpdatedAt(now);
				orderRepository.save(order);

				auditService.record(actorId, actorEmail, "PAYMENT", "VNPAY_QUERYDR_PAID",
						"txn:" + txn.getTxnRef(), AuditSeverity.INFO,
						"order=" + order.getOrderCode() + "; amountVnd=" + txn.getAmountVnd());
			} else if (order.getOrderStatus() == OrderStatus.FAILED
					|| order.getOrderStatus() == OrderStatus.CANCELLED
					|| order.isStockReleased()) {
				txn.setStatus(PaymentTransactionStatus.NEEDS_RECONCILIATION);
				txn.setReconciliationNote("QueryDR found paid transaction on closed order " + order.getOrderStatus());
				paymentTransactionRepository.save(txn);
				auditService.record(actorId, actorEmail, "PAYMENT", "VNPAY_QUERYDR_LATE_PAID",
						"txn:" + txn.getTxnRef(), AuditSeverity.CRITICAL,
						"order=" + order.getOrderCode() + "; orderStatus=" + order.getOrderStatus());
			}
			return true;
		}

		// Unpaid / expired / failed response
		if (result.vnpAmountMinor() != null && result.vnpAmountMinor() != 0L && result.vnpAmountMinor() != expectedMinor) {
			txn.setStatus(PaymentTransactionStatus.NEEDS_RECONCILIATION);
			txn.setReconciliationNote("QueryDR amount mismatch: expected " + expectedMinor
					+ ", got " + result.vnpAmountMinor());
			paymentTransactionRepository.save(txn);
			auditService.record(actorId, actorEmail, "PAYMENT", "VNPAY_QUERYDR_AMOUNT_MISMATCH",
					"txn:" + txn.getTxnRef(), AuditSeverity.CRITICAL,
					"order=" + order.getOrderCode() + "; expected=" + expectedMinor
							+ "; got=" + result.vnpAmountMinor());
			return true;
		}

		if (order.getOrderStatus() == OrderStatus.PENDING) {
			txn.setStatus(PaymentTransactionStatus.FAILED);
			txn.setReconciliationNote("QueryDR confirmed unpaid/expired (" + result.responseCode()
					+ "/" + result.transactionStatus() + ")");
			paymentTransactionRepository.save(txn);

			order.setPaymentStatus(PaymentStatus.FAILED);
			order.setOrderStatus(OrderStatus.FAILED);
			order.setFailedAt(now);
			order.setUpdatedAt(now);
			orderLifecycleService.releaseReservedStockForLockedOrder(order, lockedBatches, lockedCampaigns, now);
			orderRepository.save(order);

			auditService.record(actorId, actorEmail, "PAYMENT", "VNPAY_QUERYDR_FAILED_RELEASED",
					"txn:" + txn.getTxnRef(), AuditSeverity.INFO,
					"order=" + order.getOrderCode() + "; attempt=" + txn.getQuerydrAttempts());
		}
		return true;
	}

	private String generateUniqueTxnRef(LocalDateTime now) {
		String prefix = "VNP" + now.format(TXN_DATE_FORMAT);
		String candidate;
		do {
			candidate = prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase(Locale.ROOT);
		} while (paymentTransactionRepository.existsByTxnRef(candidate));
		return candidate;
	}

	private static void applyIpnMetadata(
			PaymentTransaction txn,
			Map<String, String> params,
			String responseCode,
			String txnStatus,
			LocalDateTime now
	) {
		txn.setVnpTransactionNo(params.get("vnp_TransactionNo"));
		txn.setVnpBankCode(params.get("vnp_BankCode"));
		txn.setVnpResponseCode(responseCode);
		txn.setVnpTransactionStatus(txnStatus);
		txn.setVnpPayDate(params.get("vnp_PayDate"));
		txn.setRawPayload(truncate(params.toString(), 4000));
		txn.setUpdatedAt(now);
	}

	private static Map<String, String> ipnResponse(String code, String message) {
		Map<String, String> response = new LinkedHashMap<>();
		response.put("RspCode", code);
		response.put("Message", message);
		return response;
	}

	private static Long parseLongOrNull(String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		try {
			return Long.parseLong(value.trim());
		} catch (NumberFormatException ex) {
			return null;
		}
	}

	private static String truncate(String value, int maxLength) {
		return value.length() <= maxLength ? value : value.substring(0, maxLength);
	}
}
