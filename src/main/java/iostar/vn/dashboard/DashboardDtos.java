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
			List<PaymentAlertItem> refundPending
	) {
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
}
