package iostar.vn.loyalty;

import iostar.vn.auth.User;
import iostar.vn.auth.UserRepository;
import iostar.vn.common.AuditService;
import iostar.vn.common.AuditSeverity;
import iostar.vn.common.BusinessException;
import iostar.vn.voucher.Voucher;
import iostar.vn.voucher.VoucherDiscountType;
import iostar.vn.voucher.VoucherRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class SocialShareService {

	public static final long POINTS_PER_SHARE = 10L;
	public static final int MAX_REWARDED_SHARES_PER_DAY = 5;

	private static final Set<String> ALLOWED_PLATFORMS = Set.of("FACEBOOK", "ZALO", "COPY_LINK", "X");
	private static final Set<String> ALLOWED_TARGET_TYPES = Set.of("PRODUCT", "BLOG");
	private static final SecureRandom RANDOM = new SecureRandom();
	private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

	private final SocialShareRewardRepository rewardRepository;
	private final UserRepository userRepository;
	private final VoucherRepository voucherRepository;
	private final AuditService auditService;
	private final Clock clock;

	public record ShareRewardResult(
			boolean awarded,
			long pointsAwarded,
			long totalPoints,
			String message
	) {
	}

	@Transactional
	public ShareRewardResult recordShare(Long userId, String rawPlatform, String rawTargetType, String rawTargetSlug) {
		if (userId == null) {
			return new ShareRewardResult(false, 0L, 0L,
					"Đã chia sẻ! Đăng nhập để tích +10 điểm thưởng cho mỗi lượt chia sẻ.");
		}
		String platform = rawPlatform != null ? rawPlatform.trim().toUpperCase(Locale.ROOT) : "";
		String targetType = rawTargetType != null ? rawTargetType.trim().toUpperCase(Locale.ROOT) : "";
		String targetSlug = rawTargetSlug != null ? rawTargetSlug.trim() : "";

		if (!ALLOWED_PLATFORMS.contains(platform) || !ALLOWED_TARGET_TYPES.contains(targetType) || targetSlug.isEmpty()) {
			throw new BusinessException("INVALID_SHARE_REQUEST", HttpStatus.BAD_REQUEST,
					"Thông tin chia sẻ không hợp lệ");
		}

		User user = userRepository.findById(userId)
				.orElseThrow(() -> new BusinessException("USER_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy tài khoản"));

		if (rewardRepository.existsByUserIdAndTargetTypeAndTargetSlugAndPlatform(
				userId, targetType, targetSlug, platform)) {
			return new ShareRewardResult(false, 0L, user.getRewardPoints(),
					"Đã chia sẻ! Bạn đã nhận điểm cho mục này trên " + platform + " (tổng: " + user.getRewardPoints() + " điểm).");
		}

		LocalDateTime now = LocalDateTime.now(clock);
		LocalDateTime startOfDay = LocalDate.now(clock).atStartOfDay();
		long todayCount = rewardRepository.countByUserIdAndCreatedAtAfter(userId, startOfDay);
		if (todayCount >= MAX_REWARDED_SHARES_PER_DAY) {
			return new ShareRewardResult(false, 0L, user.getRewardPoints(),
					"Đã chia sẻ! Bạn đã đạt giới hạn " + MAX_REWARDED_SHARES_PER_DAY + " lượt tích điểm trong hôm nay.");
		}

		user.setRewardPoints(user.getRewardPoints() + POINTS_PER_SHARE);
		user.setUpdatedAt(now);
		userRepository.save(user);

		rewardRepository.save(SocialShareReward.builder()
				.user(user)
				.platform(platform)
				.targetType(targetType)
				.targetSlug(targetSlug)
				.pointsAwarded(POINTS_PER_SHARE)
				.createdAt(now)
				.build());

		auditService.record(userId, user.getEmail(), "LOYALTY", "SOCIAL_SHARE_REWARD",
				targetType + ":" + targetSlug, AuditSeverity.INFO,
				"platform=" + platform + "; +" + POINTS_PER_SHARE + " pts");

		return new ShareRewardResult(true, POINTS_PER_SHARE, user.getRewardPoints(),
				"Chia sẻ thành công! +" + POINTS_PER_SHARE + " điểm thưởng (Tổng: " + user.getRewardPoints() + " điểm).");
	}

	@Transactional
	public Voucher redeemPointsForVoucher(Long userId, String tier) {
		long costPoints;
		long discountVnd;
		long minSubtotalVnd;
		if ("TIER_35K".equalsIgnoreCase(tier)) {
			costPoints = 100L;
			discountVnd = 35_000L;
			minSubtotalVnd = 100_000L;
		} else {
			costPoints = 50L;
			discountVnd = 15_000L;
			minSubtotalVnd = 50_000L;
		}

		User user = userRepository.findById(userId)
				.orElseThrow(() -> new BusinessException("USER_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy tài khoản"));
		if (user.getRewardPoints() < costPoints) {
			throw new BusinessException("INSUFFICIENT_REWARD_POINTS", HttpStatus.BAD_REQUEST,
					"Bạn cần tối thiểu " + costPoints + " điểm để đổi Voucher này (hiện có "
							+ user.getRewardPoints() + " điểm)");
		}

		LocalDateTime now = LocalDateTime.now(clock);
		user.setRewardPoints(user.getRewardPoints() - costPoints);
		user.setUpdatedAt(now);
		userRepository.save(user);

		String code = generateUniqueVoucherCode();
		Voucher voucher = voucherRepository.save(Voucher.builder()
				.code(code)
				.description("Đổi từ " + costPoints + " điểm thưởng thành viên (" + user.getEmail() + ")")
				.discountType(VoucherDiscountType.FIXED)
				.discountValue(discountVnd)
				.minSubtotalVnd(minSubtotalVnd)
				.totalQuota(1)
				.usedCount(0)
				.maxPerUser(1)
				.startAt(now.minusMinutes(1))
				.endAt(now.plusDays(30))
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());

		auditService.record(userId, user.getEmail(), "LOYALTY", "REDEEM_POINTS_VOUCHER",
				"voucher:" + voucher.getCode(), AuditSeverity.INFO,
				"Đổi " + costPoints + " điểm lấy mã " + voucher.getCode() + " (-" + discountVnd + "đ)");
		return voucher;
	}

	private String generateUniqueVoucherCode() {
		for (int attempt = 0; attempt < 10; attempt++) {
			StringBuilder sb = new StringBuilder("PTS-");
			for (int i = 0; i < 6; i++) {
				sb.append(CODE_CHARS.charAt(RANDOM.nextInt(CODE_CHARS.length())));
			}
			String candidate = sb.toString();
			if (!voucherRepository.existsByCodeIgnoreCase(candidate)) {
				return candidate;
			}
		}
		return "PTS-" + System.currentTimeMillis();
	}

	@Transactional(readOnly = true)
	public List<SocialShareReward> recentRewards(Long userId) {
		if (userId == null) {
			return List.of();
		}
		return rewardRepository.findTop10ByUserIdOrderByCreatedAtDesc(userId);
	}
}
