package iostar.vn.postpurchase;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public final class PostPurchaseDtos {

	private PostPurchaseDtos() {
	}

	// --- Review Requests ---

	public record CreateReviewRequest(
			Long productId,
			Long orderItemId,
			Integer rating,
			String content
	) {
	}

	public record UpdateReviewRequest(
			Integer rating,
			String content
	) {
	}

	public record HideReviewRequest(
			String reason
	) {
	}

	// --- Review Responses ---

	public record PublicReviewDto(
			Long id,
			String customerName,
			String variantName,
			int rating,
			String content,
			LocalDateTime createdAt,
			LocalDateTime editedAt
	) {
	}

	public record ReviewDto(
			Long id,
			Long customerId,
			String customerName,
			Long productId,
			String productName,
			String productImageUrl,
			String variantName,
			Long orderItemId,
			String orderCode,
			int rating,
			String content,
			String status,
			int editCount,
			LocalDateTime editedAt,
			String hiddenReason,
			LocalDateTime hiddenAt,
			LocalDateTime createdAt,
			LocalDateTime updatedAt
	) {
	}

	public record PublicReviewPageDto(
			Long productId,
			double averageRating,
			long totalReviews,
			List<PublicReviewDto> items,
			int page,
			int size,
			int totalPages,
			boolean hasNext,
			boolean hasPrevious
	) {
	}

	public record ReviewPageDto(
			List<ReviewDto> items,
			int page,
			int size,
			long totalElements,
			int totalPages,
			boolean hasNext,
			boolean hasPrevious
	) {
	}

	// --- Complaint Requests ---

	public record UpdateComplaintStatusRequest(
			ComplaintStatus status,
			String adminNote
	) {
	}

	// --- Complaint Responses ---

	public record ComplaintBatchDto(
			Long allocationId,
			Long batchId,
			String batchCode,
			String qrToken,
			LocalDate expiryDate,
			int allocatedQty
	) {
	}

	public record ComplaintImageDto(
			Long id,
			String imageUrl,
			String publicId,
			int displayOrder,
			LocalDateTime createdAt
	) {
	}

	public record ComplaintDto(
			Long id,
			String complaintCode,
			Long orderId,
			String orderCode,
			Long orderItemId,
			String productName,
			String productImageUrl,
			String variantName,
			String deliveryGroup,
			Long customerId,
			String customerName,
			String reason,
			String description,
			String status,
			String adminNote,
			String handledByName,
			LocalDateTime resolvedAt,
			LocalDateTime createdAt,
			LocalDateTime updatedAt,
			List<ComplaintBatchDto> batches,
			List<ComplaintImageDto> images
	) {
	}

	public record ComplaintPageDto(
			List<ComplaintDto> items,
			int page,
			int size,
			long totalElements,
			int totalPages,
			boolean hasNext,
			boolean hasPrevious
	) {
	}
}
