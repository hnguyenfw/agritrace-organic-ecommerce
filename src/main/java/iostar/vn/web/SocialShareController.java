package iostar.vn.web;

import iostar.vn.auth.CustomUserDetails;
import iostar.vn.common.ApiResponse;
import iostar.vn.loyalty.SocialShareService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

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
}
