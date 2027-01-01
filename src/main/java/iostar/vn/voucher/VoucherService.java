package iostar.vn.voucher;

import iostar.vn.common.BusinessException;
import iostar.vn.order.Order;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class VoucherService {

	private static final Set<VoucherUsageStatus> ACTIVE_USAGE_STATUSES =
			EnumSet.of(VoucherUsageStatus.RESERVED, VoucherUsageStatus.USED);

	private final VoucherRepository voucherRepository;
	private final VoucherUsageRepository voucherUsageRepository;
	private final Clock clock;

	public record VoucherPreview(
			String code,
			String description,
			VoucherDiscountType discountType,
			long discountValue,
			Long maxDiscountVnd,
			long minSubtotalVnd,
			long discountVnd,
			long subtotalAfterDiscountVnd
	) {
	}

	public record AvailableVoucherItem(
			String code,
			String description,
			VoucherDiscountType discountType,
			long discountValue,
			Long maxDiscountVnd,
			long minSubtotalVnd,
			int remainingQuota,
			LocalDateTime endAt
	) {
	}

	@Transactional(readOnly = true)
	public List<AvailableVoucherItem> listAvailableForStorefront() {
		LocalDateTime now = LocalDateTime.now(clock);
		return voucherRepository.findAllCurrentlyAvailable(now).stream()
				.map(v -> new AvailableVoucherItem(
						v.getCode(),
						v.getDescription(),
						v.getDiscountType(),
						v.getDiscountValue(),
						v.getMaxDiscountVnd(),
						v.getMinSubtotalVnd(),
						Math.max(0, v.getTotalQuota() - v.getUsedCount()),
						v.getEndAt()
				))
				.toList();
	}

	@Transactional(readOnly = true)
	public VoucherPreview preview(Long userId, String rawCode, long subtotalVnd) {
		String code = normalizeCode(rawCode);
		Voucher voucher = voucherRepository.findByCodeIgnoreCase(code)
				.orElseThrow(() -> new BusinessException("VOUCHER_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Mã giảm giá \"" + code + "\" không tồn tại"));
		LocalDateTime now = LocalDateTime.now(clock);
		validateEligibility(voucher, userId, subtotalVnd, now);
		long discountVnd = computeDiscount(voucher, subtotalVnd);
		return new VoucherPreview(
				voucher.getCode(),
				voucher.getDescription(),
				voucher.getDiscountType(),
				voucher.getDiscountValue(),
				voucher.getMaxDiscountVnd(),
				voucher.getMinSubtotalVnd(),
				discountVnd,
				Math.max(0L, subtotalVnd - discountVnd)
		);
	}

	@Transactional
	public long reserveForOrder(Long userId, Order order, String rawCode) {
		String code = normalizeCode(rawCode);
		Voucher voucher = voucherRepository.findByCodeIgnoreCaseForUpdate(code)
				.orElseThrow(() -> new BusinessException("VOUCHER_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Mã giảm giá \"" + code + "\" không tồn tại"));

		LocalDateTime now = LocalDateTime.now(clock);
		long subtotalVnd = order.getSubtotalVnd();
		validateEligibility(voucher, userId, subtotalVnd, now);

		long discountVnd = computeDiscount(voucher, subtotalVnd);
		voucher.setUsedCount(voucher.getUsedCount() + 1);
		voucher.setUpdatedAt(now);
		voucherRepository.save(voucher);

		voucherUsageRepository.save(VoucherUsage.builder()
				.voucher(voucher)
				.userId(userId)
				.orderId(order.getId())
				.discountVnd(discountVnd)
				.status(VoucherUsageStatus.RESERVED)
				.createdAt(now)
				.updatedAt(now)
				.build());

		order.setVoucherCode(voucher.getCode());
		order.setDiscountVnd(discountVnd);
		order.setTotalAmountVnd(Math.max(0L, subtotalVnd - discountVnd) + order.getShippingFeeVnd());
		return discountVnd;
	}

	@Transactional
	public void markUsedForOrder(Long orderId) {
		if (orderId == null) {
			return;
		}
		voucherUsageRepository.findByOrderId(orderId).ifPresent(usage -> {
			if (usage.getStatus() == VoucherUsageStatus.RESERVED) {
				usage.setStatus(VoucherUsageStatus.USED);
				usage.setUpdatedAt(LocalDateTime.now(clock));
				voucherUsageRepository.save(usage);
			}
		});
	}

	@Transactional
	public void releaseForOrder(Long orderId) {
		if (orderId == null) {
			return;
		}
		voucherUsageRepository.findByOrderId(orderId).ifPresent(usage -> {
			if (usage.getStatus() == VoucherUsageStatus.RESERVED) {
				LocalDateTime now = LocalDateTime.now(clock);
				usage.setStatus(VoucherUsageStatus.RELEASED);
				usage.setUpdatedAt(now);
				voucherUsageRepository.save(usage);

				Voucher voucher = usage.getVoucher();
				if (voucher.getUsedCount() > 0) {
					voucher.setUsedCount(voucher.getUsedCount() - 1);
					voucher.setUpdatedAt(now);
					voucherRepository.save(voucher);
				}
			}
		});
	}

	@Transactional(readOnly = true)
	public List<Voucher> listAllForAdmin() {
		return voucherRepository.findAll().stream()
				.sorted((a, b) -> Long.compare(b.getId(), a.getId()))
				.toList();
	}

	@Transactional
	public Voucher createVoucher(
			String code,
			String description,
			VoucherDiscountType discountType,
			long discountValue,
			Long maxDiscountVnd,
			long minSubtotalVnd,
			int totalQuota,
			int maxPerUser,
			LocalDateTime startAt,
			LocalDateTime endAt
	) {
		String normCode = normalizeCode(code);
		if (voucherRepository.existsByCodeIgnoreCase(normCode)) {
			throw new BusinessException("VOUCHER_EXISTS", HttpStatus.CONFLICT,
					"Mã giảm giá \"" + normCode + "\" đã tồn tại");
		}
		if (discountValue <= 0 || (discountType == VoucherDiscountType.PERCENT && discountValue > 100)) {
			throw new BusinessException("INVALID_VOUCHER_VALUE", HttpStatus.BAD_REQUEST,
					"Giá trị giảm không hợp lệ");
		}
		if (totalQuota <= 0 || maxPerUser <= 0) {
			throw new BusinessException("INVALID_VOUCHER_QUOTA", HttpStatus.BAD_REQUEST,
					"Hạn mức lượt sử dụng phải lớn hơn 0");
		}
		if (endAt == null || startAt == null || !endAt.isAfter(startAt)) {
			throw new BusinessException("INVALID_VOUCHER_DATES", HttpStatus.BAD_REQUEST,
					"Thời gian kết thúc phải sau thời gian bắt đầu");
		}
		LocalDateTime now = LocalDateTime.now(clock);
		return voucherRepository.save(Voucher.builder()
				.code(normCode)
				.description(description != null ? description.trim() : null)
				.discountType(discountType)
				.discountValue(discountValue)
				.maxDiscountVnd(maxDiscountVnd != null && maxDiscountVnd > 0 ? maxDiscountVnd : null)
				.minSubtotalVnd(Math.max(0L, minSubtotalVnd))
				.totalQuota(totalQuota)
				.usedCount(0)
				.maxPerUser(maxPerUser)
				.startAt(startAt)
				.endAt(endAt)
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());
	}

	@Transactional
	public void toggleActive(Long voucherId) {
		Voucher v = voucherRepository.findById(voucherId)
				.orElseThrow(() -> new BusinessException("VOUCHER_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy voucher"));
		v.setActive(!v.isActive());
		v.setUpdatedAt(LocalDateTime.now(clock));
		voucherRepository.save(v);
	}

	private void validateEligibility(Voucher v, Long userId, long subtotalVnd, LocalDateTime now) {
		if (!v.isActive()) {
			throw new BusinessException("VOUCHER_INACTIVE", HttpStatus.BAD_REQUEST,
					"Mã giảm giá \"" + v.getCode() + "\" hiện đã tạm ngưng");
		}
		if (now.isBefore(v.getStartAt()) || now.isAfter(v.getEndAt())) {
			throw new BusinessException("VOUCHER_EXPIRED", HttpStatus.BAD_REQUEST,
					"Mã giảm giá \"" + v.getCode() + "\" chưa mở hoặc đã hết hạn");
		}
		if (v.getUsedCount() >= v.getTotalQuota()) {
			throw new BusinessException("VOUCHER_OUT_OF_QUOTA", HttpStatus.CONFLICT,
					"Mã giảm giá \"" + v.getCode() + "\" đã hết lượt sử dụng");
		}
		if (subtotalVnd < v.getMinSubtotalVnd()) {
			throw new BusinessException("VOUCHER_MIN_SUBTOTAL", HttpStatus.BAD_REQUEST,
					"Đơn hàng cần tối thiểu " + String.format("%,d", v.getMinSubtotalVnd()).replace(',', '.') + "đ để dùng mã này");
		}
		if (userId != null) {
			long userUsed = voucherUsageRepository.countByVoucherIdAndUserIdAndStatusIn(
					v.getId(), userId, ACTIVE_USAGE_STATUSES);
			if (userUsed >= v.getMaxPerUser()) {
				throw new BusinessException("VOUCHER_USER_LIMIT", HttpStatus.BAD_REQUEST,
						"Bạn đã sử dụng tối đa số lượt cho phép của mã \"" + v.getCode() + "\"");
			}
		}
	}

	private static long computeDiscount(Voucher v, long subtotalVnd) {
		long raw;
		if (v.getDiscountType() == VoucherDiscountType.PERCENT) {
			raw = BigDecimal.valueOf(subtotalVnd)
					.multiply(BigDecimal.valueOf(v.getDiscountValue()))
					.divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP)
					.longValue();
			if (v.getMaxDiscountVnd() != null && v.getMaxDiscountVnd() > 0) {
				raw = Math.min(raw, v.getMaxDiscountVnd());
			}
		} else {
			raw = v.getDiscountValue();
		}
		return Math.max(0L, Math.min(raw, subtotalVnd));
	}

	private static String normalizeCode(String rawCode) {
		if (rawCode == null || rawCode.trim().isEmpty()) {
			throw new BusinessException("INVALID_VOUCHER_CODE", HttpStatus.BAD_REQUEST,
					"Vui lòng nhập mã giảm giá");
		}
		return rawCode.trim().toUpperCase(Locale.ROOT);
	}
}
