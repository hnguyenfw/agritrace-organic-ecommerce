package iostar.vn.auth;

import iostar.vn.common.AuditService;
import iostar.vn.common.AuditSeverity;
import iostar.vn.common.BusinessException;
import iostar.vn.config.HybridProperties;
import iostar.vn.mail.MailService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class AuthService {

	private static final int RESET_TOKEN_EXPIRY_MINUTES = 30;
	private static final int MIN_PASSWORD_LENGTH = 6;
	private static final SecureRandom SECURE_RANDOM = new SecureRandom();

	private final UserRepository userRepository;
	private final PasswordResetTokenRepository passwordResetTokenRepository;
	private final PasswordEncoder passwordEncoder;
	private final AuditService auditService;
	private final MailService mailService;
	private final HybridProperties hybridProperties;
	private final Clock clock;
	private final ApplicationEventPublisher eventPublisher;

	@Transactional
	public User register(String fullName, String email, String password, String confirmPassword) {
		String safeName = requireNonBlank(fullName, "INVALID_FULL_NAME", "Họ tên không được để trống");
		String normalizedEmail = requireValidEmail(email);
		requireValidPassword(password);
		if (confirmPassword == null || !password.equals(confirmPassword)) {
			throw new BusinessException("PASSWORD_MISMATCH", HttpStatus.BAD_REQUEST,
					"Mật khẩu xác nhận không khớp");
		}
		if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
			throw new BusinessException("EMAIL_EXISTS", HttpStatus.CONFLICT,
					"Email này đã được đăng ký");
		}

		LocalDateTime now = LocalDateTime.now(clock);
		User user = User.builder()
				.fullName(safeName)
				.email(normalizedEmail)
				.passwordHash(passwordEncoder.encode(password))
				.role(Role.ROLE_USER)
				.locked(false)
				.sessionVersion(1)
				.createdAt(now)
				.updatedAt(now)
				.build();
		User saved = userRepository.save(user);

		auditService.record(
				saved.getId(),
				saved.getEmail(),
				"AUTH",
				"REGISTER",
				"user:" + saved.getId(),
				AuditSeverity.INFO,
				"Đăng ký tài khoản khách hàng mới"
		);
		return saved;
	}

	@Transactional
	public void changePassword(Long userId, String currentPassword, String newPassword) {
		User user = findUserOrThrow(userId);
		if (currentPassword == null || !passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
			throw new BusinessException("INVALID_CURRENT_PASSWORD", HttpStatus.BAD_REQUEST,
					"Mật khẩu hiện tại không chính xác");
		}
		requireValidPassword(newPassword);

		LocalDateTime now = LocalDateTime.now(clock);
		user.setPasswordHash(passwordEncoder.encode(newPassword));
		user.setSessionVersion(user.getSessionVersion() + 1);
		user.setUpdatedAt(now);
		userRepository.save(user);

		auditService.record(
				user.getId(),
				user.getEmail(),
				"AUTH",
				"CHANGE_PASSWORD",
				"user:" + user.getId(),
				AuditSeverity.INFO,
				"Đổi mật khẩu thành công (session_version tăng lên " + user.getSessionVersion() + ")"
		);
		eventPublisher.publishEvent(new UserSessionRevokedEvent(user.getId()));
	}

	@Transactional
	public User updateProfile(Long userId, String fullName, String phone) {
		User user = findUserOrThrow(userId);
		String safeName = requireNonBlank(fullName, "INVALID_FULL_NAME", "Họ tên không được để trống");
		String safePhone = phone != null && !phone.isBlank() ? phone.trim() : null;

		user.setFullName(safeName);
		user.setPhone(safePhone);
		user.setUpdatedAt(LocalDateTime.now(clock));
		User saved = userRepository.save(user);

		auditService.record(
				saved.getId(),
				saved.getEmail(),
				"AUTH",
				"UPDATE_PROFILE",
				"user:" + saved.getId(),
				AuditSeverity.INFO,
				"Cập nhật thông tin hồ sơ"
		);
		return saved;
	}

	@Transactional
	public Optional<String> createPasswordResetToken(String email) {
		String normalizedEmail = normalizeEmail(email);
		if (normalizedEmail.isEmpty()) {
			return Optional.empty();
		}
		Optional<User> userOpt = userRepository.findByEmailIgnoreCase(normalizedEmail);
		if (userOpt.isEmpty()) {
			return Optional.empty();
		}
		User user = userOpt.get();
		LocalDateTime now = LocalDateTime.now(clock);

		// Invalidate previous unused tokens for this user
		List<PasswordResetToken> previousTokens = passwordResetTokenRepository.findByUserIdAndUsedAtIsNull(user.getId());
		for (PasswordResetToken prev : previousTokens) {
			prev.setUsedAt(now);
		}
		if (!previousTokens.isEmpty()) {
			passwordResetTokenRepository.saveAll(previousTokens);
		}

		String rawToken = generateRawToken();
		String tokenHash = sha256Hex(rawToken);
		PasswordResetToken entity = PasswordResetToken.builder()
				.user(user)
				.tokenHash(tokenHash)
				.expiresAt(now.plusMinutes(RESET_TOKEN_EXPIRY_MINUTES))
				.createdAt(now)
				.build();
		passwordResetTokenRepository.save(entity);

		String baseUrl = hybridProperties.getBaseUrl().replaceAll("/+$", "");
		String resetLink = baseUrl + "/dat-lai-mat-khau?token=" + rawToken;
		String subject = "AgriTrace - Đặt lại mật khẩu";
		String body = "Xin chào " + user.getFullName() + ",\n\n"
				+ "Vui lòng nhấn vào liên kết sau để đặt lại mật khẩu (hiệu lực 30 phút):\n"
				+ resetLink + "\n\n"
				+ "Nếu bạn không yêu cầu thao tác này, vui lòng bỏ qua email.";
		mailService.send(user.getEmail(), subject, body);

		auditService.record(
				user.getId(),
				user.getEmail(),
				"AUTH",
				"PASSWORD_RESET_REQUEST",
				"user:" + user.getId(),
				AuditSeverity.INFO,
				"Tạo mã đặt lại mật khẩu (hiệu lực 30 phút)"
		);
		return Optional.of(rawToken);
	}

	@Transactional
	public void resetPassword(String rawToken, String newPassword) {
		String trimmedToken = requireNonBlank(rawToken, "INVALID_RESET_TOKEN", "Mã đặt lại mật khẩu không hợp lệ");
		requireValidPassword(newPassword);

		String tokenHash = sha256Hex(trimmedToken);
		PasswordResetToken resetToken = passwordResetTokenRepository.findByTokenHash(tokenHash)
				.orElseThrow(() -> new BusinessException("INVALID_RESET_TOKEN", HttpStatus.BAD_REQUEST,
						"Mã đặt lại mật khẩu không tồn tại hoặc không hợp lệ"));

		if (resetToken.isUsed()) {
			throw new BusinessException("RESET_TOKEN_USED", HttpStatus.BAD_REQUEST,
					"Mã đặt lại mật khẩu đã được sử dụng");
		}
		LocalDateTime now = LocalDateTime.now(clock);
		if (resetToken.getExpiresAt().isBefore(now)) {
			throw new BusinessException("RESET_TOKEN_EXPIRED", HttpStatus.BAD_REQUEST,
					"Mã đặt lại mật khẩu đã hết hạn");
		}

		resetToken.setUsedAt(now);
		passwordResetTokenRepository.save(resetToken);

		User user = resetToken.getUser();
		user.setPasswordHash(passwordEncoder.encode(newPassword));
		user.setSessionVersion(user.getSessionVersion() + 1);
		user.setUpdatedAt(now);
		userRepository.save(user);

		auditService.record(
				user.getId(),
				user.getEmail(),
				"AUTH",
				"PASSWORD_RESET_COMPLETE",
				"user:" + user.getId(),
				AuditSeverity.INFO,
				"Đặt lại mật khẩu thành công (session_version tăng lên " + user.getSessionVersion() + ")"
		);
		eventPublisher.publishEvent(new UserSessionRevokedEvent(user.getId()));
	}

	@Transactional
	public User setUserLocked(Long targetUserId, boolean locked, Long actorUserId, String actorEmail) {
		User target = findUserOrThrow(targetUserId);
		if (locked && targetUserId.equals(actorUserId)) {
			throw new BusinessException("CANNOT_LOCK_SELF", HttpStatus.BAD_REQUEST,
					"Không thể tự khóa tài khoản đang đăng nhập");
		}

		boolean changed = target.isLocked() != locked;
		target.setLocked(locked);
		if (changed) {
			target.setSessionVersion(target.getSessionVersion() + 1);
		}
		target.setUpdatedAt(LocalDateTime.now(clock));
		User saved = userRepository.save(target);

		auditService.record(
				actorUserId,
				actorEmail,
				"AUTH",
				locked ? "LOCK_USER" : "UNLOCK_USER",
				"user:" + saved.getId(),
				locked ? AuditSeverity.WARNING : AuditSeverity.INFO,
				(locked ? "Khóa tài khoản " : "Mở khóa tài khoản ") + saved.getEmail()
						+ " (session_version=" + saved.getSessionVersion() + ")"
		);
		if (locked && changed) {
			eventPublisher.publishEvent(new UserSessionRevokedEvent(saved.getId()));
		}
		return saved;
	}

	@Transactional
	public User changeUserRole(Long targetUserId, Role role, Long actorUserId, String actorEmail) {
		if (role == null) {
			throw new BusinessException("INVALID_ROLE", HttpStatus.BAD_REQUEST, "Vai trò không hợp lệ");
		}
		User target = findUserOrThrow(targetUserId);
		if (targetUserId.equals(actorUserId) && role != Role.ROLE_ADMIN) {
			throw new BusinessException("CANNOT_DEMOTE_SELF", HttpStatus.BAD_REQUEST,
					"Không thể tự hạ quyền tài khoản quản trị đang đăng nhập");
		}

		Role oldRole = target.getRole();
		if (oldRole != role) {
			target.setRole(role);
			target.setSessionVersion(target.getSessionVersion() + 1);
			target.setUpdatedAt(LocalDateTime.now(clock));
			target = userRepository.save(target);

			auditService.record(
					actorUserId,
					actorEmail,
					"AUTH",
					"CHANGE_ROLE",
					"user:" + target.getId(),
					AuditSeverity.WARNING,
					"Đổi vai trò " + target.getEmail() + ": " + oldRole + " -> " + role
							+ " (session_version=" + target.getSessionVersion() + ")"
			);
			eventPublisher.publishEvent(new UserSessionRevokedEvent(target.getId()));
		}
		return target;
	}

	@Transactional
	public User createAdminUser(String fullName, String email, String password, Long actorUserId, String actorEmail) {
		String safeName = requireNonBlank(fullName, "INVALID_FULL_NAME", "Họ tên không được để trống");
		String normalizedEmail = requireValidEmail(email);
		requireValidPassword(password);
		if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
			throw new BusinessException("EMAIL_EXISTS", HttpStatus.CONFLICT,
					"Email này đã tồn tại trong hệ thống");
		}

		LocalDateTime now = LocalDateTime.now(clock);
		User admin = User.builder()
				.fullName(safeName)
				.email(normalizedEmail)
				.passwordHash(passwordEncoder.encode(password))
				.role(Role.ROLE_ADMIN)
				.locked(false)
				.sessionVersion(1)
				.createdAt(now)
				.updatedAt(now)
				.build();
		User saved = userRepository.save(admin);

		auditService.record(
				actorUserId,
				actorEmail,
				"AUTH",
				"CREATE_ADMIN",
				"user:" + saved.getId(),
				AuditSeverity.WARNING,
				"Tạo tài khoản quản trị mới: " + saved.getEmail()
		);
		return saved;
	}

	private User findUserOrThrow(Long userId) {
		if (userId == null) {
			throw new BusinessException("USER_NOT_FOUND", HttpStatus.NOT_FOUND, "Không tìm thấy người dùng");
		}
		return userRepository.findById(userId)
				.orElseThrow(() -> new BusinessException("USER_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy người dùng: " + userId));
	}

	public static String normalizeEmail(String email) {
		return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
	}

	public static String sha256Hex(String value) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(hash);
		} catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("SHA-256 algorithm not available", ex);
		}
	}

	private static String generateRawToken() {
		byte[] bytes = new byte[32];
		SECURE_RANDOM.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	private static String requireNonBlank(String value, String code, String message) {
		if (value == null || value.isBlank()) {
			throw new BusinessException(code, HttpStatus.BAD_REQUEST, message);
		}
		return value.trim();
	}

	private static String requireValidEmail(String email) {
		String normalized = normalizeEmail(email);
		if (normalized.isEmpty() || !normalized.contains("@") || !normalized.contains(".")) {
			throw new BusinessException("INVALID_EMAIL", HttpStatus.BAD_REQUEST,
					"Địa chỉ email không hợp lệ");
		}
		return normalized;
	}

	private static void requireValidPassword(String password) {
		if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
			throw new BusinessException("WEAK_PASSWORD", HttpStatus.BAD_REQUEST,
					"Mật khẩu phải có ít nhất " + MIN_PASSWORD_LENGTH + " ký tự");
		}
	}
}
