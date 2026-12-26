package iostar.vn.support;

import iostar.vn.auth.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(
		name = "support_messages",
		uniqueConstraints = {
				@UniqueConstraint(name = "uk_support_msg_conv_client_id", columnNames = { "conversation_id", "client_message_id" })
		},
		indexes = {
				@Index(name = "idx_support_msg_conv_id", columnList = "conversation_id, id")
		}
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SupportMessage {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "conversation_id", nullable = false)
	private SupportConversation conversation;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "sender_user_id")
	private User senderUser;

	@Enumerated(EnumType.STRING)
	@Column(name = "sender_role", nullable = false, length = 20)
	private SupportSenderRole senderRole;

	@Column(name = "sender_display_name", nullable = false, length = 120)
	private String senderDisplayName;

	@Enumerated(EnumType.STRING)
	@Column(name = "message_type", nullable = false, length = 20)
	private SupportMessageType messageType;

	@Column(name = "content", length = 2000)
	private String content;

	@Column(name = "attachment_url", length = 500)
	private String attachmentUrl;

	@Column(name = "attachment_name", length = 255)
	private String attachmentName;

	@Column(name = "client_message_id", length = 64)
	private String clientMessageId;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;
}
