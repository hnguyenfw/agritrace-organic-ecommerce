package iostar.vn.loyalty;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface SocialShareRewardRepository extends JpaRepository<SocialShareReward, Long> {

	boolean existsByUserIdAndTargetTypeAndTargetSlugAndPlatform(
			Long userId,
			String targetType,
			String targetSlug,
			String platform
	);

	long countByUserIdAndCreatedAtAfter(Long userId, LocalDateTime since);

	List<SocialShareReward> findTop10ByUserIdOrderByCreatedAtDesc(Long userId);
}
