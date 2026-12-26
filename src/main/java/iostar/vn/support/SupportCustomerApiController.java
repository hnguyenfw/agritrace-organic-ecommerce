package iostar.vn.support;

import iostar.vn.auth.CustomUserDetails;
import iostar.vn.auth.Role;
import iostar.vn.common.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/support")
@PreAuthorize("isAuthenticated()")
@RequiredArgsConstructor
public class SupportCustomerApiController {

	private static final String ADMIN_TOPIC = "/topic/admin/support";

	private final SupportChatService supportChatService;
	private final SimpMessagingTemplate messagingTemplate;

	@GetMapping("/bootstrap")
	public ApiResponse<SupportDtos.CustomerBootstrapResponse> bootstrap(
			@AuthenticationPrincipal CustomUserDetails user
	) {
		return ApiResponse.ok(supportChatService.getCustomerBootstrap(user.getId()));
	}

	@PostMapping("/conversations")
	public ApiResponse<SupportDtos.ConversationSummaryDto> openConversation(
			@RequestBody SupportDtos.OpenConversationRequest request,
			@AuthenticationPrincipal CustomUserDetails user
	) {
		SupportDtos.OpenConversationResult result = supportChatService.openOrReuseConversation(user.getId(), request);
		if (!result.reused()) {
			messagingTemplate.convertAndSend(
					ADMIN_TOPIC,
					new SupportDtos.AdminStompEvent(
							"CONVERSATION_CREATED",
							result.conversation(),
							null,
							null,
							result.adminTotalUnread()
					)
			);
		}
		return ApiResponse.ok(result.conversation());
	}

	@GetMapping("/conversations")
	public ApiResponse<SupportDtos.ConversationPageResponse> listConversations(
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size,
			@AuthenticationPrincipal CustomUserDetails user
	) {
		return ApiResponse.ok(supportChatService.getCustomerConversations(user.getId(), page, size));
	}

	@GetMapping("/conversations/{id}/messages")
	public ApiResponse<SupportDtos.MessagePageResponse> getMessages(
			@PathVariable Long id,
			@RequestParam(required = false) Long beforeId,
			@RequestParam(required = false) Long afterId,
			@RequestParam(defaultValue = "30") int limit,
			@AuthenticationPrincipal CustomUserDetails user
	) {
		return ApiResponse.ok(supportChatService.getMessages(
				user.getId(), Role.ROLE_USER, id, beforeId, afterId, limit));
	}

	@PostMapping(value = "/conversations/{id}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public ApiResponse<SupportDtos.AttachmentResponse> uploadAttachment(
			@PathVariable Long id,
			@RequestParam("file") MultipartFile file,
			@AuthenticationPrincipal CustomUserDetails user
	) {
		return ApiResponse.ok(supportChatService.uploadAttachment(
				user.getId(), Role.ROLE_USER, id, file));
	}
}
