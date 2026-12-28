package iostar.vn.postpurchase;

import iostar.vn.auth.CustomUserDetails;
import iostar.vn.common.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminPostPurchaseApiController {

	private final ReviewService reviewService;
	private final ComplaintService complaintService;

	// --- Admin Reviews Moderation ---

	@GetMapping("/reviews")
	public ApiResponse<PostPurchaseDtos.ReviewPageDto> listAdminReviews(
			@RequestParam(required = false) ReviewStatus status,
			@RequestParam(required = false) Long productId,
			@RequestParam(defaultValue = "0") Integer page,
			@RequestParam(defaultValue = "10") Integer size
	) {
		return ApiResponse.ok(reviewService.listAdminReviews(status, productId, page, size));
	}

	@PostMapping("/reviews/{id}/hide")
	public ApiResponse<PostPurchaseDtos.ReviewDto> hideReview(
			@PathVariable Long id,
			@RequestBody(required = false) PostPurchaseDtos.HideReviewRequest request,
			@AuthenticationPrincipal CustomUserDetails admin
	) {
		String reason = request != null ? request.reason() : null;
		return ApiResponse.ok(reviewService.hideReview(admin.getId(), admin.getEmail(), id, reason));
	}

	@PostMapping("/reviews/{id}/restore")
	public ApiResponse<PostPurchaseDtos.ReviewDto> restoreReview(
			@PathVariable Long id,
			@AuthenticationPrincipal CustomUserDetails admin
	) {
		return ApiResponse.ok(reviewService.restoreReview(admin.getId(), admin.getEmail(), id));
	}

	// --- Admin Complaints Processing ---

	@GetMapping("/complaints")
	public ApiResponse<PostPurchaseDtos.ComplaintPageDto> listAdminComplaints(
			@RequestParam(required = false) ComplaintStatus status,
			@RequestParam(defaultValue = "0") Integer page,
			@RequestParam(defaultValue = "10") Integer size
	) {
		return ApiResponse.ok(complaintService.listAdminComplaints(status, page, size));
	}

	@GetMapping("/complaints/{id}")
	public ApiResponse<PostPurchaseDtos.ComplaintDto> getAdminComplaint(@PathVariable Long id) {
		return ApiResponse.ok(complaintService.getAdminComplaint(id));
	}

	@PatchMapping("/complaints/{id}/status")
	public ApiResponse<PostPurchaseDtos.ComplaintDto> updateComplaintStatus(
			@PathVariable Long id,
			@RequestBody PostPurchaseDtos.UpdateComplaintStatusRequest request,
			@AuthenticationPrincipal CustomUserDetails admin
	) {
		ComplaintStatus targetStatus = request != null ? request.status() : null;
		String adminNote = request != null ? request.adminNote() : null;
		return ApiResponse.ok(complaintService.updateComplaintStatus(
				admin.getId(), admin.getEmail(), id, targetStatus, adminNote));
	}
}
