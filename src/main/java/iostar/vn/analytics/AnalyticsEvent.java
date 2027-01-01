package iostar.vn.analytics;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(
		name = "analytics_events",
		indexes = {
				@Index(name = "idx_analytics_type_created", columnList = "event_type, created_at"),
				@Index(name = "idx_analytics_session_created", columnList = "session_id, created_at"),
				@Index(name = "idx_analytics_order_type", columnList = "order_id, event_type"),
				@Index(name = "idx_analytics_utm_created", columnList = "utm_source, created_at")
		}
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AnalyticsEvent {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Enumerated(EnumType.STRING)
	@Column(name = "event_type", nullable = false, length = 24)
	private AnalyticsEventType eventType;

	@Column(name = "session_id", nullable = false, length = 64)
	private String sessionId;

	@Column(name = "user_id")
	private Long userId;

	@Column(name = "product_id")
	private Long productId;

	@Column(name = "order_id")
	private Long orderId;

	@Column(name = "page_path", length = 255)
	private String pagePath;

	@Column(name = "utm_source", nullable = false, length = 80)
	@Builder.Default
	private String utmSource = "direct";

	@Column(name = "utm_medium", nullable = false, length = 80)
	@Builder.Default
	private String utmMedium = "none";

	@Column(name = "utm_campaign", length = 120)
	private String utmCampaign;

	@Column(name = "referrer", length = 255)
	private String referrer;

	@Column(name = "device_type", nullable = false, length = 20)
	@Builder.Default
	private String deviceType = "DESKTOP";

	@Column(name = "is_simulated", nullable = false)
	@Builder.Default
	private boolean simulated = false;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;
}
