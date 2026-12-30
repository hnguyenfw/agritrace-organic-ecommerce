package iostar.vn.postpurchase;

import iostar.vn.auth.User;
import iostar.vn.auth.UserRepository;
import iostar.vn.catalog.DeliveryGroup;
import iostar.vn.catalog.StorageGateway;
import iostar.vn.common.AuditService;
import iostar.vn.common.AuditSeverity;
import iostar.vn.common.BusinessException;
import iostar.vn.order.AllocationStatus;
import iostar.vn.order.Order;
import iostar.vn.order.OrderBatchAllocation;
import iostar.vn.order.OrderBatchAllocationRepository;
import iostar.vn.order.OrderItem;
import iostar.vn.order.OrderItemRepository;
import iostar.vn.order.OrderStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ComplaintService {

	private static final int MAX_COMPLAINT_IMAGES = 3;
	private static final int MAX_REASON_LENGTH = 160;
	private static final int MAX_PAGE_SIZE = 50;
	private static final long FRESH_WINDOW_HOURS = 48L;
	private static final long STANDARD_WINDOW_DAYS = 7L;
	private static final List<ComplaintStatus> ACTIVE_STATUSES = List.of(
			ComplaintStatus.OPEN,
			ComplaintStatus.IN_REVIEW
	);

	private final OrderComplaintRepository complaintRepository;
	private final ComplaintBatchRepository complaintBatchRepository;
	private final ComplaintImageRepository complaintImageRepository;
	private final OrderItemRepository orderItemRepository;
	private final OrderBatchAllocationRepository allocationRepository;
	private final UserRepository userRepository;
	private final StorageGateway storageGateway;
	private final AuditService auditService;
	private final Clock clock;

	@Transactional
	public PostPurchaseDtos.ComplaintDto createComplaint(
			Long customerId,
			Long orderItemId,
			String reason,
			String description,
			List<MultipartFile> rawImages
	) {
		if (orderItemId == null) {
			throw new BusinessException("INVALID_COMPLAINT_REQUEST", HttpStatus.BAD_REQUEST,
					"Vui lòng chọn dòng sản phẩm cần khiếu nại");
		}
		String cleanReason = cleanText(reason);
		String cleanDescription = cleanText(description);
		if (cleanReason == null) {
			throw new BusinessException("COMPLAINT_REASON_REQUIRED", HttpStatus.BAD_REQUEST,
					"Vui lòng nhập lý do khiếu nại");
		}
		if (cleanReason.length() > MAX_REASON_LENGTH) {
			throw new BusinessException("COMPLAINT_REASON_TOO_LONG", HttpStatus.BAD_REQUEST,
					"Lý do khiếu nại không được vượt quá 160 ký tự");
		}
		if (cleanDescription == null) {
			throw new BusinessException("COMPLAINT_DESCRIPTION_REQUIRED", HttpStatus.BAD_REQUEST,
					"Vui lòng nhập mô tả chi tiết khiếu nại");
		}

		OrderItem orderItem = orderItemRepository.findByIdWithOrderAndProduct(orderItemId)
				.orElseThrow(() -> new BusinessException("ORDER_ITEM_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy dòng đơn hàng"));
		Order order = orderItem.getOrder();

		if (!order.getUser().getId().equals(customerId)) {
			throw new BusinessException("COMPLAINT_FORBIDDEN", HttpStatus.FORBIDDEN,
					"Bạn không có quyền khiếu nại đơn hàng của người khác");
		}
		if (order.getOrderStatus() != OrderStatus.COMPLETED || order.getCompletedAt() == null) {
			throw new BusinessException("ORDER_NOT_COMPLETED", HttpStatus.BAD_REQUEST,
					"Chỉ được gửi khiếu nại cho đơn hàng đã hoàn thành");
		}

		if (complaintRepository.existsByOrderItemIdAndStatusIn(orderItemId, ACTIVE_STATUSES)) {
			throw new BusinessException("ACTIVE_COMPLAINT_EXISTS", HttpStatus.CONFLICT,
					"Dòng sản phẩm này đang có một khiếu nại chưa kết thúc");
		}

		LocalDateTime now = LocalDateTime.now(clock);
		validateComplaintWindow(orderItem.getDeliveryGroupSnapshot(), order.getCompletedAt(), now);

		List<MultipartFile> images = filterNonEmptyFiles(rawImages);
		if (images.size() > MAX_COMPLAINT_IMAGES) {
			throw new BusinessException("TOO_MANY_COMPLAINT_IMAGES", HttpStatus.BAD_REQUEST,
					"Mỗi khiếu nại chỉ được đính kèm tối đa 3 hình ảnh");
		}

		List<OrderBatchAllocation> issuedAllocations = allocationRepository
				.findByOrderItemIdOrderByIdAsc(orderItemId).stream()
				.filter(a -> a.getStatus() == AllocationStatus.ISSUED)
				.toList();
		if (issuedAllocations.isEmpty()) {
			throw new BusinessException("NO_ISSUED_BATCH_FOR_ITEM", HttpStatus.BAD_REQUEST,
					"Không tìm thấy lô hàng đã xuất (ISSUED) cho dòng sản phẩm này");
		}

		List<StorageGateway.StoredAsset> uploadedAssets = new ArrayList<>();
		for (MultipartFile img : images) {
			uploadedAssets.add(storageGateway.uploadWithMeta(img, "complaints"));
		}

		OrderComplaint complaint = OrderComplaint.builder()
				.complaintCode(generateComplaintCode(now))
				.orderItem(orderItem)
				.reason(cleanReason)
				.description(cleanDescription)
				.status(ComplaintStatus.OPEN)
				.createdAt(now)
				.updatedAt(now)
				.build();
		OrderComplaint saved = complaintRepository.save(complaint);

		for (OrderBatchAllocation allocation : issuedAllocations) {
			complaintBatchRepository.save(ComplaintBatch.of(saved, allocation));
		}

		for (int i = 0; i < uploadedAssets.size(); i++) {
			StorageGateway.StoredAsset asset = uploadedAssets.get(i);
			complaintImageRepository.save(ComplaintImage.builder()
					.complaint(saved)
					.imageUrl(asset.url())
					.publicId(asset.publicId())
					.displayOrder(i + 1)
					.createdAt(now)
					.build());
		}

		return toDetailDto(saved);
	}

	@Transactional(readOnly = true)
	public PostPurchaseDtos.ComplaintPageDto listMyComplaints(Long customerId, Integer page, Integer size) {
		PageRequest pageable = PageRequest.of(safePage(page), safeSize(size, 10));
		Page<OrderComplaint> complaintPage = complaintRepository
				.findByOrderItemOrderUserIdOrderByCreatedAtDesc(customerId, pageable);
		return toPageDto(complaintPage);
	}

	@Transactional(readOnly = true)
	public PostPurchaseDtos.ComplaintDto getMyComplaint(Long customerId, Long complaintId) {
		OrderComplaint complaint = findComplaintOrThrow(complaintId);
		if (!complaint.getOrderItem().getOrder().getUser().getId().equals(customerId)) {
			throw new BusinessException("COMPLAINT_FORBIDDEN", HttpStatus.FORBIDDEN,
					"Bạn không có quyền xem khiếu nại này");
		}
		return toDetailDto(complaint);
	}

	@Transactional(readOnly = true)
	public PostPurchaseDtos.ComplaintPageDto listAdminComplaints(
			ComplaintStatus status,
			Integer page,
			Integer size
	) {
		PageRequest pageable = PageRequest.of(safePage(page), safeSize(size, 10));
		Page<OrderComplaint> complaintPage = (status != null)
				? complaintRepository.findByStatusOrderByCreatedAtDesc(status, pageable)
				: complaintRepository.findAllByOrderByCreatedAtDesc(pageable);
		return toPageDto(complaintPage);
	}

	@Transactional(readOnly = true)
	public PostPurchaseDtos.ComplaintDto getAdminComplaint(Long complaintId) {
		return toDetailDto(findComplaintOrThrow(complaintId));
	}

	@Transactional
	public PostPurchaseDtos.ComplaintDto updateComplaintStatus(
			Long adminId,
			String adminEmail,
			Long complaintId,
			ComplaintStatus targetStatus,
			String adminNote
	) {
		if (targetStatus == null) {
			throw new BusinessException("INVALID_COMPLAINT_STATUS", HttpStatus.BAD_REQUEST,
					"Vui lòng chọn trạng thái xử lý mới");
		}

		OrderComplaint complaint = findComplaintOrThrow(complaintId);
		ComplaintStatus current = complaint.getStatus();
		if (!isValidTransition(current, targetStatus)) {
			throw new BusinessException("INVALID_COMPLAINT_TRANSITION", HttpStatus.BAD_REQUEST,
					"Không thể chuyển trạng thái khiếu nại từ " + current + " sang " + targetStatus);
		}

		String cleanNote = cleanText(adminNote);
		boolean isTerminal = (targetStatus == ComplaintStatus.RESOLVED || targetStatus == ComplaintStatus.REJECTED);
		if (isTerminal && cleanNote == null) {
			throw new BusinessException("ADMIN_NOTE_REQUIRED", HttpStatus.BAD_REQUEST,
					"Vui lòng nhập phản hồi gửi khách hàng khi kết thúc khiếu nại");
		}

		User admin = userRepository.getReferenceById(adminId);
		LocalDateTime now = LocalDateTime.now(clock);
		complaint.setStatus(targetStatus);
		if (cleanNote != null) {
			complaint.setAdminNote(cleanNote);
		}
		complaint.setHandledBy(admin);
		if (isTerminal) {
			complaint.setResolvedAt(now);
		}
		complaint.setUpdatedAt(now);

		OrderComplaint saved = complaintRepository.save(complaint);
		auditService.record(
				adminId,
				adminEmail,
				"POST_PURCHASE",
				"COMPLAINT_STATUS_UPDATE",
				"complaint:" + saved.getId(),
				AuditSeverity.INFO,
				"code=" + saved.getComplaintCode() + ", " + current + "->" + targetStatus
		);
		return toDetailDto(saved);
	}

	private boolean isValidTransition(ComplaintStatus current, ComplaintStatus target) {
		if (current == ComplaintStatus.OPEN && target == ComplaintStatus.IN_REVIEW) {
			return true;
		}
		if (current == ComplaintStatus.IN_REVIEW
				&& (target == ComplaintStatus.RESOLVED || target == ComplaintStatus.REJECTED)) {
			return true;
		}
		return false;
	}

	private void validateComplaintWindow(DeliveryGroup group, LocalDateTime completedAt, LocalDateTime now) {
		LocalDateTime deadline = (group == DeliveryGroup.FRESH)
				? completedAt.plusHours(FRESH_WINDOW_HOURS)
				: completedAt.plusDays(STANDARD_WINDOW_DAYS);
		if (now.isAfter(deadline)) {
			String windowLabel = (group == DeliveryGroup.FRESH) ? "48 giờ (hàng tươi sống)" : "7 ngày (hàng tiêu chuẩn)";
			throw new BusinessException("COMPLAINT_WINDOW_EXPIRED", HttpStatus.BAD_REQUEST,
					"Đã quá thời hạn khiếu nại " + windowLabel + " kể từ khi đơn hàng hoàn thành");
		}
	}

	private List<MultipartFile> filterNonEmptyFiles(List<MultipartFile> files) {
		if (files == null || files.isEmpty()) {
			return List.of();
		}
		List<MultipartFile> result = new ArrayList<>();
		for (MultipartFile file : files) {
			if (file != null && !file.isEmpty()) {
				result.add(file);
			}
		}
		return result;
	}

	private String generateComplaintCode(LocalDateTime now) {
		String datePart = now.format(DateTimeFormatter.BASIC_ISO_DATE);
		String rand = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
		String candidate = "KN-" + datePart + "-" + rand;
		while (complaintRepository.existsByComplaintCode(candidate)) {
			rand = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
			candidate = "KN-" + datePart + "-" + rand;
		}
		return candidate;
	}

	private OrderComplaint findComplaintOrThrow(Long complaintId) {
		return complaintRepository.findById(complaintId)
				.orElseThrow(() -> new BusinessException("COMPLAINT_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy khiếu nại"));
	}

	private String cleanText(String value) {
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

	private PostPurchaseDtos.ComplaintPageDto toPageDto(Page<OrderComplaint> complaintPage) {
		List<PostPurchaseDtos.ComplaintDto> items = complaintPage.getContent().stream()
				.map(this::toDetailDto)
				.toList();
		return new PostPurchaseDtos.ComplaintPageDto(
				items,
				complaintPage.getNumber(),
				complaintPage.getSize(),
				complaintPage.getTotalElements(),
				complaintPage.getTotalPages(),
				complaintPage.hasNext(),
				complaintPage.hasPrevious()
		);
	}

	private PostPurchaseDtos.ComplaintDto toDetailDto(OrderComplaint c) {
		OrderItem item = c.getOrderItem();
		Order order = item.getOrder();
		User customer = order.getUser();

		List<PostPurchaseDtos.ComplaintBatchDto> batches = complaintBatchRepository
				.findByComplaintIdWithAllocationAndBatch(c.getId()).stream()
				.map(cb -> {
					OrderBatchAllocation a = cb.getAllocation();
					return new PostPurchaseDtos.ComplaintBatchDto(
							a.getId(),
							a.getBatch().getId(),
							a.getBatchCodeSnapshot(),
							a.getBatch().getQrToken(),
							a.getExpiryDateSnapshot(),
							a.getAllocatedQty()
					);
				})
				.toList();

		List<PostPurchaseDtos.ComplaintImageDto> images = complaintImageRepository
				.findByComplaintIdOrderByDisplayOrderAsc(c.getId()).stream()
				.map(img -> new PostPurchaseDtos.ComplaintImageDto(
						img.getId(),
						img.getImageUrl(),
						img.getPublicId(),
						img.getDisplayOrder(),
						img.getCreatedAt()
				))
				.toList();

		return new PostPurchaseDtos.ComplaintDto(
				c.getId(),
				c.getComplaintCode(),
				order.getId(),
				order.getOrderCode(),
				item.getId(),
				item.getProductNameSnapshot(),
				item.getSku().getProduct().getPrimaryImageUrl(),
				item.getVariantNameSnapshot(),
				item.getDeliveryGroupSnapshot().name(),
				customer.getId(),
				customer.getFullName(),
				c.getReason(),
				c.getDescription(),
				c.getStatus().name(),
				c.getAdminNote(),
				c.getHandledBy() != null ? c.getHandledBy().getFullName() : null,
				c.getResolvedAt(),
				c.getCreatedAt(),
				c.getUpdatedAt(),
				batches,
				images
		);
	}
}
