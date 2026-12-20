package iostar.vn.flashsale;

import iostar.vn.catalog.ProductSku;
import iostar.vn.common.AuditService;
import iostar.vn.common.AuditSeverity;
import iostar.vn.common.BusinessException;
import iostar.vn.inventory.BatchStatus;
import iostar.vn.inventory.BatchStatusResolver;
import iostar.vn.inventory.ProductBatch;
import iostar.vn.inventory.ProductBatchRepository;
import iostar.vn.settings.SystemSettingsService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class FlashSaleService {

	private static final int MAX_TITLE_LENGTH = 160;

	private final FlashSaleCampaignRepository flashSaleCampaignRepository;
	private final ProductBatchRepository productBatchRepository;
	private final BatchStatusResolver batchStatusResolver;
	private final SystemSettingsService systemSettingsService;
	private final AuditService auditService;
	private final Clock clock;

	public record CreateFlashSaleCommand(
			Long batchId,
			String title,
			int discountPercent,
			int quotaQty,
			int maxQtyPerUser,
			LocalDateTime startAt,
			LocalDateTime endAt
	) {
	}

	@Transactional
	public FlashSaleCampaign createCampaign(CreateFlashSaleCommand cmd, Long actorId, String actorEmail) {
		if (cmd == null) {
			throw new BusinessException("INVALID_FLASH_SALE", HttpStatus.BAD_REQUEST,
					"Dữ liệu chiến dịch Flash Sale không hợp lệ");
		}
		if (cmd.batchId() == null) {
			throw new BusinessException("INVALID_BATCH", HttpStatus.BAD_REQUEST,
					"Vui lòng chọn lô hàng cận hạn");
		}
		if (cmd.discountPercent() < 1 || cmd.discountPercent() > 90) {
			throw new BusinessException("INVALID_DISCOUNT_PERCENT", HttpStatus.BAD_REQUEST,
					"Phần trăm giảm giá phải từ 1% đến 90%");
		}
		if (cmd.quotaQty() <= 0) {
			throw new BusinessException("INVALID_QUOTA", HttpStatus.BAD_REQUEST,
					"Số lượng suất Flash Sale phải lớn hơn 0");
		}
		if (cmd.maxQtyPerUser() <= 0) {
			throw new BusinessException("INVALID_MAX_QTY_PER_USER", HttpStatus.BAD_REQUEST,
					"Giới hạn mỗi khách hàng phải lớn hơn 0");
		}
		if (cmd.startAt() == null || cmd.endAt() == null || !cmd.endAt().isAfter(cmd.startAt())) {
			throw new BusinessException("INVALID_FLASH_SALE_WINDOW", HttpStatus.BAD_REQUEST,
					"Thời gian kết thúc phải sau thời gian bắt đầu");
		}

		// Lock target batch first to serialize duplicate-active checks without pre-reserving batch.R
		List<ProductBatch> lockedBatches = productBatchRepository.findByIdInForUpdateOrderByIdAsc(List.of(cmd.batchId()));
		if (lockedBatches.isEmpty()) {
			throw new BusinessException("BATCH_NOT_FOUND", HttpStatus.NOT_FOUND,
					"Không tìm thấy lô hàng");
		}
		ProductBatch batch = lockedBatches.get(0);
		ProductSku sku = batch.getSku();

		LocalDateTime now = LocalDateTime.now(clock);
		LocalDate today = now.toLocalDate();
		BatchStatus resolvedStatus = batchStatusResolver.resolveStatus(batch, sku, sku.getProduct(), today);
		if (resolvedStatus != BatchStatus.NEAR_EXPIRY) {
			throw new BusinessException(
					"BATCH_NOT_NEAR_EXPIRY",
					HttpStatus.BAD_REQUEST,
					"Chỉ có thể tạo Flash Sale cho lô hàng ở trạng thái cận hạn (NEAR_EXPIRY). Trạng thái hiện tại: " + resolvedStatus.getDisplayName()
			);
		}

		if (flashSaleCampaignRepository.existsByBatchIdAndActiveTrue(batch.getId())) {
			throw new BusinessException(
					"DUPLICATE_ACTIVE_FLASH_SALE",
					HttpStatus.CONFLICT,
					"Lô hàng " + batch.getBatchCode() + " đã có chiến dịch Flash Sale đang hoạt động"
			);
		}

		long salePriceVnd = calculateSalePriceVnd(sku.getPriceVnd(), cmd.discountPercent());
		String title = buildSafeTitle(cmd.title(), batch);

		// Intentionally do NOT modify batch.reservedQty (batch.R) per D5 design
		FlashSaleCampaign campaign = FlashSaleCampaign.builder()
				.batch(batch)
				.title(title)
				.discountPercent(cmd.discountPercent())
				.salePriceVnd(salePriceVnd)
				.quotaQty(cmd.quotaQty())
				.reservedQty(0)
				.soldQty(0)
				.maxQtyPerUser(cmd.maxQtyPerUser())
				.startAt(cmd.startAt())
				.endAt(cmd.endAt())
				.active(true)
				.createdBy(actorEmail != null && !actorEmail.isBlank() ? actorEmail : "SYSTEM")
				.createdAt(now)
				.updatedAt(now)
				.build();

		FlashSaleCampaign saved = flashSaleCampaignRepository.save(campaign);

		auditService.record(
				actorId,
				actorEmail,
				"FLASH_SALE",
				"CREATE_CAMPAIGN",
				"flash_sale:" + saved.getId(),
				AuditSeverity.INFO,
				"batch=" + batch.getBatchCode()
						+ "; discount=" + saved.getDiscountPercent() + "%"
						+ "; salePrice=" + saved.getSalePriceVnd()
						+ "; quota=" + saved.getQuotaQty()
						+ "; maxPerUser=" + saved.getMaxQtyPerUser()
		);
		return saved;
	}

	@Transactional
	public FlashSaleCampaign createFromD5Template(Long batchId, Long actorId, String actorEmail) {
		if (batchId == null) {
			throw new BusinessException("INVALID_BATCH", HttpStatus.BAD_REQUEST,
					"Vui lòng chọn lô hàng cận hạn");
		}
		ProductBatch batch = productBatchRepository.findByIdWithDetails(batchId)
				.orElseThrow(() -> new BusinessException("BATCH_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy lô hàng"));

		LocalTime startTime = LocalTime.parse(systemSettingsService.getString("D5_TEMPLATE_START_TIME"));
		LocalTime endTime = LocalTime.parse(systemSettingsService.getString("D5_TEMPLATE_END_TIME"));
		int discountPercent = systemSettingsService.getInt("D5_TEMPLATE_DISCOUNT_PERCENT");
		int maxQtyPerUser = systemSettingsService.getInt("D5_TEMPLATE_MAX_QTY_PER_USER");

		LocalDate today = LocalDate.now(clock);
		LocalDateTime startAt = today.atTime(startTime);
		LocalDateTime endAt = today.atTime(endTime);
		if (!endAt.isAfter(startAt)) {
			endAt = endAt.plusDays(1);
		}

		int quotaQty = batch.getFreeQty();
		if (quotaQty <= 0) {
			throw new BusinessException("BATCH_NO_FREE_STOCK", HttpStatus.BAD_REQUEST,
					"Lô hàng không còn tồn kho khả dụng để tạo Flash Sale");
		}

		String title = "Flash Sale cận hạn - " + batch.getSku().getProduct().getName()
				+ " (" + batch.getBatchCode() + ")";

		return createCampaign(
				new CreateFlashSaleCommand(
						batchId,
						title,
						discountPercent,
						quotaQty,
						maxQtyPerUser,
						startAt,
						endAt
				),
				actorId,
				actorEmail
		);
	}

	@Transactional
	public FlashSaleCampaign toggleActive(Long campaignId, boolean active, Long actorId, String actorEmail) {
		if (campaignId == null) {
			throw new BusinessException("INVALID_CAMPAIGN", HttpStatus.BAD_REQUEST,
					"Mã chiến dịch Flash Sale không hợp lệ");
		}
		FlashSaleCampaign lookup = flashSaleCampaignRepository.findById(campaignId)
				.orElseThrow(() -> new BusinessException("FLASH_SALE_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy chiến dịch Flash Sale"));

		Long batchId = lookup.getBatch().getId();
		// Consistent lock ordering: ProductBatch -> FlashSaleCampaign
		ProductBatch batch = productBatchRepository.findByIdInForUpdateOrderByIdAsc(List.of(batchId))
				.stream()
				.findFirst()
				.orElseThrow(() -> new BusinessException("BATCH_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy lô hàng"));

		FlashSaleCampaign campaign = flashSaleCampaignRepository
				.findByIdInForUpdateOrderByIdAsc(List.of(campaignId))
				.stream()
				.findFirst()
				.orElseThrow(() -> new BusinessException("FLASH_SALE_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy chiến dịch Flash Sale"));

		LocalDateTime now = LocalDateTime.now(clock);
		if (active && !campaign.isActive()) {
			BatchStatus resolvedStatus = batchStatusResolver.resolveStatus(
					batch, batch.getSku(), batch.getSku().getProduct(), now.toLocalDate());
			if (resolvedStatus != BatchStatus.NEAR_EXPIRY) {
				throw new BusinessException(
						"BATCH_NOT_NEAR_EXPIRY",
						HttpStatus.BAD_REQUEST,
						"Không thể kích hoạt lại vì lô hàng không còn ở trạng thái cận hạn"
				);
			}
			if (flashSaleCampaignRepository.existsByBatchIdAndActiveTrueAndIdNot(batchId, campaignId)) {
				throw new BusinessException(
						"DUPLICATE_ACTIVE_FLASH_SALE",
						HttpStatus.CONFLICT,
						"Lô hàng " + batch.getBatchCode() + " đã có chiến dịch Flash Sale khác đang hoạt động"
				);
			}
		}

		campaign.setActive(active);
		campaign.setUpdatedAt(now);
		FlashSaleCampaign saved = flashSaleCampaignRepository.save(campaign);

		auditService.record(
				actorId,
				actorEmail,
				"FLASH_SALE",
				"TOGGLE_CAMPAIGN",
				"flash_sale:" + saved.getId(),
				AuditSeverity.INFO,
				"active=" + active + "; batch=" + batch.getBatchCode()
		);
		return saved;
	}

	public int getSaleAvailable(FlashSaleCampaign campaign, ProductBatch batch) {
		if (campaign == null || batch == null || !campaign.isActive()) {
			return 0;
		}
		int remainingQuota = campaign.getQuotaQty() - campaign.getReservedQty() - campaign.getSoldQty();
		return Math.max(0, Math.min(batch.getFreeQty(), remainingQuota));
	}

	@Transactional(readOnly = true)
	public List<FlashSaleCampaign> findActiveCampaignsForStorefront() {
		LocalDateTime now = LocalDateTime.now(clock);
		return flashSaleCampaignRepository.findActiveWindowCampaigns(now, BatchStatus.NEAR_EXPIRY)
				.stream()
				.filter(c -> getSaleAvailable(c, c.getBatch()) > 0)
				.toList();
	}

	@Transactional(readOnly = true)
	public List<FlashSaleCampaign> findActiveCampaignsForProduct(Long productId) {
		if (productId == null) {
			return List.of();
		}
		LocalDateTime now = LocalDateTime.now(clock);
		return flashSaleCampaignRepository
				.findActiveWindowCampaignsForProduct(productId, now, BatchStatus.NEAR_EXPIRY)
				.stream()
				.filter(c -> getSaleAvailable(c, c.getBatch()) > 0)
				.toList();
	}

	public static long calculateSalePriceVnd(long priceVnd, int discountPercent) {
		return BigDecimal.valueOf(priceVnd)
				.multiply(BigDecimal.valueOf(100L - discountPercent))
				.divide(BigDecimal.valueOf(100L), 0, RoundingMode.HALF_UP)
				.longValueExact();
	}

	private static String buildSafeTitle(String rawTitle, ProductBatch batch) {
		String candidate = (rawTitle != null && !rawTitle.isBlank())
				? rawTitle.trim()
				: "Flash Sale cận hạn - " + batch.getBatchCode();
		return candidate.length() > MAX_TITLE_LENGTH
				? candidate.substring(0, MAX_TITLE_LENGTH)
				: candidate;
	}
}
