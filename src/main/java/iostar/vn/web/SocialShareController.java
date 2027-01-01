package iostar.vn.web;

import iostar.vn.auth.CustomUserDetails;
import iostar.vn.common.ApiResponse;
import iostar.vn.loyalty.SocialShareService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/social-share")
@RequiredArgsConstructor
public class SocialShareController {

	private final SocialShareService socialShareService;

	public record ShareRequest(
			String platform,
			String targetType,
			String targetSlug
	) {
	}

	public record ReferralVisitRequest(
			Long refUserId,
			String targetType,
			String targetSlug
	) {
	}

	@GetMapping("/my-ref")
	public ResponseEntity<ApiResponse<Map<String, Object>>> myRef(
			@AuthenticationPrincipal CustomUserDetails principal
	) {
		Map<String, Object> data = new LinkedHashMap<>();
		if (principal != null) {
			data.put("loggedIn", true);
			data.put("refCode", principal.getId());
		} else {
			data.put("loggedIn", false);
			data.put("refCode", null);
		}
		return ResponseEntity.ok(ApiResponse.ok(data));
	}

	@PostMapping("/reward")
	public ResponseEntity<ApiResponse<SocialShareService.ShareRewardResult>> reward(
			@AuthenticationPrincipal CustomUserDetails principal,
			@RequestBody ShareRequest req
	) {
		Long userId = principal != null ? principal.getId() : null;
		SocialShareService.ShareRewardResult result = socialShareService.recordShare(
				userId,
				req != null ? req.platform() : null,
				req != null ? req.targetType() : null,
				req != null ? req.targetSlug() : null
		);
		return ResponseEntity.ok(ApiResponse.ok(result.message(), result));
	}

	@PostMapping("/referral-visit")
	public ResponseEntity<ApiResponse<SocialShareService.ShareRewardResult>> referralVisit(
			@AuthenticationPrincipal CustomUserDetails principal,
			@RequestBody ReferralVisitRequest req,
			HttpServletRequest request
	) {
		Long visitorUserId = principal != null ? principal.getId() : null;
		String visitorKey;
		if (visitorUserId != null) {
			visitorKey = "USER:" + visitorUserId;
		} else {
			String sessionId = request.getSession(true).getId();
			String ip = request.getRemoteAddr() != null ? request.getRemoteAddr() : "unknown";
			visitorKey = "ANON:" + sessionId + ":" + ip;
		}
		SocialShareService.ShareRewardResult result = socialShareService.recordReferralVisit(
				req != null ? req.refUserId() : null,
				visitorUserId,
				visitorKey,
				req != null ? req.targetType() : null,
				req != null ? req.targetSlug() : null
		);
		return ResponseEntity.ok(ApiResponse.ok(result.message(), result));
	}
}
