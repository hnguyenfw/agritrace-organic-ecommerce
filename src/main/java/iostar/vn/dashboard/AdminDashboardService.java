package iostar.vn.dashboard;

import iostar.vn.cart.SaleType;
import iostar.vn.catalog.DeliveryGroup;
import iostar.vn.common.BusinessException;
import iostar.vn.flashsale.FlashSaleCampaignRepository;
import iostar.vn.inventory.AdjustmentReason;
import iostar.vn.inventory.BatchStatus;
import iostar.vn.inventory.InventoryAdjustmentRepository;
import iostar.vn.inventory.ProductBatchRepository;
import iostar.vn.order.OrderRepository;
import iostar.vn.order.OrderStatus;
import iostar.vn.order.ShipmentStatus;
import iostar.vn.payment.PaymentTransactionRepository;
import iostar.vn.payment.PaymentTransactionStatus;
import iostar.vn.settings.SystemSettingsService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class AdminDashboardService {

	private static final int ALERT_LIMIT_PER_GROUP = 10;
	private static final int DEFAULT_RANGE_DAYS = 30;
	private static final Set<AdjustmentReason> LOSS_REASONS = EnumSet.of(
			AdjustmentReason.DAMAGED,
			AdjustmentReason.LOST,
			AdjustmentReason.EXPIRED_DISPOSED
	);
	private static final Locale VI_LOCALE = Locale.forLanguageTag("vi-VN");

	private final OrderRepository orderRepository;
	private final ProductBatchRepository productBatchRepository;
	private final InventoryAdjustmentRepository inventoryAdjustmentRepository;
	private final FlashSaleCampaignRepository flashSaleCampaignRepository;
	private final PaymentTransactionRepository paymentTransactionRepository;
	private final SystemSettingsService systemSettingsService;
	private final Clock clock;

	@Transactional(readOnly = true)
	public DashboardDtos.SummaryDto getSummary(LocalDate from, LocalDate to, Long categoryId) {
		DateRange range = resolveDateRange(from, to);
		LocalDate today = LocalDate.now(clock);
		LocalDate freshCutoff = today.plusDays(systemSettingsService.getInt("D2_FRESH_NEAR_EXPIRY_DAYS"));
		LocalDate standardCutoff = today.plusDays(systemSettingsService.getInt("D2_STANDARD_NEAR_EXPIRY_DAYS"));

		// KPI-001: Net Revenue (VND, excludes shippingFeeVnd)
		long netRevenueVnd = categoryId == null
				? orderRepository.sumCompletedNetRevenue(OrderStatus.COMPLETED, range.start(), range.endExclusive())
				: orderRepository.sumCompletedNetRevenueByCategory(
						OrderStatus.COMPLETED, range.start(), range.endExclusive(), categoryId);

		// KPI-002: Orders & Cancel Rate
		long totalOrders = categoryId == null
				? orderRepository.countOrdersCreatedBetween(range.start(), range.endExclusive())
				: orderRepository.countOrdersCreatedBetweenByCategory(range.start(), range.endExclusive(), categoryId);
		long completedOrders = categoryId == null
				? orderRepository.countOrdersCompletedBetween(OrderStatus.COMPLETED, range.start(), range.endExclusive())
				: orderRepository.countOrdersCompletedBetweenByCategory(
						OrderStatus.COMPLETED, range.start(), range.endExclusive(), categoryId);
		long cancelledOrders = categoryId == null
				? orderRepository.countOrdersByStatusCreatedBetween(
						OrderStatus.CANCELLED, range.start(), range.endExclusive())
				: orderRepository.countOrdersByStatusCreatedBetweenByCategory(
						OrderStatus.CANCELLED, range.start(), range.endExclusive(), categoryId);
		double cancelRatePercent = totalOrders == 0 ? 0.0 : round2((cancelledOrders * 100.0) / totalOrders);

		// KPI-003: AOV (VND/order)
		Long aovVnd = null;
		String aovLabel = DashboardDtos.INSUFFICIENT_DATA_LABEL;
		if (completedOrders > 0) {
			aovVnd = BigDecimal.valueOf(netRevenueVnd)
					.divide(BigDecimal.valueOf(completedOrders), 0, RoundingMode.HALF_UP)
					.longValue();
			aovLabel = formatVnd(aovVnd) + "/đơn";
		}

		// KPI-004: Inventory & Near-Expiry (CURRENT SNAPSHOT — ignores from/to)
		Object[] invRow = firstRow(productBatchRepository.aggregateInventorySnapshot(
				BatchStatus.DISPOSED,
				BatchStatus.RECALLED,
				DeliveryGroup.FRESH,
				today,
				freshCutoff,
				standardCutoff,
				categoryId
		), 4);
		long freeQty = toLong(invRow[0]);
		long onHandQty = toLong(invRow[1]);
		long nearExpiryBatches = toLong(invRow[2]);
		long expiredUndisposedBatches = toLong(invRow[3]);

		// KPI-005: Flash Sale Sell-Through
		Object[] fsRow = firstRow(orderRepository.aggregateCompletedItemsBySaleType(
				SaleType.FLASH_SALE,
				OrderStatus.COMPLETED,
				range.start(),
				range.endExclusive(),
				categoryId
		), 2);
		long fsSoldQty = toLong(fsRow[0]);
		long fsSoldGrams = toLong(fsRow[1]);
		long fsQuotaQty = flashSaleCampaignRepository.sumQuotaOverlappingWindow(
				range.start(), range.endExclusive(), categoryId);
		double fsSellThroughPercent = fsQuotaQty == 0 ? 0.0 : round2((fsSoldQty * 100.0) / fsQuotaQty);
		double fsSoldKg = round3(fsSoldGrams / 1000.0);

		// KPI-006: Loss & Shrinkage Rate (DAMAGED/LOST/EXPIRED_DISPOSED + SHIPPING -> FAILED with stockDeducted=true)
		Object[] adjLossRow = firstRow(inventoryAdjustmentRepository.aggregateNegativeLossByReasons(
				LOSS_REASONS, range.start(), range.endExclusive(), categoryId), 2);
		Object[] failedOrderRow = firstRow(orderRepository.aggregateDeliveryFailedLoss(
				OrderStatus.FAILED,
				ShipmentStatus.DELIVERY_FAILED,
				range.start(),
				range.endExclusive(),
				categoryId
		), 2);
		long lossQty = toLong(adjLossRow[0]) + toLong(failedOrderRow[0]);
		long lossGrams = toLong(adjLossRow[1]) + toLong(failedOrderRow[1]);
		long receivedQty = productBatchRepository.sumReceivedQtyBetween(
				range.start(), range.endExclusive(), categoryId);
		double lossKg = round3(lossGrams / 1000.0);
		double lossRatePercent = receivedQty == 0 ? 0.0 : round2((lossQty * 100.0) / receivedQty);

		return new DashboardDtos.SummaryDto(
				netRevenueVnd,
				totalOrders,
				completedOrders,
				cancelRatePercent,
				aovVnd,
				aovLabel,
				freeQty,
				onHandQty,
				nearExpiryBatches,
				expiredUndisposedBatches,
				fsSellThroughPercent,
				fsSoldKg,
				lossQty,
				lossKg,
				lossRatePercent
		);
	}

	@Transactional(readOnly = true)
	public DashboardDtos.ChartsDto getCharts(LocalDate from, LocalDate to, String granularity, Long categoryId) {
		DateRange range = resolveDateRange(from, to);
		String mode = (granularity == null || granularity.isBlank())
				? "DAY"
				: granularity.trim().toUpperCase(Locale.ROOT);
		if (!"DAY".equals(mode) && !"MONTH".equals(mode)) {
			throw new BusinessException("INVALID_GRANULARITY", HttpStatus.BAD_REQUEST,
					"Độ phân giải biểu đồ phải là DAY hoặc MONTH");
		}

		List<String> labels = new ArrayList<>();
		List<Long> netRevenueSeries = new ArrayList<>();
		List<Long> orderCountSeries = new ArrayList<>();

		if ("DAY".equals(mode)) {
			List<Object[]> revenueRows = categoryId == null
					? orderRepository.sumCompletedRevenueByDay(OrderStatus.COMPLETED, range.start(), range.endExclusive())
					: orderRepository.sumCompletedRevenueByDayAndCategory(
							OrderStatus.COMPLETED, range.start(), range.endExclusive(), categoryId);
			List<Object[]> orderRows = categoryId == null
					? orderRepository.countOrdersCreatedByDay(range.start(), range.endExclusive())
					: orderRepository.countOrdersCreatedByDayAndCategory(
							range.start(), range.endExclusive(), categoryId);

			Map<String, Long> revenueMap = toDayBucketMap(revenueRows);
			Map<String, Long> orderMap = toDayBucketMap(orderRows);

			for (LocalDate cursor = range.from(); !cursor.isAfter(range.to()); cursor = cursor.plusDays(1)) {
				String key = cursor.toString();
				labels.add(key);
				netRevenueSeries.add(revenueMap.getOrDefault(key, 0L));
				orderCountSeries.add(orderMap.getOrDefault(key, 0L));
			}
		} else {
			List<Object[]> revenueRows = categoryId == null
					? orderRepository.sumCompletedRevenueByMonth(OrderStatus.COMPLETED, range.start(), range.endExclusive())
					: orderRepository.sumCompletedRevenueByMonthAndCategory(
							OrderStatus.COMPLETED, range.start(), range.endExclusive(), categoryId);
			List<Object[]> orderRows = categoryId == null
					? orderRepository.countOrdersCreatedByMonth(range.start(), range.endExclusive())
					: orderRepository.countOrdersCreatedByMonthAndCategory(
							range.start(), range.endExclusive(), categoryId);

			Map<String, Long> revenueMap = toMonthBucketMap(revenueRows);
			Map<String, Long> orderMap = toMonthBucketMap(orderRows);

			YearMonth startYm = YearMonth.from(range.from());
			YearMonth endYm = YearMonth.from(range.to());
			for (YearMonth cursor = startYm; !cursor.isAfter(endYm); cursor = cursor.plusMonths(1)) {
				String key = cursor.toString();
				labels.add(key);
				netRevenueSeries.add(revenueMap.getOrDefault(key, 0L));
				orderCountSeries.add(orderMap.getOrDefault(key, 0L));
			}
		}

		LocalDate today = LocalDate.now(clock);
		LocalDate freshCutoff = today.plusDays(systemSettingsService.getInt("D2_FRESH_NEAR_EXPIRY_DAYS"));
		LocalDate standardCutoff = today.plusDays(systemSettingsService.getInt("D2_STANDARD_NEAR_EXPIRY_DAYS"));

		Object[] statusRow = firstRow(productBatchRepository.aggregateBatchStatusCounts(
				BatchStatus.DISPOSED,
				BatchStatus.RECALLED,
				DeliveryGroup.FRESH,
				today,
				freshCutoff,
				standardCutoff,
				categoryId
		), 4);
		Map<String, Long> batchStatusCounts = new LinkedHashMap<>();
		batchStatusCounts.put(BatchStatus.SAFE.name(), toLong(statusRow[0]));
		batchStatusCounts.put(BatchStatus.NEAR_EXPIRY.name(), toLong(statusRow[1]));
		batchStatusCounts.put(BatchStatus.EXPIRED.name(), toLong(statusRow[2]));
		batchStatusCounts.put(BatchStatus.DISPOSED.name(), toLong(statusRow[3]));

		return new DashboardDtos.ChartsDto(labels, netRevenueSeries, orderCountSeries, batchStatusCounts);
	}

	@Transactional(readOnly = true)
	public DashboardDtos.AlertsDto getAlerts() {
		LocalDateTime now = LocalDateTime.now(clock);
		LocalDate today = now.toLocalDate();
		LocalDate freshCutoff = today.plusDays(systemSettingsService.getInt("D2_FRESH_NEAR_EXPIRY_DAYS"));
		LocalDate standardCutoff = today.plusDays(systemSettingsService.getInt("D2_STANDARD_NEAR_EXPIRY_DAYS"));
		PageRequest top10 = PageRequest.of(0, ALERT_LIMIT_PER_GROUP);

		List<DashboardDtos.BatchAlertItem> nearExpiryWithoutFs = productBatchRepository
				.findTopNearExpiryWithoutActiveFlashSale(
						BatchStatus.DISPOSED,
						BatchStatus.RECALLED,
						DeliveryGroup.FRESH,
						today,
						freshCutoff,
						standardCutoff,
						now,
						top10
				)
				.stream()
				.map(row -> toBatchAlertItem(row, today, BatchStatus.NEAR_EXPIRY.name()))
				.toList();

		List<DashboardDtos.BatchAlertItem> expiredUndisposed = productBatchRepository
				.findTopExpiredUndisposed(
						BatchStatus.DISPOSED,
						BatchStatus.RECALLED,
						today,
						top10
				)
				.stream()
				.map(row -> toBatchAlertItem(row, today, BatchStatus.EXPIRED.name()))
				.toList();

		List<DashboardDtos.PaymentAlertItem> needsReconciliation = paymentTransactionRepository
				.findTopAlertRowsByStatus(PaymentTransactionStatus.NEEDS_RECONCILIATION, top10)
				.stream()
				.map(AdminDashboardService::toPaymentAlertItem)
				.toList();

		List<DashboardDtos.PaymentAlertItem> refundPending = paymentTransactionRepository
				.findTopAlertRowsByStatus(PaymentTransactionStatus.REFUND_PENDING, top10)
				.stream()
				.map(AdminDashboardService::toPaymentAlertItem)
				.toList();

		return new DashboardDtos.AlertsDto(
				nearExpiryWithoutFs,
				expiredUndisposed,
				needsReconciliation,
				refundPending
		);
	}

	private DateRange resolveDateRange(LocalDate from, LocalDate to) {
		LocalDate today = LocalDate.now(clock);
		LocalDate effectiveTo = to != null ? to : today;
		LocalDate effectiveFrom = from != null ? from : effectiveTo.minusDays(DEFAULT_RANGE_DAYS - 1L);
		if (effectiveFrom.isAfter(effectiveTo)) {
			throw new BusinessException("INVALID_DATE_RANGE", HttpStatus.BAD_REQUEST,
					"Ngày bắt đầu không được lớn hơn ngày kết thúc");
		}
		return new DateRange(
				effectiveFrom,
				effectiveTo,
				effectiveFrom.atStartOfDay(),
				effectiveTo.plusDays(1).atStartOfDay()
		);
	}

	private static Map<String, Long> toDayBucketMap(List<Object[]> rows) {
		Map<String, Long> map = new HashMap<>();
		for (Object[] row : rows) {
			int year = toInt(row[0]);
			int month = toInt(row[1]);
			int day = toInt(row[2]);
			String key = LocalDate.of(year, month, day).toString();
			map.put(key, toLong(row[3]));
		}
		return map;
	}

	private static Map<String, Long> toMonthBucketMap(List<Object[]> rows) {
		Map<String, Long> map = new HashMap<>();
		for (Object[] row : rows) {
			int year = toInt(row[0]);
			int month = toInt(row[1]);
			String key = YearMonth.of(year, month).toString();
			map.put(key, toLong(row[2]));
		}
		return map;
	}

	private static DashboardDtos.BatchAlertItem toBatchAlertItem(
			ProductBatchRepository.BatchAlertRow row,
			LocalDate today,
			String status
	) {
		return new DashboardDtos.BatchAlertItem(
				row.batchId(),
				row.batchCode(),
				row.productName(),
				row.skuCode(),
				row.variantName(),
				row.expiryDate(),
				ChronoUnit.DAYS.between(today, row.expiryDate()),
				row.onHandQty(),
				row.reservedQty(),
				row.onHandQty() - row.reservedQty(),
				status
		);
	}

	private static DashboardDtos.PaymentAlertItem toPaymentAlertItem(
			PaymentTransactionRepository.PaymentAlertRow row
	) {
		return new DashboardDtos.PaymentAlertItem(
				row.transactionId(),
				row.txnRef(),
				row.orderId(),
				row.orderCode(),
				row.amountVnd(),
				row.status().name(),
				row.querydrAttempts(),
				row.note(),
				row.updatedAt()
		);
	}

	private static Object[] firstRow(List<Object[]> rows, int size) {
		if (rows == null || rows.isEmpty() || rows.get(0) == null) {
			Object[] zeros = new Object[size];
			for (int i = 0; i < size; i++) {
				zeros[i] = 0L;
			}
			return zeros;
		}
		return rows.get(0);
	}

	private static long toLong(Object value) {
		if (value == null) {
			return 0L;
		}
		if (value instanceof Number num) {
			return num.longValue();
		}
		return Long.parseLong(value.toString());
	}

	private static int toInt(Object value) {
		if (value == null) {
			return 0;
		}
		if (value instanceof Number num) {
			return num.intValue();
		}
		return Integer.parseInt(value.toString());
	}

	private static double round2(double value) {
		return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
	}

	private static double round3(double value) {
		return BigDecimal.valueOf(value).setScale(3, RoundingMode.HALF_UP).doubleValue();
	}

	private static String formatVnd(long amount) {
		NumberFormat nf = NumberFormat.getInstance(VI_LOCALE);
		return nf.format(amount) + " ₫";
	}

	private record DateRange(
			LocalDate from,
			LocalDate to,
			LocalDateTime start,
			LocalDateTime endExclusive
	) {
	}
}
