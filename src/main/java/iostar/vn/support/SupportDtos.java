package iostar.vn.support;

import iostar.vn.catalog.DeliveryGroup;
import iostar.vn.catalog.ProductStatus;
import iostar.vn.inventory.BatchStatus;
import iostar.vn.order.AllocationStatus;
import iostar.vn.order.OrderStatus;
import iostar.vn.order.PaymentMethod;
import iostar.vn.order.PaymentStatus;
import iostar.vn.order.ShipmentStatus;
import iostar.vn.shipping.DeliveryMode;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public final class SupportDtos {

	private SupportDtos() {
	}

	public record PresencePayload(boolean adminOnline, String supportHours) {
	}

	public record ConversationSummaryDto(
			Long id,
			String conversationCode,
			Long customerId,
			String customerName,
			String customerEmail,
			SupportContextType contextType,
			Long orderId,
			String orderCode,
			Long productId,
			String productName,
			String productSlug,
			Long batchId,
			String batchCode,
			String qrToken,
			SupportIssueCategory issueCategory,
			String issueCategoryLabel,
			SupportConversationStatus status,
			String statusLabel,
			Long lastMessageId,
			String lastMessagePreview,
			LocalDateTime lastMessageAt,
			String lastAdminResponderName,
			int customerUnreadCount,
			int adminUnreadCount,
			Long customerLastReadMessageId,
			Long adminLastReadMessageId,
			boolean offlineNoticeSent,
			LocalDateTime resolvedAt,
			LocalDateTime createdAt,
			LocalDateTime updatedAt
	) {
	}

	public record MessageDto(
			Long id,
			Long conversationId,
			Long senderUserId,
			SupportSenderRole senderRole,
			String senderDisplayName,
			SupportMessageType messageType,
			String content,
			String attachmentUrl,
			String attachmentName,
			String clientMessageId,
			LocalDateTime createdAt
	) {
	}

	public record CustomerBootstrapResponse(
			boolean adminOnline,
			String supportHours,
			long totalUnread,
			List<ConversationSummaryDto> conversations
	) {
	}

	public record OpenConversationRequest(
			SupportContextType contextType,
			Long orderId,
			String orderCode,
			Long productId,
			Long batchId,
			String qrToken,
			SupportIssueCategory issueCategory
	) {
	}

	public record OpenConversationResult(
			ConversationSummaryDto conversation,
			boolean reused,
			String customerEmail,
			long customerTotalUnread,
			long adminTotalUnread
	) {
	}

	public record ConversationPageResponse(
			List<ConversationSummaryDto> items,
			int page,
			int size,
			long totalElements,
			int totalPages,
			long totalUnread
	) {
	}

	public record AdminInboxPageResponse(
			List<ConversationSummaryDto> items,
			int page,
			int size,
			long totalElements,
			int totalPages,
			long totalUnread
	) {
	}

	public record CustomerContextDto(
			Long id,
			String fullName,
			String email,
			String phone
	) {
	}

	public record OrderAllocationContextDto(
			Long allocationId,
			Long batchId,
			String batchCode,
			LocalDate expiryDate,
			int allocatedQty,
			AllocationStatus allocationStatus,
			String allocationStatusLabel,
			BatchStatus liveBatchStatus,
			String liveBatchStatusLabel,
			String qrToken,
			String adminBatchLink,
			String traceLink
	) {
	}

	public record OrderItemContextDto(
			Long itemId,
			String productName,
			String skuCode,
			String variantName,
			DeliveryGroup deliveryGroup,
			int quantity,
			long unitPriceVnd,
			long lineTotalVnd,
			List<OrderAllocationContextDto> allocations
	) {
	}

	public record OrderContextDto(
			Long orderId,
			String orderCode,
			OrderStatus orderStatus,
			String orderStatusLabel,
			PaymentMethod paymentMethod,
			PaymentStatus paymentStatus,
			String paymentStatusLabel,
			ShipmentStatus shipmentStatus,
			String shipmentStatusLabel,
			DeliveryMode deliveryMode,
			long totalAmountVnd,
			LocalDateTime createdAt,
			String adminOrderLink,
			List<OrderItemContextDto> items,
			List<OrderAllocationContextDto> allocations
	) {
	}

	public record BatchContextDto(
			Long batchId,
			String batchCode,
			String qrToken,
			String productName,
			String skuCode,
			String variantName,
			DeliveryGroup deliveryGroup,
			String farmName,
			String farmProvince,
			LocalDate harvestDate,
			LocalDate expiryDate,
			int onHandQty,
			int reservedQty,
			int freeQty,
			BatchStatus liveBatchStatus,
			String liveBatchStatusLabel,
			String adminBatchLink,
			String traceLink
	) {
	}

	public record ProductContextDto(
			Long productId,
			String name,
			String slug,
			String categoryName,
			DeliveryGroup deliveryGroup,
			String deliveryGroupLabel,
			ProductStatus status,
			String origin,
			String farmName,
			String primaryImageUrl,
			String productLink
	) {
	}

	public record AdminConversationDetailResponse(
			ConversationSummaryDto conversation,
			CustomerContextDto customer,
			OrderContextDto orderContext,
			BatchContextDto batchContext,
			ProductContextDto productContext
	) {
	}

	public record MessagePageResponse(
			Long conversationId,
			List<MessageDto> messages,
			boolean hasMore
	) {
	}

	public record AttachmentResponse(
			Long id,
			Long conversationId,
			String attachmentUrl,
			String originalFilename,
			long sizeBytes,
			LocalDateTime createdAt
	) {
	}

	public record SendMessageCommand(
			Long conversationId,
			String content,
			String attachmentUrl,
			String attachmentName,
			String clientMessageId
	) {
	}

	public record MessageDispatchResult(
			ConversationSummaryDto conversation,
			MessageDto message,
			MessageDto systemNotice,
			boolean duplicate,
			String customerEmail,
			long customerTotalUnread,
			long adminTotalUnread
	) {
	}

	public record ReadSyncResult(
			Long conversationId,
			Long customerId,
			String customerEmail,
			SupportSenderRole readerRole,
			Long lastReadMessageId,
			int customerUnreadCount,
			int adminUnreadCount,
			long customerTotalUnread,
			long adminTotalUnread,
			ConversationSummaryDto conversation
	) {
	}

	public record ConversationUpdatedResult(
			ConversationSummaryDto conversation,
			String customerEmail,
			long customerTotalUnread,
			long adminTotalUnread
	) {
	}

	public record CannedReplyDto(
			String code,
			String title,
			SupportIssueCategory category,
			String content
	) {
	}

	public record MarkReadCommand(
			Long conversationId,
			Long lastReadMessageId
	) {
	}

	public record StompErrorPayload(
			String code,
			String message,
			Long conversationId
	) {
	}

	public record CustomerStompEvent(
			String eventType,
			ConversationSummaryDto conversation,
			MessageDto message,
			MessageDto systemNotice,
			long totalUnread
	) {
	}

	public record AdminStompEvent(
			String eventType,
			ConversationSummaryDto conversation,
			MessageDto message,
			MessageDto systemNotice,
			long totalUnread
	) {
	}
}
