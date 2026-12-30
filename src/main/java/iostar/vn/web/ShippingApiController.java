package iostar.vn.web;

import iostar.vn.common.ApiResponse;
import iostar.vn.common.BusinessException;
import iostar.vn.shipping.DeliveryMode;
import iostar.vn.shipping.GoogleMapsDistanceService;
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
	private final GoogleMapsDistanceService googleMapsDistanceService;

	public record QuoteRequest(
			int districtId,
			String wardCode,
			int totalWeightGrams,
			long subtotalVnd,
			boolean containsFresh,
			DeliveryMode deliveryMode
	) {
	}

	public record DistanceRequest(
			Integer provinceId,
			String provinceName,
			Integer districtId,
			String districtName,
			String wardName,
			String addressLine,
			Double destLat,
			Double destLng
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

	@PostMapping("/distance")
	public ResponseEntity<ApiResponse<GoogleMapsDistanceService.DistanceQuote>> distance(
			@RequestBody(required = false) DistanceRequest req
	) {
		DistanceRequest safeReq = req != null ? req : new DistanceRequest(null, null, null, null, null, null, null, null);
		GoogleMapsDistanceService.DistanceQuote quote = googleMapsDistanceService.estimate(
				safeReq.provinceId(),
				safeReq.provinceName(),
				safeReq.districtId(),
				safeReq.districtName(),
				safeReq.wardName(),
				safeReq.addressLine(),
				safeReq.destLat(),
				safeReq.destLng()
		);
		return ResponseEntity.ok(ApiResponse.ok(quote));
	}

	@GetMapping("/geocode/search")
	public ResponseEntity<ApiResponse<List<GoogleMapsDistanceService.AddressSuggestion>>> searchAddress(
			@RequestParam String q
	) {
		return ResponseEntity.ok(ApiResponse.ok(googleMapsDistanceService.searchAddress(q)));
	}

	@GetMapping("/geocode/reverse")
	public ResponseEntity<ApiResponse<GoogleMapsDistanceService.AddressSuggestion>> reverseGeocode(
			@RequestParam double lat,
			@RequestParam double lng
	) {
		return ResponseEntity.ok(ApiResponse.ok(googleMapsDistanceService.reverseGeocode(lat, lng)));
	}
}
