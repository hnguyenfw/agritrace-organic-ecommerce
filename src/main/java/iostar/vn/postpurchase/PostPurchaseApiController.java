package iostar.vn.postpurchase;

import iostar.vn.auth.CustomUserDetails;
import iostar.vn.common.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class PostPurchaseApiController {

	private final ReviewService reviewService;
	private final ComplaintService complaintService;

	// --- Public Product Reviews ---

	@GetMapping("/api/products/{productId}/reviews")
	public ApiResponse<PostPurchaseDtos.PublicReviewPageDto> listPublicProductReviews(
			@PathVariable Long productId,
			@RequestParam(defaultValue = "0") Integer page,
			@RequestParam(defaultValue = "10") Integer size
	) {
		return ApiResponse.ok(reviewService.listPublicProductReviews(productId, page, size));
	}

	// --- Customer Reviews ---

	@PostMapping("/api/reviews")
	@PreAuthorize("isAuthenticated()")
	public ApiResponse<PostPurchaseDtos.ReviewDto> createReview(
			@RequestBody PostPurchaseDtos.CreateReviewRequest request,
			@AuthenticationPrincipal CustomUserDetails user
	) {
		return ApiResponse.ok(reviewService.createReview(user.getId(), request));
	}

	@PutMapping("/api/reviews/{id}")
	@PreAuthorize("isAuthenticated()")
	public ApiResponse<PostPurchaseDtos.ReviewDto> editReview(
			@PathVariable Long id,
			@RequestBody PostPurchaseDtos.UpdateReviewRequest request,
			@AuthenticationPrincipal CustomUserDetails user
	) {
		return ApiResponse.ok(reviewService.editReview(user.getId(), id, request));
	}

	@DeleteMapping("/api/reviews/{id}")
	@PreAuthorize("isAuthenticated()")
	public ApiResponse<PostPurchaseDtos.ReviewDto> deleteReview(
			@PathVariable Long id,
			@AuthenticationPrincipal CustomUserDetails user
	) {
		return ApiResponse.ok(reviewService.deleteReview(user.getId(), id));
	}

	@GetMapping("/api/reviews/me")
	@PreAuthorize("isAuthenticated()")
	public ApiResponse<List<PostPurchaseDtos.ReviewDto>> listMyReviews(
			@AuthenticationPrincipal CustomUserDetails user
	) {
		return ApiResponse.ok(reviewService.listMyReviews(user.getId()));
	}

	// --- Customer Complaints ---

	@PostMapping(value = "/api/complaints", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@PreAuthorize("isAuthenticated()")
	public ApiResponse<PostPurchaseDtos.ComplaintDto> createComplaint(
			@RequestParam("orderItemId") Long orderItemId,
			@RequestParam("reason") String reason,
			@RequestParam("description") String description,
			@RequestParam(value = "images", required = false) List<MultipartFile> images,
			@AuthenticationPrincipal CustomUserDetails user
	) {
		return ApiResponse.ok(complaintService.createComplaint(
				user.getId(), orderItemId, reason, description, images));
	}

	@GetMapping("/api/complaints/me")
	@PreAuthorize("isAuthenticated()")
	public ApiResponse<PostPurchaseDtos.ComplaintPageDto> listMyComplaints(
			@RequestParam(defaultValue = "0") Integer page,
			@RequestParam(defaultValue = "10") Integer size,
			@AuthenticationPrincipal CustomUserDetails user
	) {
		return ApiResponse.ok(complaintService.listMyComplaints(user.getId(), page, size));
	}

	@GetMapping("/api/complaints/{id}")
	@PreAuthorize("isAuthenticated()")
	public ApiResponse<PostPurchaseDtos.ComplaintDto> getMyComplaint(
			@PathVariable Long id,
			@AuthenticationPrincipal CustomUserDetails user
	) {
		return ApiResponse.ok(complaintService.getMyComplaint(user.getId(), id));
	}
}
