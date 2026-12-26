package iostar.vn.support;

import iostar.vn.auth.CustomUserDetails;
import iostar.vn.common.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.messaging.handler.annotation.MessageExceptionHandler;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.annotation.SendToUser;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;

import java.security.Principal;

@Controller
@RequiredArgsConstructor
public class SupportStompController {

	private static final String CUSTOMER_QUEUE = "/queue/support";
	private static final String ADMIN_TOPIC = "/topic/admin/support";

	private final SupportChatService supportChatService;
	private final SimpMessagingTemplate messagingTemplate;

	@MessageMapping("/support/send")
	public void handleSend(SupportDtos.SendMessageCommand cmd, Principal principal) {
		CustomUserDetails user = requirePrincipal(principal);
		SupportDtos.MessageDispatchResult result = supportChatService.sendMessage(
				user.getId(), user.getRole(), cmd);
		if (result.duplicate()) {
			return;
		}
		messagingTemplate.convertAndSendToUser(
				result.customerEmail(),
				CUSTOMER_QUEUE,
				new SupportDtos.CustomerStompEvent(
						"MESSAGE_CREATED",
						result.conversation(),
						result.message(),
						result.systemNotice(),
						result.customerTotalUnread()
				)
		);
		messagingTemplate.convertAndSend(
				ADMIN_TOPIC,
				new SupportDtos.AdminStompEvent(
						"MESSAGE_CREATED",
						result.conversation(),
						result.message(),
						result.systemNotice(),
						result.adminTotalUnread()
				)
		);
	}

	@MessageMapping("/support/read")
	public void handleRead(SupportDtos.MarkReadCommand cmd, Principal principal) {
		CustomUserDetails user = requirePrincipal(principal);
		if (cmd == null) {
			throw new BusinessException("INVALID_CONVERSATION", HttpStatus.BAD_REQUEST, "Thiếu mã hội thoại");
		}
		SupportDtos.ReadSyncResult result = supportChatService.markRead(
				user.getId(), user.getRole(), cmd.conversationId(), cmd.lastReadMessageId());
		messagingTemplate.convertAndSendToUser(
				result.customerEmail(),
				CUSTOMER_QUEUE,
				new SupportDtos.CustomerStompEvent(
						"READ_SYNC",
						result.conversation(),
						null,
						null,
						result.customerTotalUnread()
				)
		);
		messagingTemplate.convertAndSend(
				ADMIN_TOPIC,
				new SupportDtos.AdminStompEvent(
						"READ_SYNC",
						result.conversation(),
						null,
						null,
						result.adminTotalUnread()
				)
		);
	}

	@MessageExceptionHandler(BusinessException.class)
	@SendToUser("/queue/support/errors")
	public SupportDtos.StompErrorPayload handleBusinessException(BusinessException ex) {
		return new SupportDtos.StompErrorPayload(ex.getCode(), ex.getMessage(), null);
	}

	private static CustomUserDetails requirePrincipal(Principal principal) {
		if (principal instanceof Authentication auth && auth.getPrincipal() instanceof CustomUserDetails details) {
			return details;
		}
		throw new BusinessException("UNAUTHORIZED", HttpStatus.UNAUTHORIZED, "Vui lòng đăng nhập");
	}
}
