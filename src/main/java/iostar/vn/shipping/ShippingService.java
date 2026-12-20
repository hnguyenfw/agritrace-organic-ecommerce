package iostar.vn.shipping;

import iostar.vn.common.BusinessException;
import iostar.vn.inventory.Br175Evaluator;
import iostar.vn.settings.SystemSettingsService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ShippingService {

	public static final long FRESH_INNER_HCM_BASE_FEE_VND = 25_000L;

	private final ShippingGateway shippingGateway;
	private final SystemSettingsService systemSettingsService;
	private final Br175Evaluator br175Evaluator;
	private final Clock clock;

	public List<LocationOption> listProvinces() {
		return shippingGateway.listProvinces();
	}

	public List<LocationOption> listDistricts(int provinceId) {
		return shippingGateway.listDistricts(provinceId);
	}

	public List<LocationOption> listWards(int districtId) {
		return shippingGateway.listWards(districtId);
	}

	public boolean isFreshAllowedDistrict(int districtId) {
		return systemSettingsService.getAllowedFreshDistrictIds().contains(districtId);
	}

	public ShippingQuote quote(
			int districtId,
			String wardCode,
			int totalWeightGrams,
			long subtotalVnd,
			boolean containsFresh,
			DeliveryMode requestedMode
	) {
		if (requestedMode == null) {
			throw new BusinessException("INVALID_DELIVERY_MODE", HttpStatus.BAD_REQUEST,
					"Vui lòng chọn phương thức giao hàng");
		}
		if (totalWeightGrams < 0) {
			throw new BusinessException("INVALID_WEIGHT", HttpStatus.BAD_REQUEST,
					"Khối lượng đơn hàng không hợp lệ");
		}
		if (subtotalVnd < 0) {
			throw new BusinessException("INVALID_SUBTOTAL", HttpStatus.BAD_REQUEST,
					"Tạm tính đơn hàng không hợp lệ");
		}

		LocalDateTime nowUtc7 = LocalDateTime.now(clock);

		return switch (requestedMode) {
			case WAREHOUSE_PICKUP -> {
				String warehouseName = systemSettingsService.getString("D4_WAREHOUSE_NAME");
				LocalDateTime eta = br175Evaluator.calculateExpectedDelivery(
						DeliveryMode.WAREHOUSE_PICKUP, null, nowUtc7);
				yield new ShippingQuote(
						DeliveryMode.WAREHOUSE_PICKUP,
						0L,
						0L,
						false,
						null,
						eta,
						warehouseName,
						"Nhận trực tiếp tại kho trung tâm, miễn phí vận chuyển."
				);
			}
			case FRESH_SAME_DAY -> {
				if (!isFreshAllowedDistrict(districtId)) {
					throw new BusinessException(
							"FRESH_DELIVERY_OUT_OF_ZONE",
							HttpStatus.BAD_REQUEST,
							"Khu vực nhận hàng nằm ngoài vùng giao nhanh nội thành TP.HCM. Vui lòng chọn Nhận tại kho."
					);
				}
				long freeShipThreshold = systemSettingsService.getLong("D4_FRESH_FREE_SHIP_THRESHOLD_VND");
				boolean freeShipApplied = subtotalVnd >= freeShipThreshold;
				long finalFee = freeShipApplied ? 0L : FRESH_INNER_HCM_BASE_FEE_VND;
				LocalDateTime eta = br175Evaluator.calculateExpectedDelivery(
						DeliveryMode.FRESH_SAME_DAY, null, nowUtc7);
				yield new ShippingQuote(
						DeliveryMode.FRESH_SAME_DAY,
						finalFee,
						FRESH_INNER_HCM_BASE_FEE_VND,
						freeShipApplied,
						null,
						eta,
						"AgriTrace Fresh (Nội thành TP.HCM)",
						freeShipApplied
								? "Miễn phí giao nhanh nội thành cho đơn từ " + freeShipThreshold + "đ."
								: "Giao nhanh lạnh nội thành TP.HCM."
				);
			}
			case STANDARD_GHN -> {
				if (containsFresh) {
					throw new BusinessException(
							"FRESH_REQUIRES_FAST_OR_PICKUP",
							HttpStatus.BAD_REQUEST,
							"Đơn hàng có sản phẩm tươi sống (FRESH) không hỗ trợ giao tiêu chuẩn GHN. Vui lòng chọn Giao nhanh nội thành TP.HCM hoặc Nhận tại kho."
					);
				}
				ShippingGateway.GhnRateQuote ghnQuote = shippingGateway.quoteStandardGhn(
						districtId, wardCode, totalWeightGrams);
				LocalDateTime eta = br175Evaluator.calculateExpectedDelivery(
						DeliveryMode.STANDARD_GHN, ghnQuote.expectedDate(), nowUtc7);
				yield new ShippingQuote(
						DeliveryMode.STANDARD_GHN,
						ghnQuote.feeVnd(),
						ghnQuote.feeVnd(),
						false,
						ghnQuote.expectedDate(),
						eta,
						ghnQuote.serviceName(),
						"Giao tiêu chuẩn qua GHN."
				);
			}
		};
	}
}
