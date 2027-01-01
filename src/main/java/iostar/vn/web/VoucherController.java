package iostar.vn.web;

import iostar.vn.auth.CustomUserDetails;
import iostar.vn.common.ApiResponse;
import iostar.vn.voucher.VoucherService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/vouchers")
@RequiredArgsConstructor
public class VoucherController {

	private final VoucherService voucherService;

	public record PreviewRequest(
			String code,
			long subtotalVnd
	) {
	}

	@GetMapping("/available")
	public ResponseEntity<ApiResponse<List<VoucherService.AvailableVoucherItem>>> available() {
		return ResponseEntity.ok(ApiResponse.ok(voucherService.listAvailableForStorefront()));
	}

	@PostMapping("/preview")
	public ResponseEntity<ApiResponse<VoucherService.VoucherPreview>> preview(
			@AuthenticationPrincipal CustomUserDetails principal,
			@RequestBody PreviewRequest req
	) {
		Long userId = principal != null ? principal.getId() : null;
		String code = req != null ? req.code() : "";
		long subtotal = req != null ? req.subtotalVnd() : 0L;
		return ResponseEntity.ok(ApiResponse.ok(voucherService.preview(userId, code, subtotal)));
	}
}
