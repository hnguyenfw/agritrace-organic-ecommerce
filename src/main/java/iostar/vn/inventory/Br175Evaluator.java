package iostar.vn.inventory;

import iostar.vn.catalog.DeliveryGroup;
import iostar.vn.common.BusinessException;
import iostar.vn.settings.SystemSettingsService;
import iostar.vn.shipping.DeliveryMode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

@Component
@RequiredArgsConstructor
public class Br175Evaluator {

	private static final LocalTime NEXT_DAY_DELIVERY_TIME = LocalTime.of(10, 0, 0);
	private static final LocalTime STANDARD_GHN_DELIVERY_TIME = LocalTime.of(23, 59, 0);

	private final SystemSettingsService systemSettingsService;

	public LocalDateTime calculateExpectedDelivery(
			DeliveryMode mode,
			LocalDate ghnExpectedDate,
			LocalDateTime nowUtc7
	) {
		if (mode == null) {
			throw new BusinessException("INVALID_DELIVERY_MODE", HttpStatus.BAD_REQUEST,
					"Vui lòng chọn phương thức giao hàng");
		}
		if (nowUtc7 == null) {
			throw new BusinessException("INVALID_TIME", HttpStatus.BAD_REQUEST,
					"Thời điểm tính toán dự kiến giao hàng không hợp lệ");
		}

		return switch (mode) {
			case WAREHOUSE_PICKUP -> nowUtc7;
			case FRESH_SAME_DAY -> {
				int cutoffHour = systemSettingsService.getInt("D4_FRESH_CUTOFF_HOUR");
				int leadMinutes = systemSettingsService.getInt("D6_FRESH_LEAD_MINUTES");
				if (nowUtc7.toLocalTime().isAfter(LocalTime.of(cutoffHour, 0))) {
					yield nowUtc7.toLocalDate().plusDays(1).atTime(NEXT_DAY_DELIVERY_TIME);
				}
				yield nowUtc7.plusMinutes(leadMinutes);
			}
			case STANDARD_GHN -> {
				if (ghnExpectedDate == null) {
					throw new BusinessException("MISSING_GHN_ETA", HttpStatus.BAD_REQUEST,
							"Thiếu ngày giao dự kiến từ GHN");
				}
				yield ghnExpectedDate.atTime(STANDARD_GHN_DELIVERY_TIME);
			}
		};
	}

	public boolean isBatchEligible(
			LocalDate batchExpiryDate,
			DeliveryGroup lineGroup,
			LocalDateTime expectedDeliveryUtc7
	) {
		if (batchExpiryDate == null || lineGroup == null || expectedDeliveryUtc7 == null) {
			return false;
		}
		int bufferMinutes = lineGroup == DeliveryGroup.FRESH
				? systemSettingsService.getInt("D6_FRESH_BUFFER_MINUTES")
				: systemSettingsService.getInt("D6_STANDARD_BUFFER_MINUTES");

		LocalTime expiryTime = LocalTime.parse(systemSettingsService.getString("D3_EXPIRY_TIME"));
		LocalDateTime expiryDeadline = batchExpiryDate.atTime(expiryTime);
		LocalDateTime safeArrivalLimit = expectedDeliveryUtc7.plusMinutes(bufferMinutes);

		// Strict "<" inequality per BR-175
		return safeArrivalLimit.isBefore(expiryDeadline);
	}
}
