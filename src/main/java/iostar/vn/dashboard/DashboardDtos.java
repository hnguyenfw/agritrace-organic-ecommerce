package iostar.vn.dashboard;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public final class DashboardDtos {

	public static final String INSUFFICIENT_DATA_LABEL = "Không đủ dữ liệu";

	private DashboardDtos() {
	}

	public record SummaryDto(
			long kpi001NetRevenueVnd,
			long kpi002TotalOrders,
			long kpi002CompletedOrders,
			double kpi002CancelRatePercent,
			Long kpi003AovVnd,
			String kpi003Label,
			long kpi004FreeQty,
			long kpi004OnHandQty,
			long kpi004NearExpiryBatches,
			long kpi004ExpiredUndisposedBatches,
			double kpi005FlashSaleSellThroughPercent,
			double kpi005FlashSaleSoldKg,
			long kpi006LossQty,
			double kpi006LossKg,
			double kpi006LossRatePercent
	) {
	}

	public record ChartsDto(
			List<String> labels,
			List<Long> netRevenueSeries,
			List<Long> orderCountSeries,
			Map<String, Long> batchStatusCounts
	) {
	}

	public record AlertsDto(
			List<BatchAlertItem> nearExpiryWithoutFlashSale,
			List<BatchAlertItem> expiredUndisposed,
			List<PaymentAlertItem> vnpayNeedsReconciliation,
			List<PaymentAlertItem> refundPending,
			long nearExpiryWithoutFlashSaleTotal,
			long expiredUndisposedTotal,
			long vnpayNeedsReconciliationTotal,
			long refundPendingTotal
	) {
		public AlertsDto(
				List<BatchAlertItem> nearExpiryWithoutFlashSale,
				List<BatchAlertItem> expiredUndisposed,
				List<PaymentAlertItem> vnpayNeedsReconciliation,
				List<PaymentAlertItem> refundPending
		) {
			this(
					nearExpiryWithoutFlashSale,
					expiredUndisposed,
					vnpayNeedsReconciliation,
					refundPending,
					nearExpiryWithoutFlashSale == null ? 0 : nearExpiryWithoutFlashSale.size(),
					expiredUndisposed == null ? 0 : expiredUndisposed.size(),
					vnpayNeedsReconciliation == null ? 0 : vnpayNeedsReconciliation.size(),
					refundPending == null ? 0 : refundPending.size()
			);
		}
	}

	public record BatchAlertItem(
			Long batchId,
			String batchCode,
			String productName,
			String skuCode,
			String variantName,
			LocalDate expiryDate,
			long daysRemaining,
			int onHandQty,
			int reservedQty,
			int freeQty,
			String status
	) {
	}

	public record PaymentAlertItem(
			Long transactionId,
			String txnRef,
			Long orderId,
			String orderCode,
			long amountVnd,
			String status,
			int querydrAttempts,
			String note,
			LocalDateTime updatedAt
	) {
	}

	// --- BI-01 Extended DTOs (Filters, Lifecycle, Geography, Funnel, Blog, Monitoring) ---

	public record FilterOptionsDto(
			List<CategoryFilterOption> categories,
			List<FarmFilterOption> farms,
			List<String> provinces,
			List<String> deliveryGroups,
			List<String> paymentMethods,
			List<String> deliveryModes,
			List<String> orderStatuses,
			List<String> batchStatuses,
			List<String> auditModules,
			List<String> auditSeverities
	) {
	}

	public record CategoryFilterOption(
			Long id,
			String name
	) {
	}

	public record FarmFilterOption(
			Long id,
			String code,
			String name,
			String province
	) {
	}

	public record LifecycleDto(
			List<OrderStatusLifecycleItem> orderLifecycle,
			List<DimensionBreakdownItem> paymentMethodBreakdown,
			List<DimensionBreakdownItem> deliveryModeBreakdown,
			Double averageFulfillmentHours,
			List<BatchLifecycleItem> batchLifecycle,
			Map<String, Long> expiryAgingBuckets
	) {
	}

	public record OrderStatusLifecycleItem(
			String status,
			long orderCount,
			long netRevenueVnd
	) {
	}

	public record DimensionBreakdownItem(
			String key,
			long totalOrders,
			long completedOrders,
			double completionRatePercent,
			long netRevenueVnd
	) {
	}

	public record BatchLifecycleItem(
			String status,
			long batchCount,
			long onHandQty,
			long freeQty
	) {
	}

	public record GeographyDto(
			List<ProvinceDemandItem> demandByProvince,
			List<ProvinceSupplyItem> supplyByFarmProvince
	) {
	}

	public record ProvinceDemandItem(
			String provinceName,
			long totalOrders,
			long completedOrders,
			long cancelledOrders,
			long netRevenueVnd,
			double revenueSharePercent
	) {
	}

	public record ProvinceSupplyItem(
			String province,
			long farmCount,
			long activeBatchCount,
			long onHandQty,
			long freeQty,
			long nearExpiryBatches,
			long expiredUndisposedBatches
	) {
	}

	public record FunnelDto(
			boolean behavioralDataAvailable,
			String dataSource,
			List<FunnelStageItem> stages,
			List<DimensionBreakdownItem> paymentMethodConversion,
			List<SaleTypeBreakdownItem> saleTypeBreakdown
	) {
	}

	public record FunnelStageItem(
			String stage,
			String label,
			long count,
			double conversionFromPreviousPercent,
			double conversionFromTopPercent
	) {
	}

	public record MarketingAnalyticsDto(
			String dataScope,
			String utmSourceFilter,
			long totalSessions,
			long totalEvents,
			long completedOrders,
			long netRevenueVnd,
			double overallConversionRatePercent,
			List<FunnelStageItem> funnelStages,
			List<TrafficSourceItem> trafficSources,
			List<String> availableSources
	) {
	}

	public record TrafficSourceItem(
			String utmSource,
			long sessions,
			long purchaseSessions,
			long completedOrders,
			double conversionRatePercent,
			long netRevenueVnd
	) {
	}

	public record SaleTypeBreakdownItem(
			String saleType,
			long soldQty,
			long netRevenueVnd,
			double revenueSharePercent
	) {
	}

	public record BlogAnalyticsDto(
			boolean moduleAvailable,
			String note,
			long totalPosts,
			long publishedPosts,
			long totalViews,
			long attributedOrders,
			long attributedRevenueVnd,
			List<BlogTopPostItem> topPosts
	) {
	}

	public record BlogTopPostItem(
			Long postId,
			String title,
			String slug,
			long views,
			long attributedOrders,
			long attributedRevenueVnd
	) {
	}

	public record MonitoringDto(
			boolean extendedSecurityAuditReady,
			long totalAuditEvents,
			long criticalCount,
			long warnCount,
			long infoCount,
			Map<String, Long> eventsByModule,
			Map<String, Long> eventsBySeverity,
			long reconciliationQueueCount,
			long refundPendingCount,
			long recalledBatchCount,
			List<AuditLogItem> recentLogs
	) {
	}

	public record AuditLogItem(
			Long id,
			String module,
			String action,
			String severity,
			String actorEmail,
			String targetRef,
			String details,
			LocalDateTime createdAt
	) {
	}
}
