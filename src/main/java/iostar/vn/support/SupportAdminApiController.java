package iostar.vn.support;

import iostar.vn.auth.CustomUserDetails;
import iostar.vn.common.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.messaging.simp.SimpMessagingTemplate;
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
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/admin/support")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class SupportAdminApiController {

	private static final String CUSTOMER_QUEUE = "/queue/support";
	private static final String ADMIN_TOPIC = "/topic/admin/support";

	private final SupportChatService supportChatService;
	private final SimpMessagingTemplate messagingTemplate;

	public record UpdateStatusRequest(SupportConversationStatus status) {
	}

	public record UpdateCategoryRequest(SupportIssueCategory issueCategory) {
	}

	@GetMapping("/conversations")
	public ApiResponse<SupportDtos.AdminInboxPageResponse> listConversations(
			@RequestParam(required = false) SupportConversationStatus status,
			@RequestParam(required = false) SupportIssueCategory issueCategory,
			@RequestParam(required = false) SupportIssueCategory category,
			@RequestParam(required = false) String q,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size
	) {
		SupportIssueCategory effectiveCategory = issueCategory != null ? issueCategory : category;
		return ApiResponse.ok(supportChatService.getAdminConversations(status, effectiveCategory, q, page, size));
	}

	@GetMapping("/conversations/{id}")
	public ApiResponse<SupportDtos.AdminConversationDetailResponse> getConversationDetail(
			@PathVariable Long id
	) {
		return ApiResponse.ok(supportChatService.getAdminConversationDetail(id));
	}

	@GetMapping("/conversations/{id}/messages")
	public ApiResponse<SupportDtos.MessagePageResponse> getMessages(
			@PathVariable Long id,
			@RequestParam(required = false) Long beforeId,
			@RequestParam(required = false) Long afterId,
			@RequestParam(defaultValue = "30") int limit,
			@AuthenticationPrincipal CustomUserDetails admin
	) {
		return ApiResponse.ok(supportChatService.getMessages(
				admin.getId(), admin.getRole(), id, beforeId, afterId, limit));
	}

	@PatchMapping("/conversations/{id}/status")
	public ApiResponse<SupportDtos.ConversationSummaryDto> updateStatus(
			@PathVariable Long id,
			@RequestBody UpdateStatusRequest request,
			@AuthenticationPrincipal CustomUserDetails admin
	) {
		SupportDtos.ConversationUpdatedResult result = supportChatService.updateStatus(
				admin.getId(), admin.getEmail(), id, request != null ? request.status() : null);
		messagingTemplate.convertAndSendToUser(
				result.customerEmail(),
				CUSTOMER_QUEUE,
				new SupportDtos.CustomerStompEvent(
						"CONVERSATION_UPDATED",
						result.conversation(),
						null,
						null,
						result.customerTotalUnread()
				)
		);
		messagingTemplate.convertAndSend(
				ADMIN_TOPIC,
				new SupportDtos.AdminStompEvent(
						"CONVERSATION_UPDATED",
						result.conversation(),
						null,
						null,
						result.adminTotalUnread()
				)
		);
		return ApiResponse.ok(result.conversation());
	}

	@PatchMapping("/conversations/{id}/category")
	public ApiResponse<SupportDtos.ConversationSummaryDto> updateIssueCategory(
			@PathVariable Long id,
			@RequestBody UpdateCategoryRequest request,
			@AuthenticationPrincipal CustomUserDetails admin
	) {
		SupportDtos.ConversationUpdatedResult result = supportChatService.updateIssueCategory(
				admin.getId(), admin.getEmail(), id, request != null ? request.issueCategory() : null);
		messagingTemplate.convertAndSend(
				ADMIN_TOPIC,
				new SupportDtos.AdminStompEvent(
						"CONVERSATION_UPDATED",
						result.conversation(),
						null,
						null,
						result.adminTotalUnread()
				)
		);
		return ApiResponse.ok(result.conversation());
	}

	@GetMapping("/canned-replies")
	public ApiResponse<List<SupportDtos.CannedReplyDto>> getCannedReplies() {
		return ApiResponse.ok(supportChatService.getCannedReplies());
	}

	@PostMapping(value = "/conversations/{id}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public ApiResponse<SupportDtos.AttachmentResponse> uploadAttachment(
			@PathVariable Long id,
			@RequestParam("file") MultipartFile file,
			@AuthenticationPrincipal CustomUserDetails admin
	) {
		return ApiResponse.ok(supportChatService.uploadAttachment(
				admin.getId(), admin.getRole(), id, file));
	}
}
