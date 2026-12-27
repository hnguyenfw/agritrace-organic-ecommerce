package iostar.vn.web;

import iostar.vn.common.ApiResponse;
import iostar.vn.common.BusinessException;
import iostar.vn.inventory.InventoryService;
import iostar.vn.inventory.PublicTracePassport;
import iostar.vn.inventory.QrCodeService;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Controller
@RequiredArgsConstructor
public class PublicTraceController {

	private final InventoryService inventoryService;
	private final QrCodeService qrCodeService;

	@GetMapping("/truy-xuat")
	public String traceSearch(@RequestParam(required = false) String code, Model model) {
		if (code != null && !code.isBlank()) {
			return "redirect:/truy-xuat/" + UriUtils.encodePathSegment(code.trim(), StandardCharsets.UTF_8);
		}
		model.addAttribute("notFoundCode", null);
		return "storefront/trace-search";
	}

	@GetMapping("/truy-xuat/{qrToken}")
	public String tracePassport(
			@PathVariable String qrToken,
			Model model,
			HttpServletResponse response
	) {
		try {
			// Task 3 deferred note: ALWAYS keep /truy-xuat/{qrToken} accessible (200) even when product is INACTIVE
			PublicTracePassport passport = inventoryService.getPublicPassport(qrToken);
			model.addAttribute("passport", passport);
			model.addAttribute("traceUrl", qrCodeService.buildTraceUrl(passport.qrToken()));
			return "storefront/trace-passport";
		} catch (BusinessException ex) {
			response.setStatus(HttpStatus.NOT_FOUND.value());
			model.addAttribute("notFoundCode", qrToken);
			return "storefront/trace-search";
		}
	}

	@GetMapping(value = "/qr/{qrToken}.png", produces = MediaType.IMAGE_PNG_VALUE)
	public ResponseEntity<byte[]> qrPng(
			@PathVariable String qrToken,
			@RequestParam(defaultValue = "280") int size
	) {
		int clamped = Math.max(64, Math.min(1024, size));
		byte[] png = qrCodeService.generateQrPng(qrToken, clamped);
		return ResponseEntity.ok()
				.contentType(MediaType.IMAGE_PNG)
				.cacheControl(CacheControl.maxAge(1, TimeUnit.DAYS).cachePublic())
				.body(png);
	}

	@PostMapping(value = "/api/trace/decode-qr", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@ResponseBody
	public ResponseEntity<ApiResponse<Map<String, String>>> decodeQrImage(
			@RequestParam("file") MultipartFile file
	) {
		try {
			String qrToken = qrCodeService.decodeQrToken(file);
			String encodedToken = UriUtils.encodePathSegment(qrToken, StandardCharsets.UTF_8);
			String redirectUrl = "/truy-xuat/" + encodedToken;
			return ResponseEntity.ok(ApiResponse.ok(Map.of(
					"qrToken", qrToken,
					"redirectUrl", redirectUrl
			)));
		} catch (BusinessException ex) {
			return ResponseEntity.status(ex.getStatus())
					.body(ApiResponse.error(ex.getCode(), ex.getMessage()));
		}
	}
}
