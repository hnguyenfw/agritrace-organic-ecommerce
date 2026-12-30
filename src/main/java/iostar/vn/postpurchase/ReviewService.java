package iostar.vn.postpurchase;

import iostar.vn.auth.User;
import iostar.vn.auth.UserRepository;
import iostar.vn.catalog.Product;
import iostar.vn.common.AuditService;
import iostar.vn.common.AuditSeverity;
import iostar.vn.common.BusinessException;
import iostar.vn.order.Order;
import iostar.vn.order.OrderItem;
import iostar.vn.order.OrderItemRepository;
import iostar.vn.order.OrderStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ReviewService {

	private static final int MAX_PAGE_SIZE = 50;
	private static final int MAX_HIDDEN_REASON_LENGTH = 500;
	private static final List<ReviewStatus> CUSTOMER_VISIBLE_STATUSES = List.of(
			ReviewStatus.VISIBLE,
			ReviewStatus.HIDDEN
	);

	private final ProductReviewRepository reviewRepository;
	private final OrderItemRepository orderItemRepository;
	private final UserRepository userRepository;
	private final AuditService auditService;
	private final Clock clock;

	@Transactional(readOnly = true)
	public PostPurchaseDtos.PublicReviewPageDto listPublicProductReviews(Long productId, Integer page, Integer size) {
		PageRequest pageable = PageRequest.of(safePage(page), safeSize(size, 10));
		Page<ProductReview> reviewPage = reviewRepository.findByProductIdAndStatusOrderByCreatedAtDesc(
				productId, ReviewStatus.VISIBLE, pageable);

		Double avg = reviewRepository.findAverageRatingByProductIdAndStatus(productId, ReviewStatus.VISIBLE);
		double roundedAvg = avg == null ? 0.0 : Math.round(avg * 10.0) / 10.0;
		long totalVisible = reviewRepository.countByProductIdAndStatus(productId, ReviewStatus.VISIBLE);

		List<PostPurchaseDtos.PublicReviewDto> items = reviewPage.getContent().stream()
				.map(this::toPublicDto)
				.toList();

		return new PostPurchaseDtos.PublicReviewPageDto(
				productId,
				roundedAvg,
				totalVisible,
				items,
				reviewPage.getNumber(),
				reviewPage.getSize(),
				reviewPage.getTotalPages(),
				reviewPage.hasNext(),
				reviewPage.hasPrevious()
		);
	}

	@Transactional(readOnly = true)
	public List<PostPurchaseDtos.ReviewDto> listMyReviews(Long customerId) {
		return reviewRepository.findByCustomerIdAndStatusInOrderByCreatedAtDesc(customerId, CUSTOMER_VISIBLE_STATUSES)
				.stream()
				.map(this::toDto)
				.toList();
	}

	@Transactional
	public PostPurchaseDtos.ReviewDto createReview(Long customerId, PostPurchaseDtos.CreateReviewRequest req) {
		if (req == null || req.productId() == null || req.orderItemId() == null) {
			throw new BusinessException("INVALID_REVIEW_REQUEST", HttpStatus.BAD_REQUEST,
					"Thiếu thông tin sản phẩm hoặc dòng đơn hàng để đánh giá");
		}
		int rating = validateRating(req.rating());

		OrderItem orderItem = orderItemRepository.findByIdWithOrderAndProduct(req.orderItemId())
				.orElseThrow(() -> new BusinessException("ORDER_ITEM_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy dòng đơn hàng"));
		Order order = orderItem.getOrder();

		if (!order.getUser().getId().equals(customerId)) {
			throw new BusinessException("REVIEW_FORBIDDEN", HttpStatus.FORBIDDEN,
					"Bạn không có quyền đánh giá đơn hàng của người khác");
		}
		if (order.getOrderStatus() != OrderStatus.COMPLETED) {
			throw new BusinessException("ORDER_NOT_COMPLETED", HttpStatus.BAD_REQUEST,
					"Chỉ được đánh giá sản phẩm thuộc đơn hàng đã hoàn thành");
		}

		Product product = orderItem.getSku().getProduct();
		if (!product.getId().equals(req.productId())) {
			throw new BusinessException("REVIEW_PRODUCT_MISMATCH", HttpStatus.BAD_REQUEST,
					"Sản phẩm đánh giá không khớp với dòng đơn hàng đã mua");
		}

		if (reviewRepository.existsByCustomerIdAndProductId(customerId, product.getId())) {
			throw new BusinessException("REVIEW_ALREADY_EXISTS", HttpStatus.CONFLICT,
					"Bạn đã đánh giá sản phẩm này trước đó");
		}

		LocalDateTime now = LocalDateTime.now(clock);
		ProductReview review = ProductReview.builder()
				.customer(order.getUser())
				.product(product)
				.orderItem(orderItem)
				.rating(rating)
				.content(cleanOptionalText(req.content()))
				.status(ReviewStatus.VISIBLE)
				.editCount(0)
				.createdAt(now)
				.updatedAt(now)
				.build();

		return toDto(reviewRepository.save(review));
	}

	@Transactional
	public PostPurchaseDtos.ReviewDto editReview(
			Long customerId,
			Long reviewId,
			PostPurchaseDtos.UpdateReviewRequest req
	) {
		if (req == null) {
			throw new BusinessException("INVALID_REVIEW_REQUEST", HttpStatus.BAD_REQUEST,
					"Thiếu nội dung cập nhật đánh giá");
		}
		int rating = validateRating(req.rating());

		ProductReview review = findReviewOrThrow(reviewId);
		if (!review.getCustomer().getId().equals(customerId)) {
			throw new BusinessException("REVIEW_FORBIDDEN", HttpStatus.FORBIDDEN,
					"Bạn không có quyền chỉnh sửa đánh giá này");
		}
		if (review.getStatus() != ReviewStatus.VISIBLE) {
			throw new BusinessException("REVIEW_NOT_EDITABLE", HttpStatus.BAD_REQUEST,
					"Chỉ có thể chỉnh sửa đánh giá đang hiển thị");
		}
		if (review.getEditCount() >= 1) {
			throw new BusinessException("REVIEW_EDIT_LIMIT_EXCEEDED", HttpStatus.BAD_REQUEST,
					"Mỗi đánh giá chỉ được chỉnh sửa tối đa một lần");
		}

		LocalDateTime now = LocalDateTime.now(clock);
		review.setRating(rating);
		review.setContent(cleanOptionalText(req.content()));
		review.setEditCount(1);
		review.setEditedAt(now);
		review.setUpdatedAt(now);
		return toDto(reviewRepository.save(review));
	}

	@Transactional
	public PostPurchaseDtos.ReviewDto deleteReview(Long customerId, Long reviewId) {
		ProductReview review = findReviewOrThrow(reviewId);
		if (!review.getCustomer().getId().equals(customerId)) {
			throw new BusinessException("REVIEW_FORBIDDEN", HttpStatus.FORBIDDEN,
					"Bạn không có quyền xóa đánh giá này");
		}
		if (review.getStatus() == ReviewStatus.DELETED) {
			throw new BusinessException("REVIEW_ALREADY_DELETED", HttpStatus.BAD_REQUEST,
					"Đánh giá này đã bị xóa trước đó");
		}

		review.setStatus(ReviewStatus.DELETED);
		review.setUpdatedAt(LocalDateTime.now(clock));
		return toDto(reviewRepository.save(review));
	}

	@Transactional(readOnly = true)
	public PostPurchaseDtos.ReviewPageDto listAdminReviews(
			ReviewStatus status,
			Long productId,
			Integer page,
			Integer size
	) {
		PageRequest pageable = PageRequest.of(safePage(page), safeSize(size, 10));
		Page<ProductReview> reviewPage;
		if (productId != null && status != null) {
			reviewPage = reviewRepository.findByProductIdAndStatusOrderByCreatedAtDesc(productId, status, pageable);
		} else if (productId != null) {
			reviewPage = reviewRepository.findByProductIdOrderByCreatedAtDesc(productId, pageable);
		} else if (status != null) {
			reviewPage = reviewRepository.findByStatusOrderByCreatedAtDesc(status, pageable);
		} else {
			reviewPage = reviewRepository.findAllByOrderByCreatedAtDesc(pageable);
		}

		List<PostPurchaseDtos.ReviewDto> items = reviewPage.getContent().stream()
				.map(this::toDto)
				.toList();

		return new PostPurchaseDtos.ReviewPageDto(
				items,
				reviewPage.getNumber(),
				reviewPage.getSize(),
				reviewPage.getTotalElements(),
				reviewPage.getTotalPages(),
				reviewPage.hasNext(),
				reviewPage.hasPrevious()
		);
	}

	@Transactional
	public PostPurchaseDtos.ReviewDto hideReview(
			Long adminId,
			String adminEmail,
			Long reviewId,
			String reason
	) {
		String cleanReason = cleanOptionalText(reason);
		if (cleanReason == null) {
			throw new BusinessException("HIDDEN_REASON_REQUIRED", HttpStatus.BAD_REQUEST,
					"Vui lòng nhập lý do ẩn đánh giá");
		}
		if (cleanReason.length() > MAX_HIDDEN_REASON_LENGTH) {
			throw new BusinessException("HIDDEN_REASON_TOO_LONG", HttpStatus.BAD_REQUEST,
					"Lý do ẩn đánh giá không được vượt quá 500 ký tự");
		}

		ProductReview review = findReviewOrThrow(reviewId);
		if (review.getStatus() != ReviewStatus.VISIBLE) {
			throw new BusinessException("REVIEW_STATUS_INVALID", HttpStatus.BAD_REQUEST,
					"Chỉ có thể ẩn đánh giá đang ở trạng thái VISIBLE");
		}

		User admin = userRepository.getReferenceById(adminId);
		LocalDateTime now = LocalDateTime.now(clock);
		review.setStatus(ReviewStatus.HIDDEN);
		review.setHiddenReason(cleanReason);
		review.setHiddenBy(admin);
		review.setHiddenAt(now);
		review.setUpdatedAt(now);

		ProductReview saved = reviewRepository.save(review);
		auditService.record(
				adminId,
				adminEmail,
				"POST_PURCHASE",
				"REVIEW_HIDE",
				"review:" + saved.getId(),
				AuditSeverity.INFO,
				"reason=" + cleanReason
		);
		return toDto(saved);
	}

	@Transactional
	public PostPurchaseDtos.ReviewDto restoreReview(Long adminId, String adminEmail, Long reviewId) {
		ProductReview review = findReviewOrThrow(reviewId);
		if (review.getStatus() == ReviewStatus.DELETED) {
			throw new BusinessException("CANNOT_RESTORE_DELETED_REVIEW", HttpStatus.BAD_REQUEST,
					"Không được phép khôi phục đánh giá đã bị khách hàng xóa");
		}
		if (review.getStatus() != ReviewStatus.HIDDEN) {
			throw new BusinessException("REVIEW_STATUS_INVALID", HttpStatus.BAD_REQUEST,
					"Chỉ có thể khôi phục đánh giá đang ở trạng thái HIDDEN");
		}

		review.setStatus(ReviewStatus.VISIBLE);
		review.setHiddenReason(null);
		review.setHiddenBy(null);
		review.setHiddenAt(null);
		review.setUpdatedAt(LocalDateTime.now(clock));

		ProductReview saved = reviewRepository.save(review);
		auditService.record(
				adminId,
				adminEmail,
				"POST_PURCHASE",
				"REVIEW_RESTORE",
				"review:" + saved.getId(),
				AuditSeverity.INFO,
				"restored=VISIBLE"
		);
		return toDto(saved);
	}

	private ProductReview findReviewOrThrow(Long reviewId) {
		return reviewRepository.findById(reviewId)
				.orElseThrow(() -> new BusinessException("REVIEW_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy đánh giá"));
	}

	private int validateRating(Integer rating) {
		if (rating == null || rating < 1 || rating > 5) {
			throw new BusinessException("INVALID_RATING", HttpStatus.BAD_REQUEST,
					"Số sao đánh giá phải từ 1 đến 5");
		}
		return rating;
	}

	private String cleanOptionalText(String value) {
		if (value == null) {
			return null;
		}
		String trimmed = value.trim();
		return trimmed.isEmpty() ? null : trimmed;
	}

	private int safePage(Integer page) {
		return (page == null || page < 0) ? 0 : page;
	}

	private int safeSize(Integer size, int defaultSize) {
		if (size == null || size <= 0) {
			return defaultSize;
		}
		return Math.min(size, MAX_PAGE_SIZE);
	}

	private PostPurchaseDtos.PublicReviewDto toPublicDto(ProductReview r) {
		return new PostPurchaseDtos.PublicReviewDto(
				r.getId(),
				shortenCustomerName(r.getCustomer().getFullName()),
				r.getOrderItem().getVariantNameSnapshot(),
				r.getRating(),
				r.getContent(),
				r.getCreatedAt(),
				r.getEditedAt()
		);
	}

	private String shortenCustomerName(String fullName) {
		String clean = cleanOptionalText(fullName);
		if (clean == null) {
			return "Khách hàng";
		}
		String[] parts = clean.split("\\s+");
		if (parts.length == 1) {
			return parts[0];
		}
		StringBuilder sb = new StringBuilder(parts[0]);
		for (int i = 1; i < parts.length; i++) {
			sb.append(' ').append(parts[i].charAt(0)).append('.');
		}
		return sb.toString();
	}

	private PostPurchaseDtos.ReviewDto toDto(ProductReview r) {
		return new PostPurchaseDtos.ReviewDto(
				r.getId(),
				r.getCustomer().getId(),
				r.getCustomer().getFullName(),
				r.getProduct().getId(),
				r.getProduct().getName(),
				r.getProduct().getPrimaryImageUrl(),
				r.getOrderItem().getVariantNameSnapshot(),
				r.getOrderItem().getId(),
				r.getOrderItem().getOrder().getOrderCode(),
				r.getRating(),
				r.getContent(),
				r.getStatus().name(),
				r.getEditCount(),
				r.getEditedAt(),
				r.getHiddenReason(),
				r.getHiddenAt(),
				r.getCreatedAt(),
				r.getUpdatedAt()
		);
	}
}
