package iostar.vn.loyalty;

import iostar.vn.auth.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(
		name = "social_share_rewards",
		indexes = {
				@Index(name = "idx_share_user_created", columnList = "user_id, created_at"),
				@Index(name = "idx_share_user_target", columnList = "user_id, target_type, target_slug, platform")
		}
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SocialShareReward {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	private User user;

	@Column(name = "platform", nullable = false, length = 24)
	private String platform;

	@Column(name = "target_type", nullable = false, length = 24)
	private String targetType;

	@Column(name = "target_slug", nullable = false, length = 180)
	private String targetSlug;

	@Column(name = "points_awarded", nullable = false)
	private long pointsAwarded;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;
}
