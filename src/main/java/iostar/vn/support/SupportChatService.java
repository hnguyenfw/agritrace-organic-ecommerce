package iostar.vn.support;

import iostar.vn.auth.Role;
import iostar.vn.auth.User;
import iostar.vn.auth.UserRepository;
import iostar.vn.catalog.Product;
import iostar.vn.catalog.ProductRepository;
import iostar.vn.catalog.ProductSku;
import iostar.vn.catalog.ProductStatus;
import iostar.vn.catalog.StorageGateway;
import iostar.vn.common.AuditService;
import iostar.vn.common.AuditSeverity;
import iostar.vn.common.BusinessException;
import iostar.vn.config.HybridProperties;
import iostar.vn.inventory.BatchStatus;
import iostar.vn.inventory.BatchStatusResolver;
import iostar.vn.inventory.ProductBatch;
import iostar.vn.inventory.ProductBatchRepository;
import iostar.vn.inventory.ProductSupplyService;
import iostar.vn.order.Order;
import iostar.vn.order.OrderBatchAllocation;
import iostar.vn.order.OrderItem;
import iostar.vn.order.OrderLifecycleService;
import iostar.vn.order.OrderRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class SupportChatService {

	private static final int DEFAULT_PAGE_SIZE = 20;
	private static final int MAX_PAGE_SIZE = 50;
	private static final int DEFAULT_MESSAGE_LIMIT = 30;
	private static final int MAX_MESSAGE_LIMIT = 50;
	private static final int MAX_MESSAGE_CONTENT_LENGTH = 2000;
	private static final int MAX_PREVIEW_LENGTH = 200;
	private static final int MAX_CLIENT_MESSAGE_ID_LENGTH = 64;
	private static final String SYSTEM_DISPLAY_NAME = "Hệ thống AgriTrace";
	private static final String IMAGE_ONLY_PREVIEW = "[Hình ảnh]";
	private static final Pattern LOCAL_ATTACHMENT_PATTERN =
			Pattern.compile("^/uploads/support/[a-f0-9-]{36}\\.(jpg|jpeg|png|webp)$");

	private static final List<SupportDtos.CannedReplyDto> CANNED_REPLIES = List.of(
			new SupportDtos.CannedReplyDto(
					"FRESH_ZONE_D4",
					"Giao nhanh vùng FRESH TP.HCM",
					SupportIssueCategory.DELIVERY_FRESH,
					"Dạ nhóm hàng tươi sống FRESH hiện giao nhanh trong ngày tại 24 quận/huyện nội thành TP.HCM (cắt đơn 18:00, miễn phí vận chuyển từ 399.000đ). Anh/chị vui lòng xác nhận địa chỉ nhận để em kiểm tra ngay ạ."
			),
			new SupportDtos.CannedReplyDto(
					"VNPAY_PENDING",
					"Đơn VNPay chờ đối soát",
					SupportIssueCategory.ORDER_PAYMENT,
					"Dạ giao dịch VNPay của đơn hàng đang chờ hệ thống đối soát tự động (thường hoàn tất trong 15–25 phút). Anh/chị vui lòng gửi ảnh chụp biên lai giao dịch nếu đã bị trừ tiền để AgriTrace kiểm tra ưu tiên ạ."
			),
			new SupportDtos.CannedReplyDto(
					"TRACE_QR_FEFO",
					"Kiểm tra mã lô QR & FEFO",
					SupportIssueCategory.TRACE_QR,
					"Dạ AgriTrace xuất kho theo nguyên tắc FEFO (hết hạn trước xuất trước) và gắn hộ chiếu QR riêng cho từng lô. Em đang đối chiếu mã lô, nông trại và hạn sử dụng thực tế để phản hồi anh/chị ngay ạ."
			),
			new SupportDtos.CannedReplyDto(
					"QUALITY_DAMAGE_PHOTO",
					"Xác minh hàng dập hỏng bằng ảnh",
					SupportIssueCategory.QUALITY_DAMAGE,
					"Dạ AgriTrace rất tiếc về sự cố sản phẩm. Anh/chị vui lòng chụp rõ tình trạng hàng hóa, bao bì và tem QR trên hộp gửi trực tiếp vào khung chat này để bộ phận CSKH kiểm tra và hỗ trợ phương án xử lý sớm nhất ạ."
			),
			new SupportDtos.CannedReplyDto(
					"DELIVERY_ETA",
					"Cập nhật thời gian giao dự kiến",
					SupportIssueCategory.DELIVERY_FRESH,
					"Dạ em đã kiểm tra thông tin vận chuyển của đơn hàng. Em sẽ theo dõi sát tiến độ bàn giao với đơn vị vận chuyển và cập nhật ngay khung giờ giao dự kiến tới anh/chị ạ."
			),
			new SupportDtos.CannedReplyDto(
					"NEAR_EXPIRY_INFO",
					"Thông tin lô cận hạn / Flash Sale",
					SupportIssueCategory.TRACE_QR,
					"Dạ các lô Flash Sale cận hạn vẫn được kiểm tra đạt chuẩn an toàn thực phẩm và có đệm thời gian giao hàng trước khi xuất kho. Anh/chị cần xem thêm thông tin hạn dùng hoặc nguồn gốc lô nào cứ nhắn em nhé!"
			),
			new SupportDtos.CannedReplyDto(
					"CLOSING_THANKS",
					"Cảm ơn & đóng ca hỗ trợ",
					SupportIssueCategory.GENERAL,
					"Dạ cảm ơn anh/chị đã tin tưởng đồng hành cùng AgriTrace. Nếu vấn đề đã được giải quyết ổn thỏa, em xin phép đóng yêu cầu hỗ trợ này; bất kỳ khi nào cần tư vấn thêm anh/chị cứ mở lại khung chat nhé!"
			)
	);

	private final SupportConversationRepository supportConversationRepository;
	private final SupportMessageRepository supportMessageRepository;
	private final SupportAttachmentRepository supportAttachmentRepository;
	private final SupportPresenceService supportPresenceService;
	private final OrderRepository orderRepository;
	private final OrderLifecycleService orderLifecycleService;
	private final ProductRepository productRepository;
	private final ProductBatchRepository productBatchRepository;
	private final ProductSupplyService productSupplyService;
	private final BatchStatusResolver batchStatusResolver;
	private final StorageGateway storageGateway;
	private final HybridProperties hybridProperties;
	private final AuditService auditService;
	private final UserRepository userRepository;
	private final Clock clock;
	private final TransactionTemplate readOnlyTx;
	private final TransactionTemplate requiresNewTx;

	public SupportChatService(
			SupportConversationRepository supportConversationRepository,
			SupportMessageRepository supportMessageRepository,
			SupportAttachmentRepository supportAttachmentRepository,
			SupportPresenceService supportPresenceService,
			OrderRepository orderRepository,
			OrderLifecycleService orderLifecycleService,
			ProductRepository productRepository,
			ProductBatchRepository productBatchRepository,
			ProductSupplyService productSupplyService,
			BatchStatusResolver batchStatusResolver,
			StorageGateway storageGateway,
			HybridProperties hybridProperties,
			AuditService auditService,
			UserRepository userRepository,
			PlatformTransactionManager transactionManager,
			Clock clock
	) {
		this.supportConversationRepository = supportConversationRepository;
		this.supportMessageRepository = supportMessageRepository;
		this.supportAttachmentRepository = supportAttachmentRepository;
		this.supportPresenceService = supportPresenceService;
		this.orderRepository = orderRepository;
		this.orderLifecycleService = orderLifecycleService;
		this.productRepository = productRepository;
		this.productBatchRepository = productBatchRepository;
		this.productSupplyService = productSupplyService;
		this.batchStatusResolver = batchStatusResolver;
		this.storageGateway = storageGateway;
		this.hybridProperties = hybridProperties;
		this.auditService = auditService;
		this.userRepository = userRepository;
		this.clock = clock;

		this.readOnlyTx = new TransactionTemplate(transactionManager);
		this.readOnlyTx.setReadOnly(true);

		this.requiresNewTx = new TransactionTemplate(transactionManager);
		this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
	}

	private record ResolvedContext(
			String customerEmail,
			SupportContextType contextType,
			Long orderId,
			String orderCode,
			Long productId,
			Long batchId,
			String activeContextKey,
			SupportIssueCategory issueCategory,
			boolean orderIdorDenied
	) {
	}

	@Transactional(readOnly = true)
	public SupportDtos.CustomerBootstrapResponse getCustomerBootstrap(Long customerId) {
		requireUser(customerId);
		Page<SupportConversation> page = supportConversationRepository.findByCustomerIdOrderByLastMessageAtDescIdDesc(
				customerId, PageRequest.of(0, DEFAULT_PAGE_SIZE));
		List<SupportDtos.ConversationSummaryDto> items = page.getContent().stream()
				.map(this::toSummaryDto)
				.toList();
		long totalUnread = supportConversationRepository.sumCustomerUnreadCountByCustomerId(customerId);
		return new SupportDtos.CustomerBootstrapResponse(
				supportPresenceService.isAdminOnline(),
				SupportPresenceService.SUPPORT_HOURS,
				totalUnread,
				items
		);
	}

	public SupportDtos.OpenConversationResult openOrReuseConversation(
			Long customerId,
			SupportDtos.OpenConversationRequest request
	) {
		if (customerId == null) {
			throw new BusinessException("UNAUTHORIZED", HttpStatus.UNAUTHORIZED, "Vui lòng đăng nhập để sử dụng hỗ trợ");
		}
		if (request == null || request.contextType() == null) {
			throw new BusinessException("INVALID_CONTEXT", HttpStatus.BAD_REQUEST, "Loại ngữ cảnh hỗ trợ không hợp lệ");
		}

		ResolvedContext resolved = readOnlyTx.execute(status -> resolveAndAuthorizeContext(customerId, request));
		if (resolved == null) {
			throw new BusinessException("INVALID_CONTEXT", HttpStatus.BAD_REQUEST, "Không thể xác định ngữ cảnh hỗ trợ");
		}
		if (resolved.orderIdorDenied()) {
			auditService.record(
					customerId,
					resolved.customerEmail(),
					"SUPPORT",
					"ORDER_CONTEXT_IDOR_DENIED",
					"order:" + resolved.orderId(),
					AuditSeverity.WARNING,
					"orderCode=" + resolved.orderCode()
			);
			throw new BusinessException("FORBIDDEN", HttpStatus.FORBIDDEN, "Bạn không có quyền truy cập đơn hàng này");
		}

		SupportDtos.OpenConversationResult existing = readOnlyTx.execute(status ->
				supportConversationRepository.findByCustomerIdAndActiveContextKey(customerId, resolved.activeContextKey())
						.map(conv -> toOpenResult(conv, true))
						.orElse(null)
		);
		if (existing != null) {
			return existing;
		}

		try {
			return requiresNewTx.execute(status -> createConversation(customerId, resolved));
		} catch (DataIntegrityViolationException ex) {
			SupportDtos.OpenConversationResult raced = readOnlyTx.execute(status ->
					supportConversationRepository.findByCustomerIdAndActiveContextKey(customerId, resolved.activeContextKey())
							.map(conv -> toOpenResult(conv, true))
							.orElse(null)
			);
			if (raced != null) {
				return raced;
			}
			throw ex;
		}
	}

	@Transactional(readOnly = true)
	public SupportDtos.ConversationPageResponse getCustomerConversations(Long customerId, int page, int size) {
		requireUser(customerId);
		int safePage = Math.max(0, page);
		int safeSize = normalizePageSize(size);
		Page<SupportConversation> result = supportConversationRepository.findByCustomerIdOrderByLastMessageAtDescIdDesc(
				customerId, PageRequest.of(safePage, safeSize));
		List<SupportDtos.ConversationSummaryDto> items = result.getContent().stream()
				.map(this::toSummaryDto)
				.toList();
		long totalUnread = supportConversationRepository.sumCustomerUnreadCountByCustomerId(customerId);
		return new SupportDtos.ConversationPageResponse(
				items, result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages(), totalUnread);
	}

	@Transactional(readOnly = true)
	public SupportDtos.AdminInboxPageResponse getAdminConversations(
			SupportConversationStatus status,
			SupportIssueCategory category,
			String query,
			int page,
			int size
	) {
		int safePage = Math.max(0, page);
		int safeSize = normalizePageSize(size);
		String normalizedQuery = trimToNull(query);
		Page<SupportConversation> result = supportConversationRepository.searchAdminInbox(
				status, category, normalizedQuery, PageRequest.of(safePage, safeSize));
		List<SupportDtos.ConversationSummaryDto> items = result.getContent().stream()
				.map(this::toSummaryDto)
				.toList();
		long totalUnread = supportConversationRepository.sumAdminUnreadCount();
		return new SupportDtos.AdminInboxPageResponse(
				items, result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages(), totalUnread);
	}

	@Transactional(readOnly = true)
	public SupportDtos.AdminConversationDetailResponse getAdminConversationDetail(Long conversationId) {
		SupportConversation conv = findConversationOrThrow(conversationId);
		SupportDtos.ConversationSummaryDto summary = toSummaryDto(conv);
		User customer = conv.getCustomer();
		SupportDtos.CustomerContextDto customerCtx = new SupportDtos.CustomerContextDto(
				customer.getId(),
				customer.getFullName(),
				customer.getEmail(),
				customer.getPhone()
		);

		LocalDate today = LocalDate.now(clock);
		SupportDtos.OrderContextDto orderCtx = null;
		SupportDtos.BatchContextDto batchCtx = null;
		SupportDtos.ProductContextDto productCtx = null;

		if (conv.getContextType() == SupportContextType.ORDER && conv.getOrder() != null) {
			orderCtx = orderRepository.findById(conv.getOrder().getId())
					.map(order -> buildOrderContext(order, today))
					.orElse(null);
		} else if (conv.getContextType() == SupportContextType.BATCH && conv.getBatch() != null) {
			batchCtx = productBatchRepository.findByIdWithDetails(conv.getBatch().getId())
					.map(batch -> buildBatchContext(batch, today))
					.orElse(null);
		} else if (conv.getContextType() == SupportContextType.PRODUCT && conv.getProduct() != null) {
			productCtx = productRepository.findByIdWithCategory(conv.getProduct().getId())
					.map(this::buildProductContext)
					.orElse(null);
		}

		return new SupportDtos.AdminConversationDetailResponse(summary, customerCtx, orderCtx, batchCtx, productCtx);
	}

	@Transactional(readOnly = true)
	public SupportDtos.MessagePageResponse getMessages(
			Long actorUserId,
			Role actorRole,
			Long conversationId,
			Long beforeId,
			Long afterId,
			int limit
	) {
		SupportConversation conv = findConversationOrThrow(conversationId);
		requireConversationAccess(conv, actorUserId, actorRole);

		int safeLimit = limit <= 0 ? DEFAULT_MESSAGE_LIMIT : Math.min(limit, MAX_MESSAGE_LIMIT);
		PageRequest pageReq = PageRequest.of(0, safeLimit + 1);

		List<SupportMessage> rows;
		boolean reverse;
		if (afterId != null) {
			rows = supportMessageRepository.findByConversationIdAndIdGreaterThanOrderByIdAsc(conversationId, afterId, pageReq);
			reverse = false;
		} else if (beforeId != null) {
			rows = supportMessageRepository.findByConversationIdAndIdLessThanOrderByIdDesc(conversationId, beforeId, pageReq);
			reverse = true;
		} else {
			rows = supportMessageRepository.findByConversationIdOrderByIdDesc(conversationId, pageReq);
			reverse = true;
		}

		boolean hasMore = rows.size() > safeLimit;
		List<SupportMessage> slice = hasMore ? new ArrayList<>(rows.subList(0, safeLimit)) : new ArrayList<>(rows);
		if (reverse) {
			Collections.reverse(slice);
		}

		List<SupportDtos.MessageDto> messages = slice.stream()
				.map(this::toMessageDto)
				.toList();
		return new SupportDtos.MessagePageResponse(conversationId, messages, hasMore);
	}

	@Transactional
	public SupportDtos.AttachmentResponse uploadAttachment(
			Long actorUserId,
			Role actorRole,
			Long conversationId,
			MultipartFile file
	) {
		User uploader = requireUser(actorUserId);
		SupportConversation conv = findConversationOrThrow(conversationId);
		requireConversationAccess(conv, actorUserId, actorRole);
		if (conv.getStatus() == SupportConversationStatus.RESOLVED) {
			throw new BusinessException("CONVERSATION_RESOLVED", HttpStatus.CONFLICT,
					"Hội thoại đã được giải quyết, không thể tải thêm hình ảnh");
		}

		String url = storageGateway.upload(file, "support");
		LocalDateTime now = LocalDateTime.now(clock);
		String originalFilename = truncate(trimToNull(file != null ? file.getOriginalFilename() : null), 255);
		long sizeBytes = file != null ? file.getSize() : 0L;

		SupportAttachment saved = supportAttachmentRepository.saveAndFlush(SupportAttachment.builder()
				.conversation(conv)
				.uploaderUser(uploader)
				.attachmentUrl(url)
				.originalFilename(originalFilename)
				.sizeBytes(sizeBytes)
				.createdAt(now)
				.build());

		return new SupportDtos.AttachmentResponse(
				saved.getId(),
				conv.getId(),
				saved.getAttachmentUrl(),
				saved.getOriginalFilename(),
				saved.getSizeBytes(),
				saved.getCreatedAt()
		);
	}

	@Transactional
	public SupportDtos.MessageDispatchResult sendMessage(
			Long senderUserId,
			Role senderRole,
			SupportDtos.SendMessageCommand command
	) {
		if (senderUserId == null || senderRole == null) {
			throw new BusinessException("UNAUTHORIZED", HttpStatus.UNAUTHORIZED, "Vui lòng đăng nhập để gửi tin nhắn");
		}
		if (command == null || command.conversationId() == null) {
			throw new BusinessException("INVALID_MESSAGE", HttpStatus.BAD_REQUEST, "Thiếu mã hội thoại");
		}

		SupportConversation conv = supportConversationRepository.findByIdForUpdate(command.conversationId())
				.orElseThrow(() -> new BusinessException("CONVERSATION_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy hội thoại hỗ trợ"));
		requireConversationAccess(conv, senderUserId, senderRole);
		User sender = requireUser(senderUserId);

		String content = trimToNull(command.content());
		String attachmentUrl = trimToNull(command.attachmentUrl());
		String attachmentName = attachmentUrl != null ? truncate(trimToNull(command.attachmentName()), 255) : null;
		String clientMessageId = trimToNull(command.clientMessageId());

		if (clientMessageId != null) {
			if (clientMessageId.length() > MAX_CLIENT_MESSAGE_ID_LENGTH) {
				throw new BusinessException("INVALID_CLIENT_MESSAGE_ID", HttpStatus.BAD_REQUEST,
						"Mã tin nhắn không hợp lệ");
			}
			Optional<SupportMessage> existingOpt = supportMessageRepository
					.findByConversationIdAndClientMessageId(conv.getId(), clientMessageId);
			if (existingOpt.isPresent()) {
				SupportMessage existing = existingOpt.get();
				if (existing.getSenderUser() != null && !existing.getSenderUser().getId().equals(senderUserId)) {
					throw new BusinessException("DUPLICATE_CLIENT_MESSAGE_ID", HttpStatus.CONFLICT,
							"Mã tin nhắn đã được sử dụng");
				}
				return new SupportDtos.MessageDispatchResult(
						toSummaryDto(conv),
						toMessageDto(existing),
						null,
						true,
						conv.getCustomer().getEmail(),
						supportConversationRepository.sumCustomerUnreadCountByCustomerId(conv.getCustomer().getId()),
						supportConversationRepository.sumAdminUnreadCount()
				);
			}
		}

		if (conv.getStatus() == SupportConversationStatus.RESOLVED) {
			throw new BusinessException("CONVERSATION_RESOLVED", HttpStatus.CONFLICT,
					"Hội thoại đã được giải quyết, vui lòng tạo yêu cầu hỗ trợ mới");
		}
		if (content == null && attachmentUrl == null) {
			throw new BusinessException("EMPTY_MESSAGE", HttpStatus.BAD_REQUEST,
					"Vui lòng nhập nội dung tin nhắn hoặc đính kèm hình ảnh");
		}
		if (content != null && content.length() > MAX_MESSAGE_CONTENT_LENGTH) {
			throw new BusinessException("MESSAGE_TOO_LONG", HttpStatus.BAD_REQUEST,
					"Nội dung tin nhắn tối đa 2000 ký tự");
		}
		if (attachmentUrl != null) {
			validateAttachment(conv.getId(), senderUserId, attachmentUrl);
		}

		SupportMessageType messageType = (content != null && attachmentUrl != null)
				? SupportMessageType.TEXT_IMAGE
				: (attachmentUrl != null ? SupportMessageType.IMAGE : SupportMessageType.TEXT);
		SupportSenderRole senderRoleEnum = senderRole == Role.ROLE_ADMIN
				? SupportSenderRole.ADMIN
				: SupportSenderRole.CUSTOMER;
		LocalDateTime now = LocalDateTime.now(clock);

		SupportMessage savedMsg = supportMessageRepository.saveAndFlush(SupportMessage.builder()
				.conversation(conv)
				.senderUser(sender)
				.senderRole(senderRoleEnum)
				.senderDisplayName(truncate(sender.getFullName(), 120))
				.messageType(messageType)
				.content(content)
				.attachmentUrl(attachmentUrl)
				.attachmentName(attachmentName)
				.clientMessageId(clientMessageId)
				.createdAt(now)
				.build());

		SupportMessage systemNotice = null;
		if (senderRoleEnum == SupportSenderRole.CUSTOMER) {
			conv.setAdminUnreadCount(conv.getAdminUnreadCount() + 1);
			if (conv.getStatus() == SupportConversationStatus.WAITING_CUSTOMER) {
				conv.setStatus(SupportConversationStatus.OPEN);
			}
			if (!supportPresenceService.isAdminOnline() && !conv.isOfflineNoticeSent()) {
				systemNotice = supportMessageRepository.saveAndFlush(SupportMessage.builder()
						.conversation(conv)
						.senderUser(null)
						.senderRole(SupportSenderRole.SYSTEM)
						.senderDisplayName(SYSTEM_DISPLAY_NAME)
						.messageType(SupportMessageType.SYSTEM_NOTICE)
						.content("Hiện chưa có nhân viên trực. Khung giờ hỗ trợ của AgriTrace là "
								+ SupportPresenceService.SUPPORT_HOURS
								+ ". Chúng tôi sẽ phản hồi bạn sớm nhất khi có nhân viên trực.")
						.createdAt(now)
						.build());
				conv.setOfflineNoticeSent(true);
			}
		} else {
			conv.setOfflineNoticeSent(false);
			conv.setCustomerUnreadCount(conv.getCustomerUnreadCount() + 1);
			conv.setLastAdminResponder(sender);
			conv.setLastAdminResponderName(truncate(sender.getFullName(), 120));
		}

		conv.setLastMessageId(systemNotice != null ? systemNotice.getId() : savedMsg.getId());
		conv.setLastMessagePreview(content != null ? truncate(content, MAX_PREVIEW_LENGTH) : IMAGE_ONLY_PREVIEW);
		conv.setLastMessageAt(now);
		conv.setUpdatedAt(now);
		supportConversationRepository.saveAndFlush(conv);

		String customerEmail = conv.getCustomer().getEmail();
		long customerTotalUnread = supportConversationRepository.sumCustomerUnreadCountByCustomerId(conv.getCustomer().getId());
		long adminTotalUnread = supportConversationRepository.sumAdminUnreadCount();

		return new SupportDtos.MessageDispatchResult(
				toSummaryDto(conv),
				toMessageDto(savedMsg),
				systemNotice != null ? toMessageDto(systemNotice) : null,
				false,
				customerEmail,
				customerTotalUnread,
				adminTotalUnread
		);
	}

	@Transactional
	public SupportDtos.ReadSyncResult markRead(
			Long actorUserId,
			Role actorRole,
			Long conversationId,
			Long lastReadMessageId
	) {
		if (actorUserId == null || actorRole == null) {
			throw new BusinessException("UNAUTHORIZED", HttpStatus.UNAUTHORIZED, "Vui lòng đăng nhập");
		}
		if (conversationId == null) {
			throw new BusinessException("INVALID_CONVERSATION", HttpStatus.BAD_REQUEST, "Thiếu mã hội thoại");
		}

		SupportConversation conv = supportConversationRepository.findByIdForUpdate(conversationId)
				.orElseThrow(() -> new BusinessException("CONVERSATION_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy hội thoại hỗ trợ"));
		requireConversationAccess(conv, actorUserId, actorRole);

		SupportSenderRole readerRole = actorRole == Role.ROLE_ADMIN
				? SupportSenderRole.ADMIN
				: SupportSenderRole.CUSTOMER;

		Long maxMessageId = conv.getLastMessageId();
		Long newLastReadId;
		if (readerRole == SupportSenderRole.ADMIN) {
			newLastReadId = monotonicMax(conv.getAdminLastReadMessageId(), lastReadMessageId, maxMessageId);
			long unread = newLastReadId == null
					? supportMessageRepository.countByConversationIdAndSenderRole(conv.getId(), SupportSenderRole.CUSTOMER)
					: supportMessageRepository.countByConversationIdAndIdGreaterThanAndSenderRole(
							conv.getId(), newLastReadId, SupportSenderRole.CUSTOMER);
			conv.setAdminLastReadMessageId(newLastReadId);
			conv.setAdminUnreadCount((int) unread);
		} else {
			newLastReadId = monotonicMax(conv.getCustomerLastReadMessageId(), lastReadMessageId, maxMessageId);
			long unread = newLastReadId == null
					? supportMessageRepository.countByConversationIdAndSenderRole(conv.getId(), SupportSenderRole.ADMIN)
					: supportMessageRepository.countByConversationIdAndIdGreaterThanAndSenderRole(
							conv.getId(), newLastReadId, SupportSenderRole.ADMIN);
			conv.setCustomerLastReadMessageId(newLastReadId);
			conv.setCustomerUnreadCount((int) unread);
		}

		conv.setUpdatedAt(LocalDateTime.now(clock));
		supportConversationRepository.saveAndFlush(conv);

		String customerEmail = conv.getCustomer().getEmail();
		long customerTotalUnread = supportConversationRepository.sumCustomerUnreadCountByCustomerId(conv.getCustomer().getId());
		long adminTotalUnread = supportConversationRepository.sumAdminUnreadCount();

		return new SupportDtos.ReadSyncResult(
				conv.getId(),
				conv.getCustomer().getId(),
				customerEmail,
				readerRole,
				newLastReadId,
				conv.getCustomerUnreadCount(),
				conv.getAdminUnreadCount(),
				customerTotalUnread,
				adminTotalUnread,
				toSummaryDto(conv)
		);
	}

	@Transactional
	public SupportDtos.ConversationUpdatedResult updateStatus(
			Long adminUserId,
			String adminEmail,
			Long conversationId,
			SupportConversationStatus newStatus
	) {
		if (newStatus == null) {
			throw new BusinessException("INVALID_STATUS", HttpStatus.BAD_REQUEST, "Trạng thái hội thoại không hợp lệ");
		}
		SupportConversation conv = supportConversationRepository.findByIdForUpdate(conversationId)
				.orElseThrow(() -> new BusinessException("CONVERSATION_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy hội thoại hỗ trợ"));

		SupportConversationStatus oldStatus = conv.getStatus();
		if (oldStatus != newStatus) {
			LocalDateTime now = LocalDateTime.now(clock);
			if (newStatus == SupportConversationStatus.RESOLVED) {
				conv.setStatus(SupportConversationStatus.RESOLVED);
				conv.setActiveContextKey(null);
				conv.setResolvedAt(now);
				User adminUser = adminUserId != null ? userRepository.findById(adminUserId).orElse(null) : null;
				conv.setResolvedByAdmin(adminUser);
			} else {
				if (oldStatus == SupportConversationStatus.RESOLVED) {
					if (newStatus != SupportConversationStatus.OPEN) {
						throw new BusinessException(
								"INVALID_STATUS_TRANSITION",
								HttpStatus.BAD_REQUEST,
								"Hội thoại đã hoàn tất chỉ có thể mở lại sang trạng thái Đang mở (OPEN)"
						);
					}
					String contextKey = SupportConversation.buildActiveContextKey(
							conv.getContextType(),
							conv.getOrder() != null ? conv.getOrder().getId() : null,
							conv.getProduct() != null ? conv.getProduct().getId() : null,
							conv.getBatch() != null ? conv.getBatch().getId() : null
					);
					Optional<SupportConversation> active = supportConversationRepository
							.findByCustomerIdAndActiveContextKey(conv.getCustomer().getId(), contextKey);
					if (active.isPresent() && !active.get().getId().equals(conv.getId())) {
						throw new BusinessException(
								"ACTIVE_CONVERSATION_EXISTS",
								HttpStatus.CONFLICT,
								"Khách hàng đang có hội thoại mở " + active.get().getConversationCode() + " cho cùng ngữ cảnh này"
						);
					}
					conv.setActiveContextKey(contextKey);
					conv.setResolvedAt(null);
					conv.setResolvedByAdmin(null);
				}
				conv.setStatus(newStatus);
			}
			conv.setUpdatedAt(now);
			supportConversationRepository.saveAndFlush(conv);

			auditService.record(
					adminUserId,
					adminEmail,
					"SUPPORT",
					"UPDATE_STATUS",
					"support:" + conv.getConversationCode(),
					AuditSeverity.INFO,
					oldStatus + " -> " + newStatus
			);
		}

		return toUpdatedResult(conv);
	}

	@Transactional
	public SupportDtos.ConversationUpdatedResult updateIssueCategory(
			Long adminUserId,
			String adminEmail,
			Long conversationId,
			SupportIssueCategory newCategory
	) {
		if (newCategory == null) {
			throw new BusinessException("INVALID_CATEGORY", HttpStatus.BAD_REQUEST, "Nhãn phân loại sự cố không hợp lệ");
		}
		SupportConversation conv = supportConversationRepository.findByIdForUpdate(conversationId)
				.orElseThrow(() -> new BusinessException("CONVERSATION_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy hội thoại hỗ trợ"));

		SupportIssueCategory oldCategory = conv.getIssueCategory();
		if (oldCategory != newCategory) {
			conv.setIssueCategory(newCategory);
			conv.setUpdatedAt(LocalDateTime.now(clock));
			supportConversationRepository.saveAndFlush(conv);

			auditService.record(
					adminUserId,
					adminEmail,
					"SUPPORT",
					"UPDATE_CATEGORY",
					"support:" + conv.getConversationCode(),
					AuditSeverity.INFO,
					oldCategory + " -> " + newCategory
			);
		}

		return toUpdatedResult(conv);
	}

	public List<SupportDtos.CannedReplyDto> getCannedReplies() {
		return CANNED_REPLIES;
	}

	private ResolvedContext resolveAndAuthorizeContext(Long customerId, SupportDtos.OpenConversationRequest request) {
		User customer = requireUser(customerId);
		SupportContextType type = request.contextType();
		SupportIssueCategory category = request.issueCategory() != null
				? request.issueCategory()
				: SupportIssueCategory.defaultFor(type);

		return switch (type) {
			case GENERAL -> new ResolvedContext(
					customer.getEmail(), type, null, null, null, null,
					SupportConversation.buildActiveContextKey(type, null, null, null),
					category, false
			);
			case ORDER -> {
				Order order;
				String orderCode = trimToNull(request.orderCode());
				if (request.orderId() != null) {
					order = orderRepository.findById(request.orderId())
							.orElseThrow(() -> new BusinessException("ORDER_NOT_FOUND", HttpStatus.NOT_FOUND,
									"Không tìm thấy đơn hàng"));
				} else if (orderCode != null) {
					order = orderRepository.findByOrderCode(orderCode)
							.orElseThrow(() -> new BusinessException("ORDER_NOT_FOUND", HttpStatus.NOT_FOUND,
									"Không tìm thấy đơn hàng"));
				} else {
					throw new BusinessException("INVALID_CONTEXT", HttpStatus.BAD_REQUEST,
							"Vui lòng cung cấp mã đơn hàng");
				}
				boolean owned = order.getUser() != null && customerId.equals(order.getUser().getId());
				yield new ResolvedContext(
						customer.getEmail(), type, order.getId(), order.getOrderCode(), null, null,
						SupportConversation.buildActiveContextKey(type, order.getId(), null, null),
						category, !owned
				);
			}
			case PRODUCT -> {
				if (request.productId() == null) {
					throw new BusinessException("INVALID_CONTEXT", HttpStatus.BAD_REQUEST,
							"Vui lòng cung cấp mã sản phẩm");
				}
				Product product = productRepository.findByIdWithCategory(request.productId())
						.filter(p -> p.getStatus() == ProductStatus.ACTIVE)
						.orElseThrow(() -> new BusinessException("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND,
								"Không tìm thấy sản phẩm"));
				yield new ResolvedContext(
						customer.getEmail(), type, null, null, product.getId(), null,
						SupportConversation.buildActiveContextKey(type, null, product.getId(), null),
						category, false
				);
			}
			case BATCH -> {
				ProductBatch batch;
				String qrToken = trimToNull(request.qrToken());
				if (request.batchId() != null) {
					batch = productBatchRepository.findByIdWithDetails(request.batchId())
							.orElseThrow(() -> new BusinessException("BATCH_NOT_FOUND", HttpStatus.NOT_FOUND,
									"Không tìm thấy lô hàng"));
				} else if (qrToken != null) {
					batch = productBatchRepository.findByQrTokenOrBatchCodeWithDetails(qrToken)
							.orElseThrow(() -> new BusinessException("BATCH_NOT_FOUND", HttpStatus.NOT_FOUND,
									"Không tìm thấy lô hàng"));
				} else {
					throw new BusinessException("INVALID_CONTEXT", HttpStatus.BAD_REQUEST,
							"Vui lòng cung cấp mã lô hoặc mã QR");
				}
				yield new ResolvedContext(
						customer.getEmail(), type, null, null, null, batch.getId(),
						SupportConversation.buildActiveContextKey(type, null, null, batch.getId()),
						category, false
				);
			}
		};
	}

	private SupportDtos.OpenConversationResult createConversation(Long customerId, ResolvedContext resolved) {
		User customer = requireUser(customerId);
		Order order = resolved.orderId() != null ? orderRepository.getReferenceById(resolved.orderId()) : null;
		Product product = resolved.productId() != null ? productRepository.getReferenceById(resolved.productId()) : null;
		ProductBatch batch = resolved.batchId() != null ? productBatchRepository.getReferenceById(resolved.batchId()) : null;

		LocalDateTime now = LocalDateTime.now(clock);
		String code = "SUP-" + LocalDate.now(clock).format(DateTimeFormatter.BASIC_ISO_DATE) + "-" + shortRandomHex(6);

		SupportConversation saved = supportConversationRepository.saveAndFlush(SupportConversation.builder()
				.conversationCode(code)
				.customer(customer)
				.contextType(resolved.contextType())
				.order(order)
				.product(product)
				.batch(batch)
				.activeContextKey(resolved.activeContextKey())
				.issueCategory(resolved.issueCategory())
				.status(SupportConversationStatus.OPEN)
				.lastMessageAt(now)
				.createdAt(now)
				.updatedAt(now)
				.build());

		return toOpenResult(saved, false);
	}

	private SupportDtos.OpenConversationResult toOpenResult(SupportConversation conv, boolean reused) {
		return new SupportDtos.OpenConversationResult(
				toSummaryDto(conv),
				reused,
				conv.getCustomer().getEmail(),
				supportConversationRepository.sumCustomerUnreadCountByCustomerId(conv.getCustomer().getId()),
				supportConversationRepository.sumAdminUnreadCount()
		);
	}

	private SupportDtos.ConversationUpdatedResult toUpdatedResult(SupportConversation conv) {
		return new SupportDtos.ConversationUpdatedResult(
				toSummaryDto(conv),
				conv.getCustomer().getEmail(),
				supportConversationRepository.sumCustomerUnreadCountByCustomerId(conv.getCustomer().getId()),
				supportConversationRepository.sumAdminUnreadCount()
		);
	}

	private SupportDtos.OrderContextDto buildOrderContext(Order order, LocalDate today) {
		orderLifecycleService.initializeOrderGraph(order);
		List<SupportDtos.OrderItemContextDto> itemDtos = new ArrayList<>();
		List<SupportDtos.OrderAllocationContextDto> allAllocations = new ArrayList<>();

		for (OrderItem item : order.getItems()) {
			ProductSku sku = item.getSku();
			Product product = sku.getProduct();
			List<SupportDtos.OrderAllocationContextDto> itemAllocs = new ArrayList<>();
			for (OrderBatchAllocation alloc : item.getAllocations()) {
				ProductBatch batch = alloc.getBatch();
				BatchStatus liveStatus = batchStatusResolver.resolveStatus(batch, sku, product, today);
				SupportDtos.OrderAllocationContextDto allocDto = new SupportDtos.OrderAllocationContextDto(
						alloc.getId(),
						batch.getId(),
						alloc.getBatchCodeSnapshot(),
						alloc.getExpiryDateSnapshot(),
						alloc.getAllocatedQty(),
						alloc.getStatus(),
						alloc.getStatus().getDisplayName(),
						liveStatus,
						liveStatus.getDisplayName(),
						batch.getQrToken(),
						"/admin/lo-hang?tab=batches&batchId=" + batch.getId(),
						"/truy-xuat/" + batch.getQrToken()
				);
				itemAllocs.add(allocDto);
				allAllocations.add(allocDto);
			}
			itemAllocs.sort(Comparator
					.comparing(SupportDtos.OrderAllocationContextDto::expiryDate, Comparator.nullsLast(Comparator.naturalOrder()))
					.thenComparing(SupportDtos.OrderAllocationContextDto::allocationId));
			itemDtos.add(new SupportDtos.OrderItemContextDto(
					item.getId(),
					item.getProductNameSnapshot(),
					item.getSkuCodeSnapshot(),
					item.getVariantNameSnapshot(),
					item.getDeliveryGroupSnapshot(),
					item.getQuantity(),
					item.getUnitPriceVnd(),
					item.getLineTotalVnd(),
					itemAllocs
			));
		}

		allAllocations.sort(Comparator
				.comparing(SupportDtos.OrderAllocationContextDto::expiryDate, Comparator.nullsLast(Comparator.naturalOrder()))
				.thenComparing(SupportDtos.OrderAllocationContextDto::allocationId));

		return new SupportDtos.OrderContextDto(
				order.getId(),
				order.getOrderCode(),
				order.getOrderStatus(),
				order.getOrderStatus().getDisplayName(),
				order.getPaymentMethod(),
				order.getPaymentStatus(),
				order.getPaymentStatus().getDisplayName(),
				order.getShipmentStatus(),
				order.getShipmentStatus().getDisplayName(),
				order.getDeliveryMode(),
				order.getTotalAmountVnd(),
				order.getCreatedAt(),
				"/admin/don-hang/" + order.getId(),
				itemDtos,
				allAllocations
		);
	}

	private SupportDtos.BatchContextDto buildBatchContext(ProductBatch batch, LocalDate today) {
		ProductSku sku = batch.getSku();
		Product product = sku.getProduct();
		BatchStatus liveStatus = batchStatusResolver.resolveStatus(batch, sku, product, today);
		return new SupportDtos.BatchContextDto(
				batch.getId(),
				batch.getBatchCode(),
				batch.getQrToken(),
				product.getName(),
				sku.getSkuCode(),
				sku.getVariantName(),
				product.getDeliveryGroup(),
				batch.getFarm().getName(),
				batch.getFarm().getProvince(),
				batch.getHarvestDate(),
				batch.getExpiryDate(),
				batch.getOnHandQty(),
				batch.getReservedQty(),
				batch.getFreeQty(),
				liveStatus,
				liveStatus.getDisplayName(),
				"/admin/lo-hang?tab=batches&batchId=" + batch.getId(),
				"/truy-xuat/" + batch.getQrToken()
		);
	}

	private SupportDtos.ProductContextDto buildProductContext(Product product) {
		String supplyFarmName = productSupplyService.getSupplyFarmLabel(product.getId());
		return new SupportDtos.ProductContextDto(
				product.getId(),
				product.getName(),
				product.getSlug(),
				product.getCategory().getName(),
				product.getDeliveryGroup(),
				product.getDeliveryGroup().getDisplayName(),
				product.getStatus(),
				product.getOrigin(),
				supplyFarmName,
				product.getPrimaryImageUrl(),
				"/san-pham/" + product.getSlug()
		);
	}

	private SupportDtos.ConversationSummaryDto toSummaryDto(SupportConversation conv) {
		User customer = conv.getCustomer();
		Order order = conv.getOrder();
		Product product = conv.getProduct();
		ProductBatch batch = conv.getBatch();
		return new SupportDtos.ConversationSummaryDto(
				conv.getId(),
				conv.getConversationCode(),
				customer.getId(),
				customer.getFullName(),
				customer.getEmail(),
				conv.getContextType(),
				order != null ? order.getId() : null,
				order != null ? order.getOrderCode() : null,
				product != null ? product.getId() : null,
				product != null ? product.getName() : null,
				product != null ? product.getSlug() : null,
				batch != null ? batch.getId() : null,
				batch != null ? batch.getBatchCode() : null,
				batch != null ? batch.getQrToken() : null,
				conv.getIssueCategory(),
				conv.getIssueCategory().getDisplayName(),
				conv.getStatus(),
				conv.getStatus().getDisplayName(),
				conv.getLastMessageId(),
				conv.getLastMessagePreview(),
				conv.getLastMessageAt(),
				conv.getLastAdminResponderName(),
				conv.getCustomerUnreadCount(),
				conv.getAdminUnreadCount(),
				conv.getCustomerLastReadMessageId(),
				conv.getAdminLastReadMessageId(),
				conv.isOfflineNoticeSent(),
				conv.getResolvedAt(),
				conv.getCreatedAt(),
				conv.getUpdatedAt()
		);
	}

	private SupportDtos.MessageDto toMessageDto(SupportMessage msg) {
		return new SupportDtos.MessageDto(
				msg.getId(),
				msg.getConversation().getId(),
				msg.getSenderUser() != null ? msg.getSenderUser().getId() : null,
				msg.getSenderRole(),
				msg.getSenderDisplayName(),
				msg.getMessageType(),
				msg.getContent(),
				msg.getAttachmentUrl(),
				msg.getAttachmentName(),
				msg.getClientMessageId(),
				msg.getCreatedAt()
		);
	}

	private void validateAttachment(Long conversationId, Long senderUserId, String attachmentUrl) {
		if (!matchesStoragePattern(attachmentUrl)) {
			throw new BusinessException("INVALID_ATTACHMENT", HttpStatus.BAD_REQUEST,
					"Đường dẫn hình ảnh đính kèm không hợp lệ");
		}
		boolean owned = supportAttachmentRepository.existsByConversationIdAndUploaderUserIdAndAttachmentUrl(
				conversationId, senderUserId, attachmentUrl);
		if (!owned) {
			throw new BusinessException("INVALID_ATTACHMENT", HttpStatus.BAD_REQUEST,
					"Hình ảnh đính kèm không thuộc hội thoại hoặc người gửi này");
		}
	}

	private boolean matchesStoragePattern(String url) {
		if (url == null || url.isBlank() || url.contains("..") || url.contains("\\")) {
			return false;
		}
		String lower = url.toLowerCase(Locale.ROOT);
		if (lower.startsWith("javascript:") || lower.startsWith("data:")) {
			return false;
		}
		for (int i = 0; i < url.length(); i++) {
			char c = url.charAt(i);
			if (c <= 0x20 || c == 0x7F) {
				return false;
			}
		}

		String mode = hybridProperties.getStorage() != null ? hybridProperties.getStorage().getMode() : "local";
		if ("cloudinary".equalsIgnoreCase(mode != null ? mode.trim() : "")) {
			String cloudName = hybridProperties.getStorage().getCloudinaryCloudName();
			if (cloudName == null || cloudName.isBlank()) {
				return false;
			}
			Pattern pattern = Pattern.compile("^https://res\\.cloudinary\\.com/" + Pattern.quote(cloudName.trim()) + "/.+$");
			return pattern.matcher(url).matches();
		}
		return LOCAL_ATTACHMENT_PATTERN.matcher(url).matches();
	}

	private SupportConversation findConversationOrThrow(Long conversationId) {
		if (conversationId == null) {
			throw new BusinessException("INVALID_CONVERSATION", HttpStatus.BAD_REQUEST, "Thiếu mã hội thoại");
		}
		return supportConversationRepository.findById(conversationId)
				.orElseThrow(() -> new BusinessException("CONVERSATION_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy hội thoại hỗ trợ"));
	}

	private User requireUser(Long userId) {
		if (userId == null) {
			throw new BusinessException("UNAUTHORIZED", HttpStatus.UNAUTHORIZED, "Vui lòng đăng nhập");
		}
		return userRepository.findById(userId)
				.orElseThrow(() -> new BusinessException("USER_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy người dùng"));
	}

	private void requireConversationAccess(SupportConversation conv, Long actorUserId, Role actorRole) {
		if (actorUserId == null || actorRole == null) {
			throw new BusinessException("UNAUTHORIZED", HttpStatus.UNAUTHORIZED, "Vui lòng đăng nhập");
		}
		if (actorRole != Role.ROLE_ADMIN && !conv.getCustomer().getId().equals(actorUserId)) {
			throw new BusinessException("FORBIDDEN", HttpStatus.FORBIDDEN,
					"Bạn không có quyền truy cập hội thoại này");
		}
	}

	private static Long monotonicMax(Long current, Long requested, Long maxAllowed) {
		if (requested == null || requested <= 0L || maxAllowed == null) {
			return current;
		}
		long clamped = Math.min(requested, maxAllowed);
		if (current == null) {
			return clamped;
		}
		return Math.max(current, clamped);
	}

	private static int normalizePageSize(int size) {
		if (size <= 0) {
			return DEFAULT_PAGE_SIZE;
		}
		return Math.min(size, MAX_PAGE_SIZE);
	}

	private static String shortRandomHex(int length) {
		return UUID.randomUUID().toString().replace("-", "").substring(0, length).toUpperCase(Locale.ROOT);
	}

	private static String trimToNull(String raw) {
		if (raw == null) {
			return null;
		}
		String trimmed = raw.trim();
		return trimmed.isEmpty() ? null : trimmed;
	}

	private static String truncate(String raw, int maxLength) {
		if (raw == null || raw.length() <= maxLength) {
			return raw;
		}
		return raw.substring(0, maxLength);
	}
}
