package iostar.vn.web;

import iostar.vn.common.ApiResponse;
import iostar.vn.common.BusinessException;
import iostar.vn.shipping.DeliveryMode;
import iostar.vn.shipping.LocationOption;
import iostar.vn.shipping.ShippingQuote;
import iostar.vn.shipping.ShippingService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/shipping")
@RequiredArgsConstructor
public class ShippingApiController {

	private final ShippingService shippingService;

	public record QuoteRequest(
			int districtId,
			String wardCode,
			int totalWeightGrams,
			long subtotalVnd,
			boolean containsFresh,
			DeliveryMode deliveryMode
	) {
	}

	@GetMapping("/provinces")
	public ResponseEntity<ApiResponse<List<LocationOption>>> provinces() {
		return ResponseEntity.ok(ApiResponse.ok(shippingService.listProvinces()));
	}

	@GetMapping("/districts")
	public ResponseEntity<ApiResponse<List<LocationOption>>> districts(@RequestParam int provinceId) {
		return ResponseEntity.ok(ApiResponse.ok(shippingService.listDistricts(provinceId)));
	}

	@GetMapping("/wards")
	public ResponseEntity<ApiResponse<List<LocationOption>>> wards(@RequestParam int districtId) {
		return ResponseEntity.ok(ApiResponse.ok(shippingService.listWards(districtId)));
	}

	@PostMapping("/quote")
	public ResponseEntity<ApiResponse<ShippingQuote>> quote(@RequestBody QuoteRequest req) {
		if (req == null) {
			throw new BusinessException("INVALID_REQUEST", HttpStatus.BAD_REQUEST, "Dữ liệu tính phí không hợp lệ");
		}
		ShippingQuote result = shippingService.quote(
				req.districtId(),
				req.wardCode(),
				req.totalWeightGrams(),
				req.subtotalVnd(),
				req.containsFresh(),
				req.deliveryMode()
		);
		return ResponseEntity.ok(ApiResponse.ok(result));
	}
}
