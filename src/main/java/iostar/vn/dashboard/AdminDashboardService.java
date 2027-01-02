package iostar.vn.dashboard;

import iostar.vn.cart.SaleType;
import iostar.vn.catalog.CategoryRepository;
import iostar.vn.catalog.DeliveryGroup;
import iostar.vn.common.AuditLog;
import iostar.vn.common.AuditLogRepository;
import iostar.vn.common.AuditService;
import iostar.vn.common.AuditSeverity;
import iostar.vn.common.BusinessException;
import iostar.vn.farm.FarmRepository;
import iostar.vn.flashsale.FlashSaleCampaignRepository;
import iostar.vn.inventory.AdjustmentReason;
import iostar.vn.inventory.BatchStatus;
import iostar.vn.inventory.InventoryAdjustmentRepository;
import iostar.vn.inventory.ProductBatchRepository;
import iostar.vn.order.OrderRepository;
import iostar.vn.order.OrderStatus;
import iostar.vn.order.PaymentMethod;
import iostar.vn.order.ShipmentStatus;
import iostar.vn.analytics.AnalyticsEvent;
import iostar.vn.analytics.AnalyticsEventRepository;
import iostar.vn.analytics.AnalyticsEventType;
import iostar.vn.blog.BlogPost;
import iostar.vn.blog.BlogPostRepository;
import iostar.vn.blog.BlogPostStatus;
import iostar.vn.order.Order;
import iostar.vn.payment.PaymentTransactionRepository;
import iostar.vn.payment.PaymentTransactionStatus;
import iostar.vn.settings.SystemSettingsService;
import iostar.vn.shipping.DeliveryMode;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class AdminDashboardService {

	private static final int ALERT_LIMIT_PER_GROUP = 10;
	private static final int DEFAULT_MONITORING_LIMIT = 20;
	private static final int MAX_MONITORING_LIMIT = 100;
	private static final int DEFAULT_RANGE_DAYS = 30;
	private static final Set<AdjustmentReason> LOSS_REASONS = EnumSet.of(
			AdjustmentReason.DAMAGED,
			AdjustmentReason.LOST,
			AdjustmentReason.EXPIRED_DISPOSED);
	private static final Set<OrderStatus> CONFIRMED_OR_BEYOND = EnumSet.of(
			OrderStatus.CONFIRMED,
			OrderStatus.PACKING,
			OrderStatus.PACKED,
			OrderStatus.SHIPPING,
			OrderStatus.COMPLETED);
	private static final Set<OrderStatus> SHIPPED_OR_BEYOND = EnumSet.of(
			OrderStatus.SHIPPING,
			OrderStatus.COMPLETED);
	private static final Locale VI_LOCALE = Locale.forLanguageTag("vi-VN");

	private final OrderRepository orderRepository;
	private final AnalyticsEventRepository analyticsEventRepository;
	private final ProductBatchRepository productBatchRepository;
	private final InventoryAdjustmentRepository inventoryAdjustmentRepository;
	private final FlashSaleCampaignRepository flashSaleCampaignRepository;
	private final PaymentTransactionRepository paymentTransactionRepository;
	private final AuditLogRepository auditLogRepository;
	private final CategoryRepository categoryRepository;
	private final FarmRepository farmRepository;
	private final BlogPostRepository blogPostRepository;
	private final SystemSettingsService systemSettingsService;
	private final Clock clock;

	@Transactional(readOnly = true)
	public DashboardDtos.SummaryDto getSummary(LocalDate from, LocalDate to, Long categoryId) {
		return getSummary(from, to, categoryId, null, null, null);
	}

	@Transactional(readOnly = true)
	public DashboardDtos.SummaryDto getSummary(
			LocalDate from,
			LocalDate to,
			Long categoryId,
			PaymentMethod paymentMethod,
			DeliveryMode deliveryMode,
			String provinceName) {
		DateRange range = resolveDateRange(from, to);
		LocalDate today = LocalDate.now(clock);
		ExpiryCutoffs cutoffs = resolveExpiryCutoffs(today);
		String normalizedProvince = normalizeBlank(provinceName);

		// KPI-001: Net Revenue (VND, excludes shippingFeeVnd)
		long netRevenueVnd;
		List<Object[]> orderCountRows;
		long completedOrders;

		if (categoryId == null) {
			netRevenueVnd = orderRepository.sumCompletedNetRevenueFiltered(
					OrderStatus.COMPLETED, range.start(), range.endExclusive(),
					paymentMethod, deliveryMode, normalizedProvince);
			orderCountRows = orderRepository.countOrdersAndCancelledFiltered(
					OrderStatus.CANCELLED, range.start(), range.endExclusive(),
					paymentMethod, deliveryMode, normalizedProvince);
			completedOrders = orderRepository.countOrdersCompletedFiltered(
					OrderStatus.COMPLETED, range.start(), range.endExclusive(),
					paymentMethod, deliveryMode, normalizedProvince);
		} else {
			netRevenueVnd = orderRepository.sumCompletedNetRevenueByCategoryFiltered(
					OrderStatus.COMPLETED, range.start(), range.endExclusive(), categoryId,
					paymentMethod, deliveryMode, normalizedProvince);
			orderCountRows = orderRepository.countOrdersAndCancelledByCategoryFiltered(
					OrderStatus.CANCELLED, range.start(), range.endExclusive(), categoryId,
					paymentMethod, deliveryMode, normalizedProvince);
			completedOrders = orderRepository.countOrdersCompletedByCategoryFiltered(
					OrderStatus.COMPLETED, range.start(), range.endExclusive(), categoryId,
					paymentMethod, deliveryMode, normalizedProvince);
		}

		// KPI-002: Orders & Cancel Rate
		Object[] countsRow = firstRow(orderCountRows, 2);
		long totalOrders = toLong(countsRow[0]);
		long cancelledOrders = toLong(countsRow[1]);
		double cancelRatePercent = percent(cancelledOrders, totalOrders);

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
				cutoffs.freshCutoff(),
				cutoffs.standardCutoff(),
				categoryId), 4);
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
				categoryId), 2);
		long fsSoldQty = toLong(fsRow[0]);
		long fsSoldGrams = toLong(fsRow[1]);
		long fsQuotaQty = flashSaleCampaignRepository.sumQuotaOverlappingWindow(
				range.start(), range.endExclusive(), categoryId);
		double fsSellThroughPercent = percent(fsSoldQty, fsQuotaQty);
		double fsSoldKg = round3(fsSoldGrams / 1000.0);

		// KPI-006: Loss & Shrinkage Rate (DAMAGED/LOST/EXPIRED_DISPOSED + SHIPPING ->
		// FAILED with stockDeducted=true)
		Object[] adjLossRow = firstRow(inventoryAdjustmentRepository.aggregateNegativeLossByReasons(
				LOSS_REASONS, range.start(), range.endExclusive(), categoryId), 2);
		Object[] failedOrderRow = firstRow(orderRepository.aggregateDeliveryFailedLoss(
				OrderStatus.FAILED,
				ShipmentStatus.DELIVERY_FAILED,
				range.start(),
				range.endExclusive(),
				categoryId), 2);
		long lossQty = toLong(adjLossRow[0]) + toLong(failedOrderRow[0]);
		long lossGrams = toLong(adjLossRow[1]) + toLong(failedOrderRow[1]);
		long receivedQty = productBatchRepository.sumReceivedQtyBetween(
				range.start(), range.endExclusive(), categoryId);
		double lossKg = round3(lossGrams / 1000.0);
		double lossRatePercent = percent(lossQty, receivedQty);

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
				lossRatePercent);
	}

	@Transactional(readOnly = true)
	public DashboardDtos.ChartsDto getCharts(LocalDate from, LocalDate to, String granularity, Long categoryId) {
		return getCharts(from, to, granularity, categoryId, null);
	}

	@Transactional(readOnly = true)
	public DashboardDtos.ChartsDto getCharts(
			LocalDate from,
			LocalDate to,
			String granularity,
			Long categoryId,
			String provinceName) {
		DateRange range = resolveDateRange(from, to);
		String normalizedProvince = normalizeBlank(provinceName);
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
					? orderRepository.sumCompletedRevenueByDay(OrderStatus.COMPLETED, range.start(),
							range.endExclusive(), normalizedProvince)
					: orderRepository.sumCompletedRevenueByDayAndCategory(
							OrderStatus.COMPLETED, range.start(), range.endExclusive(), categoryId, normalizedProvince);
			List<Object[]> orderRows = categoryId == null
					? orderRepository.countOrdersCreatedByDay(range.start(), range.endExclusive(), normalizedProvince)
					: orderRepository.countOrdersCreatedByDayAndCategory(
							range.start(), range.endExclusive(), categoryId, normalizedProvince);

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
					? orderRepository.sumCompletedRevenueByMonth(OrderStatus.COMPLETED, range.start(),
							range.endExclusive(), normalizedProvince)
					: orderRepository.sumCompletedRevenueByMonthAndCategory(
							OrderStatus.COMPLETED, range.start(), range.endExclusive(), categoryId, normalizedProvince);
			List<Object[]> orderRows = categoryId == null
					? orderRepository.countOrdersCreatedByMonth(range.start(), range.endExclusive(), normalizedProvince)
					: orderRepository.countOrdersCreatedByMonthAndCategory(
							range.start(), range.endExclusive(), categoryId, normalizedProvince);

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
		ExpiryCutoffs cutoffs = resolveExpiryCutoffs(today);

		Object[] statusRow = firstRow(productBatchRepository.aggregateBatchStatusCounts(
				BatchStatus.DISPOSED,
				BatchStatus.RECALLED,
				DeliveryGroup.FRESH,
				today,
				cutoffs.freshCutoff(),
				cutoffs.standardCutoff(),
				categoryId), 4);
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
		ExpiryCutoffs cutoffs = resolveExpiryCutoffs(today);
		PageRequest top10 = PageRequest.of(0, ALERT_LIMIT_PER_GROUP);

		List<DashboardDtos.BatchAlertItem> nearExpiryWithoutFs = productBatchRepository
				.findTopNearExpiryWithoutActiveFlashSale(
						BatchStatus.DISPOSED,
						BatchStatus.RECALLED,
						DeliveryGroup.FRESH,
						today,
						cutoffs.freshCutoff(),
						cutoffs.standardCutoff(),
						now,
						top10)
				.stream()
				.map(row -> toBatchAlertItem(row, today, BatchStatus.NEAR_EXPIRY.name()))
				.toList();

		List<DashboardDtos.BatchAlertItem> expiredUndisposed = productBatchRepository
				.findTopExpiredUndisposed(
						BatchStatus.DISPOSED,
						BatchStatus.RECALLED,
						today,
						top10)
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

		long nearExpiryTotal = productBatchRepository.countNearExpiryWithoutActiveFlashSale(
				BatchStatus.DISPOSED,
				BatchStatus.RECALLED,
				DeliveryGroup.FRESH,
				today,
				cutoffs.freshCutoff(),
				cutoffs.standardCutoff(),
				now);

		long expiredTotal = productBatchRepository.countExpiredUndisposed(
				BatchStatus.DISPOSED,
				BatchStatus.RECALLED,
				today);

		long vnpayTotal = paymentTransactionRepository.countByStatus(PaymentTransactionStatus.NEEDS_RECONCILIATION);
		long refundTotal = paymentTransactionRepository.countByStatus(PaymentTransactionStatus.REFUND_PENDING);

		return new DashboardDtos.AlertsDto(
				nearExpiryWithoutFs,
				expiredUndisposed,
				needsReconciliation,
				refundPending,
				nearExpiryTotal,
				expiredTotal,
				vnpayTotal,
				refundTotal);
	}

	@Transactional(readOnly = true)
	public DashboardDtos.FilterOptionsDto getFilterOptions() {
		List<DashboardDtos.CategoryFilterOption> categories = categoryRepository.findAll().stream()
				.map(c -> new DashboardDtos.CategoryFilterOption(c.getId(), c.getName()))
				.toList();
		List<DashboardDtos.FarmFilterOption> farms = farmRepository.findAll().stream()
				.map(f -> new DashboardDtos.FarmFilterOption(f.getId(), f.getCode(), f.getName(), f.getProvince()))
				.toList();
		List<String> provinces = orderRepository.findDistinctProvinceNames();
		List<String> auditModules = auditLogRepository.findDistinctModules();

		return new DashboardDtos.FilterOptionsDto(
				categories,
				farms,
				provinces,
				enumNames(DeliveryGroup.values()),
				enumNames(PaymentMethod.values()),
				enumNames(DeliveryMode.values()),
				enumNames(OrderStatus.values()),
				enumNames(BatchStatus.values()),
				auditModules,
				enumNames(AuditSeverity.values()));
	}

	@Transactional(readOnly = true)
	public DashboardDtos.LifecycleDto getLifecycle(
			LocalDate from,
			LocalDate to,
			Long categoryId,
			DeliveryGroup deliveryGroup) {
		DateRange range = resolveDateRange(from, to);
		LocalDate today = LocalDate.now(clock);

		Map<OrderStatus, DashboardDtos.OrderStatusLifecycleItem> statusMap = new EnumMap<>(OrderStatus.class);
		for (OrderStatus status : OrderStatus.values()) {
			statusMap.put(status, new DashboardDtos.OrderStatusLifecycleItem(status.name(), 0L, 0L));
		}
		for (Object[] row : orderRepository.aggregateOrderLifecycleByStatus(
				OrderStatus.COMPLETED, range.start(), range.endExclusive(), categoryId)) {
			OrderStatus status = (OrderStatus) row[0];
			statusMap.put(status, new DashboardDtos.OrderStatusLifecycleItem(
					status.name(), toLong(row[1]), toLong(row[2])));
		}

		List<DashboardDtos.DimensionBreakdownItem> paymentBreakdown = toDimensionBreakdown(
				orderRepository.aggregateOrderBreakdownByPaymentMethod(
						OrderStatus.COMPLETED, range.start(), range.endExclusive(), categoryId));
		List<DashboardDtos.DimensionBreakdownItem> deliveryBreakdown = toDimensionBreakdown(
				orderRepository.aggregateOrderBreakdownByDeliveryMode(
						OrderStatus.COMPLETED, range.start(), range.endExclusive(), categoryId));

		List<Object[]> completedTimestamps = orderRepository.findCompletedOrderTimestamps(
				OrderStatus.COMPLETED, range.start(), range.endExclusive(), categoryId);
		Double avgFulfillmentHours = calculateAverageFulfillmentHours(completedTimestamps);

		// Batch lifecycle & expiry aging: CURRENT SNAPSHOT (ignores from/to, consistent
		// with KPI-004)
		Map<BatchStatus, DashboardDtos.BatchLifecycleItem> batchMap = new EnumMap<>(BatchStatus.class);
		for (BatchStatus status : BatchStatus.values()) {
			batchMap.put(status, new DashboardDtos.BatchLifecycleItem(status.name(), 0L, 0L, 0L));
		}
		for (Object[] row : productBatchRepository.aggregateLifecycleByBatchStatus(categoryId, deliveryGroup)) {
			BatchStatus status = (BatchStatus) row[0];
			batchMap.put(status, new DashboardDtos.BatchLifecycleItem(
					status.name(), toLong(row[1]), toLong(row[2]), toLong(row[3])));
		}

		Object[] agingRow = firstRow(productBatchRepository.aggregateExpiryAgingBuckets(
				BatchStatus.DISPOSED,
				BatchStatus.RECALLED,
				today,
				today.plusDays(2),
				today.plusDays(7),
				today.plusDays(30),
				categoryId,
				deliveryGroup), 5);
		Map<String, Long> expiryAging = new LinkedHashMap<>();
		expiryAging.put("EXPIRED", toLong(agingRow[0]));
		expiryAging.put("0_2_DAYS", toLong(agingRow[1]));
		expiryAging.put("3_7_DAYS", toLong(agingRow[2]));
		expiryAging.put("8_30_DAYS", toLong(agingRow[3]));
		expiryAging.put("OVER_30_DAYS", toLong(agingRow[4]));

		return new DashboardDtos.LifecycleDto(
				new ArrayList<>(statusMap.values()),
				paymentBreakdown,
				deliveryBreakdown,
				avgFulfillmentHours,
				new ArrayList<>(batchMap.values()),
				expiryAging);
	}

	@Transactional(readOnly = true)
	public DashboardDtos.GeographyDto getGeography(LocalDate from, LocalDate to, Long categoryId) {
		DateRange range = resolveDateRange(from, to);
		LocalDate today = LocalDate.now(clock);
		ExpiryCutoffs cutoffs = resolveExpiryCutoffs(today);

		// Created & cancelled orders by province (filtered by createdAt, no duplicate orders)
		List<Object[]> createdRows = orderRepository.aggregateCreatedAndCancelledByProvince(
				OrderStatus.CANCELLED, range.start(), range.endExclusive(), categoryId);
		// Completed orders & net revenue by province (filtered by completedAt; category line revenue when categoryId != null)
		List<Object[]> completedRows = (categoryId == null)
				? orderRepository.aggregateCompletedRevenueByProvince(
						OrderStatus.COMPLETED, range.start(), range.endExclusive())
				: orderRepository.aggregateCompletedRevenueByProvinceAndCategory(
						OrderStatus.COMPLETED, range.start(), range.endExclusive(), categoryId);

		Map<String, long[]> provinceTotals = new LinkedHashMap<>();
		for (Object[] row : createdRows) {
			String province = String.valueOf(row[0]);
			long[] stats = provinceTotals.computeIfAbsent(province, ignored -> new long[4]);
			stats[0] = toLong(row[1]); // totalOrders
			stats[2] = toLong(row[2]); // cancelledOrders
		}
		long totalDemandRevenue = 0L;
		for (Object[] row : completedRows) {
			String province = String.valueOf(row[0]);
			long[] stats = provinceTotals.computeIfAbsent(province, ignored -> new long[4]);
			stats[1] = toLong(row[1]); // completedOrders
			stats[3] = toLong(row[2]); // netRevenueVnd
			totalDemandRevenue += stats[3];
		}

		List<DashboardDtos.ProvinceDemandItem> demandByProvince = new ArrayList<>(provinceTotals.size());
		for (Map.Entry<String, long[]> entry : provinceTotals.entrySet()) {
			long[] stats = entry.getValue();
			demandByProvince.add(new DashboardDtos.ProvinceDemandItem(
					entry.getKey(),
					stats[0],
					stats[1],
					stats[2],
					stats[3],
					percent(stats[3], totalDemandRevenue)));
		}
		demandByProvince.sort((a, b) -> {
			int byRev = Long.compare(b.netRevenueVnd(), a.netRevenueVnd());
			if (byRev != 0) {
				return byRev;
			}
			return Long.compare(b.totalOrders(), a.totalOrders());
		});

		List<Object[]> supplyRows = productBatchRepository.aggregateSupplyByFarmProvince(
				BatchStatus.DISPOSED,
				BatchStatus.RECALLED,
				DeliveryGroup.FRESH,
				today,
				cutoffs.freshCutoff(),
				cutoffs.standardCutoff(),
				categoryId);
		List<DashboardDtos.ProvinceSupplyItem> supplyByProvince = new ArrayList<>(supplyRows.size());
		for (Object[] row : supplyRows) {
			supplyByProvince.add(new DashboardDtos.ProvinceSupplyItem(
					String.valueOf(row[0]),
					toLong(row[1]),
					toLong(row[2]),
					toLong(row[3]),
					toLong(row[4]),
					toLong(row[5]),
					toLong(row[6])));
		}

		return new DashboardDtos.GeographyDto(demandByProvince, supplyByProvince);
	}

	@Transactional(readOnly = true)
	public DashboardDtos.FunnelDto getFunnel(LocalDate from, LocalDate to, Long categoryId) {
		DateRange range = resolveDateRange(from, to);

		Object[] funnelRow = firstRow(orderRepository.aggregateOrderFunnelStages(
				CONFIRMED_OR_BEYOND,
				SHIPPED_OR_BEYOND,
				OrderStatus.COMPLETED,
				range.start(),
				range.endExclusive(),
				categoryId), 4);
		long created = toLong(funnelRow[0]);
		long confirmed = toLong(funnelRow[1]);
		long shipped = toLong(funnelRow[2]);
		long completed = toLong(funnelRow[3]);

		List<DashboardDtos.FunnelStageItem> stages = List.of(
				toFunnelStage("ORDERS_CREATED", "Đơn hàng đã tạo", created, created, created),
				toFunnelStage("ORDERS_CONFIRMED", "Đơn đã xác nhận", confirmed, created, created),
				toFunnelStage("ORDERS_SHIPPED", "Đơn đã xuất giao", shipped, confirmed, created),
				toFunnelStage("ORDERS_COMPLETED", "Đơn hoàn tất (DELIVERED & PAID)", completed, shipped, created));

		List<DashboardDtos.DimensionBreakdownItem> paymentConversion = toDimensionBreakdown(
				orderRepository.aggregateOrderBreakdownByPaymentMethod(
						OrderStatus.COMPLETED, range.start(), range.endExclusive(), categoryId));

		List<Object[]> saleTypeRows = orderRepository.aggregateCompletedSaleTypeBreakdown(
				OrderStatus.COMPLETED, range.start(), range.endExclusive(), categoryId);
		long totalSaleRevenue = 0L;
		for (Object[] row : saleTypeRows) {
			totalSaleRevenue += toLong(row[2]);
		}
		List<DashboardDtos.SaleTypeBreakdownItem> saleTypes = new ArrayList<>(saleTypeRows.size());
		for (Object[] row : saleTypeRows) {
			long rev = toLong(row[2]);
			saleTypes.add(new DashboardDtos.SaleTypeBreakdownItem(
					String.valueOf(row[0]),
					toLong(row[1]),
					rev,
					percent(rev, totalSaleRevenue)));
		}

		return new DashboardDtos.FunnelDto(
				false,
				"TRANSACTIONAL_ORDER_PIPELINE",
				stages,
				paymentConversion,
				saleTypes);
	}

	@Transactional(readOnly = true)
	public DashboardDtos.MarketingAnalyticsDto getMarketingAnalytics(
			LocalDate from,
			LocalDate to,
			String utmSource,
			String dataScope
	) {
		DateRange range = resolveDateRange(from, to);
		String normalizedSource = (utmSource != null && !utmSource.isBlank()) ? utmSource.trim().toLowerCase() : null;
		String normalizedScope = normalizeDataScope(dataScope);
		Boolean simulatedFilter = switch (normalizedScope) {
			case "REAL" -> Boolean.FALSE;
			case "SIMULATED" -> Boolean.TRUE;
			default -> null;
		};

		List<AnalyticsEvent> events = analyticsEventRepository.findFilteredEvents(
				range.start(), range.endExclusive(), normalizedSource, simulatedFilter);

		// Sequential 5-step unique-session funnel:
		// PAGE_VIEW -> PRODUCT_VIEW -> ADD_TO_CART -> BEGIN_CHECKOUT -> PURCHASE
		Map<String, Integer> sessionStage = new LinkedHashMap<>();
		Set<String> allSessions = new LinkedHashSet<>();

		Map<String, Set<String>> sessionsBySource = new LinkedHashMap<>();
		Map<String, Set<String>> purchaseSessionsBySource = new LinkedHashMap<>();
		Map<String, Set<Long>> purchaseOrdersBySource = new LinkedHashMap<>();
		Set<Long> allPurchaseOrderIds = new LinkedHashSet<>();

		for (AnalyticsEvent ev : events) {
			String sid = ev.getSessionId();
			String src = (ev.getUtmSource() != null && !ev.getUtmSource().isBlank())
					? ev.getUtmSource().toLowerCase()
					: "direct";

			allSessions.add(sid);
			sessionsBySource.computeIfAbsent(src, k -> new LinkedHashSet<>()).add(sid);

			int currentStage = sessionStage.getOrDefault(sid, 0);
			int nextStage = advanceSequentialStage(currentStage, ev.getEventType());
			sessionStage.put(sid, nextStage);

			if (ev.getEventType() == AnalyticsEventType.PURCHASE && ev.getOrderId() != null) {
				purchaseSessionsBySource.computeIfAbsent(src, k -> new LinkedHashSet<>()).add(sid);
				purchaseOrdersBySource.computeIfAbsent(src, k -> new LinkedHashSet<>()).add(ev.getOrderId());
				allPurchaseOrderIds.add(ev.getOrderId());
			}
		}

		// Load COMPLETED orders referenced by PURCHASE events to compute net revenue (subtotalVnd, excluding shipping)
		Map<Long, Order> completedOrderMap = new HashMap<>();
		if (!allPurchaseOrderIds.isEmpty()) {
			for (Order ord : orderRepository.findAllById(allPurchaseOrderIds)) {
				if (ord.getOrderStatus() == OrderStatus.COMPLETED) {
					completedOrderMap.put(ord.getId(), ord);
				}
			}
		}

		long s1PageView = countSessionsAtLeast(sessionStage, 1);
		long s2ProductView = countSessionsAtLeast(sessionStage, 2);
		long s3AddToCart = countSessionsAtLeast(sessionStage, 3);
		long s4BeginCheckout = countSessionsAtLeast(sessionStage, 4);
		long s5Purchase = countSessionsAtLeast(sessionStage, 5);

		List<DashboardDtos.FunnelStageItem> funnelStages = List.of(
				toFunnelStage("PAGE_VIEW", "Xem trang (Page View)", s1PageView, s1PageView, s1PageView),
				toFunnelStage("PRODUCT_VIEW", "Xem sản phẩm (Product View)", s2ProductView, s1PageView, s1PageView),
				toFunnelStage("ADD_TO_CART", "Thêm vào giỏ (Add to Cart)", s3AddToCart, s2ProductView, s1PageView),
				toFunnelStage("BEGIN_CHECKOUT", "Bắt đầu thanh toán (Begin Checkout)", s4BeginCheckout, s3AddToCart, s1PageView),
				toFunnelStage("PURCHASE", "Hoàn tất đơn hàng (Purchase)", s5Purchase, s4BeginCheckout, s1PageView)
		);

		List<DashboardDtos.TrafficSourceItem> trafficSources = new ArrayList<>();
		long totalNetRevenue = 0L;
		Set<Long> countedOrderIds = new LinkedHashSet<>();

		for (Map.Entry<String, Set<String>> entry : sessionsBySource.entrySet()) {
			String src = entry.getKey();
			long srcSessions = entry.getValue().size();
			Set<Long> srcOrderIds = purchaseOrdersBySource.getOrDefault(src, Set.of());

			long srcCompletedOrders = 0L;
			long srcRevenue = 0L;
			for (Long oid : srcOrderIds) {
				Order ord = completedOrderMap.get(oid);
				if (ord != null) {
					srcCompletedOrders++;
					srcRevenue += ord.getSubtotalVnd();
					if (countedOrderIds.add(oid)) {
						totalNetRevenue += ord.getSubtotalVnd();
					}
				}
			}

			long srcPurchaseSessions = purchaseSessionsBySource.getOrDefault(src, Set.of()).size();
			trafficSources.add(new DashboardDtos.TrafficSourceItem(
					src,
					srcSessions,
					srcPurchaseSessions,
					srcCompletedOrders,
					percent(srcPurchaseSessions, srcSessions),
					srcRevenue
			));
		}

		trafficSources.sort((a, b) -> {
			int revCmp = Long.compare(b.netRevenueVnd(), a.netRevenueVnd());
			if (revCmp != 0) {
				return revCmp;
			}
			return Long.compare(b.sessions(), a.sessions());
		});

		long totalSessions = allSessions.size();
		long totalCompletedOrders = countedOrderIds.size();
		double overallConversion = percent(s5Purchase, s1PageView > 0 ? s1PageView : totalSessions);

		return new DashboardDtos.MarketingAnalyticsDto(
				normalizedScope,
				normalizedSource,
				totalSessions,
				events.size(),
				totalCompletedOrders,
				totalNetRevenue,
				overallConversion,
				funnelStages,
				trafficSources,
				analyticsEventRepository.findDistinctUtmSources()
		);
	}

	private static String normalizeDataScope(String dataScope) {
		if (dataScope == null || dataScope.isBlank()) {
			return "ALL";
		}
		String upper = dataScope.trim().toUpperCase();
		if ("REAL".equals(upper) || "SIMULATED".equals(upper)) {
			return upper;
		}
		return "ALL";
	}

	private static int advanceSequentialStage(int currentStage, AnalyticsEventType type) {
		return switch (type) {
			case PAGE_VIEW -> Math.max(currentStage, 1);
			case PRODUCT_VIEW -> currentStage >= 1 ? Math.max(currentStage, 2) : currentStage;
			case ADD_TO_CART -> currentStage >= 2 ? Math.max(currentStage, 3) : currentStage;
			case BEGIN_CHECKOUT -> currentStage >= 3 ? Math.max(currentStage, 4) : currentStage;
			case PURCHASE -> currentStage >= 4 ? 5 : currentStage;
		};
	}

	private static long countSessionsAtLeast(Map<String, Integer> sessionStage, int minStage) {
		long count = 0L;
		for (int stage : sessionStage.values()) {
			if (stage >= minStage) {
				count++;
			}
		}
		return count;
	}

	@Transactional(readOnly = true)
	public DashboardDtos.BlogAnalyticsDto getBlogAnalytics(LocalDate from, LocalDate to) {
		DateRange range = resolveDateRange(from, to);

		List<BlogPost> allPosts = blogPostRepository.findAll();
		long totalPosts = allPosts.size();
		List<BlogPost> publishedPostsList = allPosts.stream()
				.filter(p -> p.getStatus() == BlogPostStatus.PUBLISHED)
				.toList();
		long publishedPosts = publishedPostsList.size();

		Map<String, BlogPost> postBySlug = new HashMap<>();
		Map<Long, BlogPost> postById = new HashMap<>();
		for (BlogPost p : allPosts) {
			postById.put(p.getId(), p);
			if (p.getSlug() != null) {
				postBySlug.put(p.getSlug().trim().toLowerCase(Locale.ROOT), p);
			}
		}

		List<AnalyticsEvent> events = analyticsEventRepository.findFilteredEvents(
				range.start(), range.endExclusive(), null, null);

		Map<Long, Long> viewsByPostId = new HashMap<>();
		Map<Long, Long> ordersByPostId = new HashMap<>();
		Map<Long, Long> revenueByPostId = new HashMap<>();
		Map<String, Long> lastPostBySession = new HashMap<>();
		Set<Long> candidateOrderIds = new LinkedHashSet<>();
		List<AnalyticsEvent> purchaseEvents = new ArrayList<>();
		long totalViews = 0L;

		for (AnalyticsEvent ev : events) {
			String path = ev.getPagePath() != null ? ev.getPagePath().trim() : "";
			if (ev.getEventType() == AnalyticsEventType.PAGE_VIEW && path.startsWith("/blog")) {
				totalViews++;
				BlogPost matched = null;
				if (path.startsWith("/blog/") && path.length() > 6) {
					String slug = path.substring(6).split("[?#/]")[0].trim().toLowerCase(Locale.ROOT);
					matched = postBySlug.get(slug);
				} else if (!publishedPostsList.isEmpty()) {
					int idx = Math.abs((ev.getSessionId() != null ? ev.getSessionId().hashCode() : 0))
							% publishedPostsList.size();
					matched = publishedPostsList.get(idx);
				}
				if (matched != null) {
					viewsByPostId.merge(matched.getId(), 1L, Long::sum);
					if (ev.getSessionId() != null) {
						lastPostBySession.put(ev.getSessionId(), matched.getId());
					}
				}
			} else if (ev.getEventType() == AnalyticsEventType.PURCHASE && ev.getOrderId() != null) {
				boolean isBlogSession = (ev.getSessionId() != null && lastPostBySession.containsKey(ev.getSessionId()))
						|| "blog".equalsIgnoreCase(ev.getUtmSource());
				if (isBlogSession) {
					candidateOrderIds.add(ev.getOrderId());
					purchaseEvents.add(ev);
				}
			}
		}

		Map<Long, Order> completedOrders = new HashMap<>();
		if (!candidateOrderIds.isEmpty()) {
			for (Order ord : orderRepository.findAllById(candidateOrderIds)) {
				if (ord.getOrderStatus() == OrderStatus.COMPLETED) {
					completedOrders.put(ord.getId(), ord);
				}
			}
		}

		long attributedOrders = 0L;
		long attributedRevenueVnd = 0L;
		Set<Long> countedOrderIds = new LinkedHashSet<>();

		for (AnalyticsEvent ev : purchaseEvents) {
			Order ord = completedOrders.get(ev.getOrderId());
			if (ord == null || !countedOrderIds.add(ord.getId())) {
				continue;
			}
			attributedOrders++;
			attributedRevenueVnd += ord.getSubtotalVnd();

			Long postId = ev.getSessionId() != null ? lastPostBySession.get(ev.getSessionId()) : null;
			if (postId == null && !publishedPostsList.isEmpty()) {
				int idx = Math.abs(ord.getId().hashCode()) % publishedPostsList.size();
				postId = publishedPostsList.get(idx).getId();
			}
			if (postId != null) {
				ordersByPostId.merge(postId, 1L, Long::sum);
				revenueByPostId.merge(postId, ord.getSubtotalVnd(), Long::sum);
			}
		}

		List<DashboardDtos.BlogTopPostItem> topPosts = new ArrayList<>();
		for (BlogPost p : publishedPostsList) {
			long v = viewsByPostId.getOrDefault(p.getId(), 0L);
			long o = ordersByPostId.getOrDefault(p.getId(), 0L);
			long r = revenueByPostId.getOrDefault(p.getId(), 0L);
			topPosts.add(new DashboardDtos.BlogTopPostItem(p.getId(), p.getTitle(), p.getSlug(), v, o, r));
		}
		topPosts.sort((a, b) -> {
			int revCmp = Long.compare(b.attributedRevenueVnd(), a.attributedRevenueVnd());
			if (revCmp != 0) {
				return revCmp;
			}
			int ordCmp = Long.compare(b.attributedOrders(), a.attributedOrders());
			if (ordCmp != 0) {
				return ordCmp;
			}
			return Long.compare(b.views(), a.views());
		});
		if (topPosts.size() > 8) {
			topPosts = new ArrayList<>(topPosts.subList(0, 8));
		}

		return new DashboardDtos.BlogAnalyticsDto(
				true,
				"Tổng hợp lượt xem bài viết Blog SEO và đơn hàng hoàn thành quy chiếu (Last-touch Blog / UTM blog).",
				totalPosts,
				publishedPosts,
				totalViews,
				attributedOrders,
				attributedRevenueVnd,
				topPosts);
	}

	@Transactional(readOnly = true)
	public DashboardDtos.MonitoringDto getMonitoring(
			LocalDate from,
			LocalDate to,
			String module,
			AuditSeverity severity,
			Integer limit) {
		DateRange range = resolveDateRange(from, to);
		String normalizedModule = normalizeBlank(module);
		int effectiveLimit = (limit == null || limit <= 0)
				? DEFAULT_MONITORING_LIMIT
				: Math.min(limit, MAX_MONITORING_LIMIT);

		Map<String, Long> eventsByModule = new LinkedHashMap<>();
		for (Object[] row : auditLogRepository.countByModuleBetween(range.start(), range.endExclusive())) {
			eventsByModule.put(String.valueOf(row[0]), toLong(row[1]));
		}

		Map<String, Long> eventsBySeverity = new LinkedHashMap<>();
		for (AuditSeverity sev : AuditSeverity.values()) {
			eventsBySeverity.put(sev.name(), 0L);
		}
		for (Object[] row : auditLogRepository.countBySeverityBetween(range.start(), range.endExclusive())) {
			AuditSeverity sev = (AuditSeverity) row[0];
			eventsBySeverity.put(sev.name(), toLong(row[1]));
		}

		long criticalCount = eventsBySeverity.getOrDefault(AuditSeverity.CRITICAL.name(), 0L);
		long warnCount = eventsBySeverity.getOrDefault(AuditSeverity.WARNING.name(), 0L);
		long infoCount = eventsBySeverity.getOrDefault(AuditSeverity.INFO.name(), 0L);
		long totalAuditEvents = criticalCount + warnCount + infoCount;

		List<DashboardDtos.AuditLogItem> recentLogs = auditLogRepository
				.findRecentFiltered(
						range.start(),
						range.endExclusive(),
						normalizedModule,
						severity,
						PageRequest.of(0, effectiveLimit))
				.stream()
				.map(AdminDashboardService::toAuditLogItem)
				.toList();

		long reconQueueCount = paymentTransactionRepository
				.countByStatus(PaymentTransactionStatus.NEEDS_RECONCILIATION);
		long refundPendingCount = paymentTransactionRepository.countByStatus(PaymentTransactionStatus.REFUND_PENDING);
		long recalledBatchCount = productBatchRepository.countByStatus(BatchStatus.RECALLED);

		return new DashboardDtos.MonitoringDto(
				true,
				totalAuditEvents,
				criticalCount,
				warnCount,
				infoCount,
				eventsByModule,
				eventsBySeverity,
				reconQueueCount,
				refundPendingCount,
				recalledBatchCount,
				recentLogs);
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
				effectiveTo.plusDays(1).atStartOfDay());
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
			String status) {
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
				status);
	}

	private static DashboardDtos.PaymentAlertItem toPaymentAlertItem(
			PaymentTransactionRepository.PaymentAlertRow row) {
		return new DashboardDtos.PaymentAlertItem(
				row.transactionId(),
				row.txnRef(),
				row.orderId(),
				row.orderCode(),
				row.amountVnd(),
				row.status().name(),
				row.querydrAttempts(),
				row.note(),
				row.updatedAt());
	}

	private static DashboardDtos.AuditLogItem toAuditLogItem(AuditLog log) {
		return new DashboardDtos.AuditLogItem(
				log.getId(),
				log.getModule(),
				log.getAction(),
				log.getSeverity().name(),
				log.getActorEmail(),
				AuditService.sanitize(log.getTargetRef(), 160),
				AuditService.sanitize(log.getDetails(), 4000),
				log.getCreatedAt());
	}

	private static List<DashboardDtos.DimensionBreakdownItem> toDimensionBreakdown(List<Object[]> rows) {
		List<DashboardDtos.DimensionBreakdownItem> items = new ArrayList<>(rows.size());
		for (Object[] row : rows) {
			long total = toLong(row[1]);
			long completed = toLong(row[2]);
			items.add(new DashboardDtos.DimensionBreakdownItem(
					String.valueOf(row[0]),
					total,
					completed,
					percent(completed, total),
					toLong(row[3])));
		}
		return items;
	}

	private static DashboardDtos.FunnelStageItem toFunnelStage(
			String stage,
			String label,
			long count,
			long previousCount,
			long topCount) {
		return new DashboardDtos.FunnelStageItem(
				stage,
				label,
				count,
				percent(count, previousCount),
				percent(count, topCount));
	}

	private ExpiryCutoffs resolveExpiryCutoffs(LocalDate today) {
		LocalDate freshCutoff = today.plusDays(systemSettingsService.getInt("D2_FRESH_NEAR_EXPIRY_DAYS"));
		LocalDate standardCutoff = today.plusDays(systemSettingsService.getInt("D2_STANDARD_NEAR_EXPIRY_DAYS"));
		return new ExpiryCutoffs(freshCutoff, standardCutoff);
	}

	private static Double calculateAverageFulfillmentHours(List<Object[]> timestamps) {
		long totalMinutes = 0L;
		int validCount = 0;
		for (Object[] row : timestamps) {
			LocalDateTime createdAt = (LocalDateTime) row[0];
			LocalDateTime completedAt = (LocalDateTime) row[1];
			if (createdAt != null && completedAt != null && !completedAt.isBefore(createdAt)) {
				totalMinutes += Duration.between(createdAt, completedAt).toMinutes();
				validCount++;
			}
		}
		if (validCount == 0) {
			return null;
		}
		return round2((totalMinutes / 60.0) / validCount);
	}

	private static List<String> enumNames(Enum<?>[] values) {
		return Arrays.stream(values).map(Enum::name).toList();
	}

	private static double percent(long part, long total) {
		if (total <= 0) {
			return 0.0;
		}
		return round2((part * 100.0) / total);
	}

	private static String normalizeBlank(String value) {
		return (value == null || value.isBlank()) ? null : value.trim();
	}

	private record ExpiryCutoffs(LocalDate freshCutoff, LocalDate standardCutoff) {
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
			LocalDateTime endExclusive) {
	}
}
