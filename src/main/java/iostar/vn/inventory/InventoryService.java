package iostar.vn.inventory;

import iostar.vn.catalog.Product;
import iostar.vn.catalog.ProductSku;
import iostar.vn.catalog.ProductSkuRepository;
import iostar.vn.catalog.ProductStatus;
import iostar.vn.catalog.StorageGateway;
import iostar.vn.common.AuditService;
import iostar.vn.common.AuditSeverity;
import iostar.vn.common.BusinessException;
import iostar.vn.farm.Farm;
import iostar.vn.farm.FarmCertification;
import iostar.vn.farm.FarmRepository;
import iostar.vn.farm.FarmService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class InventoryService {

	private static final DateTimeFormatter CODE_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd");
	private static final Collection<BatchStatus> ACTIVE_SUPPLY_STATUSES =
			EnumSet.of(BatchStatus.SAFE, BatchStatus.NEAR_EXPIRY);
	private static final Collection<BatchStatus> TERMINAL_STATUSES =
			EnumSet.of(BatchStatus.DISPOSED, BatchStatus.RECALLED);

	private final ProductBatchRepository productBatchRepository;
	private final CultivationLogRepository cultivationLogRepository;
	private final InventoryAdjustmentRepository inventoryAdjustmentRepository;
	private final FarmRepository farmRepository;
	private final FarmService farmService;
	private final ProductSkuRepository productSkuRepository;
	private final BatchStatusResolver batchStatusResolver;
	private final StorageGateway storageGateway;
	private final AuditService auditService;
	private final Clock clock;

	@Transactional
	public ProductBatch createBatch(CreateBatchCommand cmd, Long actorId, String actorEmail) {
		if (cmd == null) {
			throw new BusinessException("INVALID_BATCH", HttpStatus.BAD_REQUEST, "Dữ liệu lô hàng không hợp lệ");
		}
		if (cmd.farmId() == null) {
			throw new BusinessException("INVALID_FARM", HttpStatus.BAD_REQUEST, "Vui lòng chọn nông trại");
		}
		if (cmd.skuId() == null) {
			throw new BusinessException("INVALID_SKU", HttpStatus.BAD_REQUEST, "Vui lòng chọn SKU sản phẩm");
		}
		if (cmd.harvestDate() == null || cmd.expiryDate() == null) {
			throw new BusinessException("INVALID_BATCH_DATES", HttpStatus.BAD_REQUEST,
					"Vui lòng nhập ngày thu hoạch và hạn sử dụng");
		}
		if (cmd.expiryDate().isBefore(cmd.harvestDate())) {
			throw new BusinessException("INVALID_BATCH_DATE_RANGE", HttpStatus.BAD_REQUEST,
					"Hạn sử dụng không được trước ngày thu hoạch");
		}
		if (cmd.receivedQty() <= 0) {
			throw new BusinessException("INVALID_RECEIVED_QTY", HttpStatus.BAD_REQUEST,
					"Số lượng nhập kho phải lớn hơn 0");
		}

		Farm farm = farmRepository.findById(cmd.farmId())
				.orElseThrow(() -> new BusinessException("FARM_NOT_FOUND", HttpStatus.NOT_FOUND, "Không tìm thấy nông trại"));
		ProductSku sku = productSkuRepository.findById(cmd.skuId())
				.orElseThrow(() -> new BusinessException("SKU_NOT_FOUND", HttpStatus.NOT_FOUND, "Không tìm thấy SKU sản phẩm"));
		Product product = sku.getProduct();

		LocalDateTime now = LocalDateTime.now(clock);
		LocalDate today = now.toLocalDate();

		String batchCode;
		if (isBlank(cmd.batchCode())) {
			batchCode = generateUniqueBatchCode(today);
		} else {
			batchCode = cmd.batchCode().trim().toUpperCase(Locale.ROOT);
			if (productBatchRepository.existsByBatchCode(batchCode)) {
				throw new BusinessException("DUPLICATE_BATCH_CODE", HttpStatus.CONFLICT, "Mã lô hàng đã tồn tại");
			}
		}

		String qrToken = generateUniqueQrToken();
		String dataSourceLabel = isBlank(cmd.dataSourceLabel())
				? ProductBatch.DEFAULT_DATA_SOURCE_LABEL
				: cmd.dataSourceLabel().trim();

		ProductBatch batch = ProductBatch.builder()
				.batchCode(batchCode)
				.qrToken(qrToken)
				.farm(farm)
				.sku(sku)
				.harvestDate(cmd.harvestDate())
				.expiryDate(cmd.expiryDate())
				.receivedQty(cmd.receivedQty())
				.onHandQty(cmd.receivedQty())
				.reservedQty(0)
				.issuedQty(0)
				.status(BatchStatus.SAFE)
				.dataSourceLabel(dataSourceLabel)
				.note(trimToNull(cmd.note()))
				.createdAt(now)
				.updatedAt(now)
				.build();
		batch.setStatus(batchStatusResolver.resolveStatus(batch, sku, product, today));

		ProductBatch saved = productBatchRepository.save(batch);
		auditService.record(
				actorId,
				actorEmail,
				"INVENTORY",
				"BATCH_CREATE",
				"batch:" + saved.getId(),
				AuditSeverity.INFO,
				"batchCode=" + saved.getBatchCode()
						+ ", skuId=" + sku.getId()
						+ ", farmId=" + farm.getId()
						+ ", qty=" + saved.getReceivedQty()
						+ ", status=" + saved.getStatus()
		);
		return saved;
	}

	@Transactional
	public ProductBatch updateBatch(Long batchId, UpdateBatchCommand cmd, Long actorId, String actorEmail) {
		if (batchId == null || cmd == null) {
			throw new BusinessException("INVALID_BATCH_UPDATE", HttpStatus.BAD_REQUEST, "Dữ liệu cập nhật lô không hợp lệ");
		}
		if (cmd.farmId() == null || cmd.skuId() == null) {
			throw new BusinessException("INVALID_BATCH_ORIGIN", HttpStatus.BAD_REQUEST,
					"Nông trại và SKU không được để trống");
		}
		if (cmd.harvestDate() == null || cmd.expiryDate() == null) {
			throw new BusinessException("INVALID_BATCH_DATES", HttpStatus.BAD_REQUEST,
					"Vui lòng nhập ngày thu hoạch và hạn sử dụng");
		}
		if (cmd.expiryDate().isBefore(cmd.harvestDate())) {
			throw new BusinessException("INVALID_BATCH_DATE_RANGE", HttpStatus.BAD_REQUEST,
					"Hạn sử dụng không được trước ngày thu hoạch");
		}

		ProductBatch batch = lockBatchOrThrow(batchId);
		boolean originChanged = !Objects.equals(batch.getFarm().getId(), cmd.farmId())
				|| !Objects.equals(batch.getSku().getId(), cmd.skuId())
				|| !Objects.equals(batch.getHarvestDate(), cmd.harvestDate())
				|| !Objects.equals(batch.getExpiryDate(), cmd.expiryDate());

		if (batch.getIssuedQty() > 0 && originChanged) {
			throw new BusinessException("BATCH_ORIGIN_LOCKED", HttpStatus.BAD_REQUEST,
					"Không thể thay đổi nông trại, SKU, ngày thu hoạch hoặc hạn sử dụng khi lô đã xuất bán");
		}

		Farm farm = Objects.equals(batch.getFarm().getId(), cmd.farmId())
				? batch.getFarm()
				: farmRepository.findById(cmd.farmId())
						.orElseThrow(() -> new BusinessException("FARM_NOT_FOUND", HttpStatus.NOT_FOUND, "Không tìm thấy nông trại"));
		ProductSku sku = Objects.equals(batch.getSku().getId(), cmd.skuId())
				? batch.getSku()
				: productSkuRepository.findById(cmd.skuId())
						.orElseThrow(() -> new BusinessException("SKU_NOT_FOUND", HttpStatus.NOT_FOUND, "Không tìm thấy SKU sản phẩm"));

		LocalDateTime now = LocalDateTime.now(clock);
		batch.setFarm(farm);
		batch.setSku(sku);
		batch.setHarvestDate(cmd.harvestDate());
		batch.setExpiryDate(cmd.expiryDate());
		batch.setNote(trimToNull(cmd.note()));
		batch.setStatus(batchStatusResolver.resolveStatus(batch, sku, sku.getProduct(), now.toLocalDate()));
		batch.setUpdatedAt(now);

		ProductBatch saved = productBatchRepository.save(batch);
		auditService.record(
				actorId,
				actorEmail,
				"INVENTORY",
				"BATCH_UPDATE",
				"batch:" + saved.getId(),
				AuditSeverity.INFO,
				"batchCode=" + saved.getBatchCode() + ", status=" + saved.getStatus()
		);
		return saved;
	}

	@Transactional
	public ProductBatch markBatchRecalled(Long batchId, String reason, Long actorId, String actorEmail) {
		if (batchId == null) {
			throw new BusinessException("INVALID_BATCH_ID", HttpStatus.BAD_REQUEST, "Mã lô hàng không hợp lệ");
		}
		if (isBlank(reason)) {
			throw new BusinessException("RECALL_REASON_REQUIRED", HttpStatus.BAD_REQUEST, "Vui lòng nhập lý do thu hồi lô hàng");
		}

		ProductBatch batch = lockBatchOrThrow(batchId);
		if (batch.getStatus() == BatchStatus.DISPOSED) {
			throw new BusinessException("BATCH_ALREADY_DISPOSED", HttpStatus.BAD_REQUEST,
					"Không thể thu hồi lô hàng đã tiêu hủy");
		}

		LocalDateTime now = LocalDateTime.now(clock);
		batch.setStatus(BatchStatus.RECALLED);
		batch.setRecallReason(reason.trim());
		batch.setRecalledAt(now);
		batch.setUpdatedAt(now);

		ProductBatch saved = productBatchRepository.save(batch);
		auditService.record(
				actorId,
				actorEmail,
				"INVENTORY",
				"BATCH_RECALL",
				"batch:" + saved.getId(),
				AuditSeverity.CRITICAL,
				"batchCode=" + saved.getBatchCode() + ", reason=" + saved.getRecallReason()
		);
		return saved;
	}

	@Transactional
	public CultivationLog appendCultivationLog(
			AppendLogCommand cmd,
			MultipartFile evidence,
			Long actorId,
			String actorEmail
	) {
		if (cmd == null || cmd.batchId() == null) {
			throw new BusinessException("INVALID_BATCH_ID", HttpStatus.BAD_REQUEST, "Vui lòng chọn lô hàng");
		}
		if (cmd.stage() == null) {
			throw new BusinessException("INVALID_STAGE", HttpStatus.BAD_REQUEST, "Vui lòng chọn công đoạn canh tác");
		}
		if (cmd.activityDate() == null) {
			throw new BusinessException("INVALID_ACTIVITY_DATE", HttpStatus.BAD_REQUEST, "Vui lòng chọn ngày thực hiện");
		}
		if (isBlank(cmd.description())) {
			throw new BusinessException("INVALID_LOG_DESCRIPTION", HttpStatus.BAD_REQUEST,
					"Nội dung nhật ký không được để trống");
		}

		ProductBatch batch = productBatchRepository.findById(cmd.batchId())
				.orElseThrow(() -> new BusinessException("BATCH_NOT_FOUND", HttpStatus.NOT_FOUND, "Không tìm thấy lô hàng"));

		String evidenceUrl = uploadEvidenceIfPresent(evidence);
		LocalDateTime now = LocalDateTime.now(clock);

		CultivationLog logEntry = CultivationLog.builder()
				.batch(batch)
				.logGroupId(UUID.randomUUID().toString())
				.version(1)
				.stage(cmd.stage())
				.activityDate(cmd.activityDate())
				.description(cmd.description().trim())
				.evidenceUrl(evidenceUrl)
				.correctionReason(trimToNull(cmd.correctionReason()))
				.supersededById(null)
				.recordedById(actorId)
				.recordedByEmail(actorEmail)
				.createdAt(now)
				.build();

		CultivationLog saved = cultivationLogRepository.save(logEntry);
		auditService.record(
				actorId,
				actorEmail,
				"INVENTORY",
				"CULTIVATION_LOG_APPEND",
				"batch:" + batch.getId(),
				AuditSeverity.INFO,
				"logId=" + saved.getId() + ", group=" + saved.getLogGroupId() + ", stage=" + saved.getStage() + ", v=1"
		);
		return saved;
	}

	@Transactional
	public CultivationLog correctCultivationLog(
			Long previousLogId,
			AppendLogCommand cmd,
			MultipartFile evidence,
			Long actorId,
			String actorEmail
	) {
		if (previousLogId == null || cmd == null) {
			throw new BusinessException("INVALID_LOG_CORRECTION", HttpStatus.BAD_REQUEST,
					"Dữ liệu đính chính nhật ký không hợp lệ");
		}
		if (cmd.stage() == null) {
			throw new BusinessException("INVALID_STAGE", HttpStatus.BAD_REQUEST, "Vui lòng chọn công đoạn canh tác");
		}
		if (cmd.activityDate() == null) {
			throw new BusinessException("INVALID_ACTIVITY_DATE", HttpStatus.BAD_REQUEST, "Vui lòng chọn ngày thực hiện");
		}
		if (isBlank(cmd.description())) {
			throw new BusinessException("INVALID_LOG_DESCRIPTION", HttpStatus.BAD_REQUEST,
					"Nội dung nhật ký không được để trống");
		}

		CultivationLog previous = cultivationLogRepository.findByIdForUpdate(previousLogId)
				.orElseThrow(() -> new BusinessException("LOG_NOT_FOUND", HttpStatus.NOT_FOUND, "Không tìm thấy bản ghi nhật ký"));
		if (previous.getSupersededById() != null) {
			throw new BusinessException("LOG_ALREADY_SUPERSEDED", HttpStatus.CONFLICT,
					"Bản ghi nhật ký này đã được đính chính bởi phiên bản mới hơn");
		}
		if (cmd.batchId() != null && !Objects.equals(cmd.batchId(), previous.getBatch().getId())) {
			throw new BusinessException("LOG_BATCH_MISMATCH", HttpStatus.BAD_REQUEST,
					"Bản đính chính phải thuộc cùng lô hàng với bản gốc");
		}

		String uploadedEvidenceUrl = uploadEvidenceIfPresent(evidence);
		String effectiveEvidenceUrl = uploadedEvidenceUrl != null ? uploadedEvidenceUrl : previous.getEvidenceUrl();
		LocalDateTime now = LocalDateTime.now(clock);

		CultivationLog corrected = CultivationLog.builder()
				.batch(previous.getBatch())
				.logGroupId(previous.getLogGroupId())
				.version(previous.getVersion() + 1)
				.stage(cmd.stage())
				.activityDate(cmd.activityDate())
				.description(cmd.description().trim())
				.evidenceUrl(effectiveEvidenceUrl)
				.correctionReason(trimToNull(cmd.correctionReason()))
				.supersededById(null)
				.recordedById(actorId)
				.recordedByEmail(actorEmail)
				.createdAt(now)
				.build();

		CultivationLog savedNew = cultivationLogRepository.save(corrected);
		// Strictly append-only: only link supersededById on the old entry without altering its content.
		previous.setSupersededById(savedNew.getId());
		cultivationLogRepository.save(previous);

		auditService.record(
				actorId,
				actorEmail,
				"INVENTORY",
				"CULTIVATION_LOG_CORRECT",
				"batch:" + previous.getBatch().getId(),
				AuditSeverity.INFO,
				"group=" + savedNew.getLogGroupId()
						+ ", prevLogId=" + previous.getId()
						+ ", newLogId=" + savedNew.getId()
						+ ", v=" + savedNew.getVersion()
		);
		return savedNew;
	}

	@Transactional
	public InventoryAdjustment adjustStock(StockAdjustCommand cmd, Long actorId, String actorEmail) {
		if (cmd == null || cmd.batchId() == null) {
			throw new BusinessException("INVALID_ADJUSTMENT", HttpStatus.BAD_REQUEST, "Dữ liệu điều chỉnh tồn kho không hợp lệ");
		}
		if (cmd.reason() == null) {
			throw new BusinessException("INVALID_ADJUSTMENT_REASON", HttpStatus.BAD_REQUEST,
					"Vui lòng chọn lý do điều chỉnh tồn kho");
		}
		if (cmd.deltaQty() == 0) {
			throw new BusinessException("ZERO_DELTA", HttpStatus.BAD_REQUEST, "Số lượng điều chỉnh phải khác 0");
		}

		ProductBatch batch = lockBatchOrThrow(cmd.batchId());
		if (batch.getStatus() == BatchStatus.DISPOSED) {
			throw new BusinessException("BATCH_ALREADY_DISPOSED", HttpStatus.BAD_REQUEST,
					"Không thể điều chỉnh tồn kho cho lô hàng đã tiêu hủy");
		}
		LocalDateTime now = LocalDateTime.now(clock);
		LocalDate today = now.toLocalDate();

		int beforeOnHand = batch.getOnHandQty();
		int reserved = batch.getReservedQty();
		int freeQty = beforeOnHand - reserved;
		int delta = cmd.deltaQty();

		if (cmd.reason() != AdjustmentReason.STOCKTAKE_ADJUST && delta > 0) {
			throw new BusinessException("NEGATIVE_DELTA_REQUIRED", HttpStatus.BAD_REQUEST,
					"Lý do điều chỉnh " + cmd.reason().getDisplayName() + " chỉ cho phép giảm tồn kho");
		}
		if (delta < 0 && Math.abs((long) delta) > freeQty) {
			throw new BusinessException("INSUFFICIENT_FREE_STOCK", HttpStatus.BAD_REQUEST,
					"Số lượng giảm vượt quá tồn khả dụng tự do (F=" + freeQty + ")");
		}

		int afterOnHand = beforeOnHand + delta;
		if (cmd.reason() == AdjustmentReason.EXPIRED_DISPOSED) {
			BatchStatus effectiveStatus = batchStatusResolver.resolveStatus(
					batch, batch.getSku(), batch.getSku().getProduct(), today);
			if (effectiveStatus != BatchStatus.EXPIRED) {
				throw new BusinessException("BATCH_NOT_EXPIRED", HttpStatus.BAD_REQUEST,
						"Chỉ được tiêu hủy theo lý do EXPIRED_DISPOSED đối với lô đã hết hạn");
			}
			if (reserved != 0) {
				throw new BusinessException("RESERVED_STOCK_EXISTS", HttpStatus.BAD_REQUEST,
						"Không thể tiêu hủy lô khi vẫn còn số lượng đang giữ chỗ (R=" + reserved + ")");
			}
			if (afterOnHand != 0) {
				throw new BusinessException("FULL_DISPOSAL_REQUIRED", HttpStatus.BAD_REQUEST,
						"Tiêu hủy lô hết hạn phải xuất toàn bộ tồn kho còn lại (H=" + beforeOnHand + ")");
			}
			batch.setOnHandQty(0);
			batch.setStatus(BatchStatus.DISPOSED);
			batch.setDisposedAt(now);
		} else {
			batch.setOnHandQty(afterOnHand);
			batch.setStatus(batchStatusResolver.resolveStatus(
					batch, batch.getSku(), batch.getSku().getProduct(), today));
		}
		batch.setUpdatedAt(now);
		productBatchRepository.save(batch);

		InventoryAdjustment adjustment = InventoryAdjustment.builder()
				.voucherCode(generateUniqueVoucherCode(today))
				.batch(batch)
				.reason(cmd.reason())
				.deltaQty(delta)
				.beforeOnHandQty(beforeOnHand)
				.afterOnHandQty(afterOnHand)
				.note(trimToNull(cmd.note()))
				.relatedOrderId(cmd.relatedOrderId())
				.actorId(actorId)
				.actorEmail(actorEmail)
				.createdAt(now)
				.build();

		InventoryAdjustment saved = inventoryAdjustmentRepository.save(adjustment);
		auditService.record(
				actorId,
				actorEmail,
				"INVENTORY",
				"STOCK_ADJUST",
				"batch:" + batch.getId(),
				cmd.reason() == AdjustmentReason.EXPIRED_DISPOSED ? AuditSeverity.WARNING : AuditSeverity.INFO,
				"voucher=" + saved.getVoucherCode()
						+ ", reason=" + saved.getReason()
						+ ", delta=" + delta
						+ ", H=" + beforeOnHand + "->" + afterOnHand
						+ ", status=" + batch.getStatus()
		);
		return saved;
	}

	@Transactional(readOnly = true)
	public int getRegularAvailableBySku(Long skuId) {
		if (skuId == null) {
			return 0;
		}
		int total = 0;
		for (ProductBatch batch : productBatchRepository.findAvailableBySkuIdAndStatus(skuId, BatchStatus.SAFE)) {
			total += Math.max(0, batch.getFreeQty());
		}
		return total;
	}

	@Transactional(readOnly = true)
	public Map<Long, Integer> getRegularAvailableMapForSkus(Collection<Long> skuIds) {
		Map<Long, Integer> result = new LinkedHashMap<>();
		if (skuIds == null || skuIds.isEmpty()) {
			return result;
		}
		for (Long skuId : skuIds) {
			if (skuId != null) {
				result.put(skuId, 0);
			}
		}
		if (result.isEmpty()) {
			return result;
		}
		List<ProductBatch> batches = productBatchRepository.findAvailableBySkuIdsAndStatus(
				result.keySet(), BatchStatus.SAFE);
		for (ProductBatch batch : batches) {
			Long skuId = batch.getSku().getId();
			result.put(skuId, result.getOrDefault(skuId, 0) + Math.max(0, batch.getFreeQty()));
		}
		return result;
	}

	@Transactional(readOnly = true)
	public List<BatchSupplyView> getActiveSupplyForProduct(Long productId) {
		if (productId == null) {
			return List.of();
		}
		LocalDate today = LocalDate.now(clock);
		List<ProductBatch> batches = productBatchRepository.findActiveSupplyByProductId(
				productId, ACTIVE_SUPPLY_STATUSES);
		List<BatchSupplyView> views = new ArrayList<>(batches.size());
		for (ProductBatch batch : batches) {
			ProductSku sku = batch.getSku();
			views.add(new BatchSupplyView(
					batch.getId(),
					batch.getBatchCode(),
					batch.getQrToken(),
					sku.getId(),
					sku.getSkuCode(),
					sku.getVariantName(),
					sku.getUnit(),
					sku.getPriceVnd(),
					batch.getFarm().getId(),
					batch.getFarm().getName(),
					batch.getHarvestDate(),
					batch.getExpiryDate(),
					batch.getOnHandQty(),
					batch.getReservedQty(),
					batch.getFreeQty(),
					batch.getIssuedQty(),
					batch.getStatus(),
					ChronoUnit.DAYS.between(today, batch.getExpiryDate())
			));
		}
		return views;
	}

	@Transactional(readOnly = true)
	public PublicTracePassport getPublicPassport(String qrTokenOrBatchCode) {
		if (isBlank(qrTokenOrBatchCode)) {
			throw new BusinessException("BATCH_NOT_FOUND", HttpStatus.NOT_FOUND, "Không tìm thấy thông tin lô hàng");
		}
		ProductBatch batch = productBatchRepository
				.findByQrTokenOrBatchCodeWithDetails(qrTokenOrBatchCode.trim())
				.orElseThrow(() -> new BusinessException("BATCH_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy thông tin truy xuất cho mã: " + qrTokenOrBatchCode));

		Farm farm = batch.getFarm();
		ProductSku sku = batch.getSku();
		Product product = sku.getProduct();

		List<FarmCertification> validCertifications = farmService.findValidCertificationsForBatch(
				farm, product, batch.getHarvestDate());

		List<CultivationLog> allLogs = cultivationLogRepository
				.findByBatchIdOrderByActivityDateAscLogGroupIdAscVersionAsc(batch.getId());
		List<CultivationLog> activeLogs = new ArrayList<>();
		Map<String, List<CultivationLog>> historyByGroup = new LinkedHashMap<>();

		for (CultivationLog entry : allLogs) {
			historyByGroup.computeIfAbsent(entry.getLogGroupId(), ignored -> new ArrayList<>()).add(entry);
			if (entry.getSupersededById() == null) {
				activeLogs.add(entry);
			}
		}
		for (List<CultivationLog> groupLogs : historyByGroup.values()) {
			groupLogs.sort(Comparator.comparingInt(CultivationLog::getVersion));
		}

		String dataSourceLabel = isBlank(batch.getDataSourceLabel())
				? ProductBatch.DEFAULT_DATA_SOURCE_LABEL
				: batch.getDataSourceLabel();

		return new PublicTracePassport(
				batch.getId(),
				batch.getBatchCode(),
				batch.getQrToken(),
				batch.getStatus(),
				batch.getHarvestDate(),
				batch.getExpiryDate(),
				dataSourceLabel,
				!validCertifications.isEmpty(),
				batch.getRecallReason(),
				farm.getId(),
				farm.getCode(),
				farm.getName(),
				farm.getProvince(),
				farm.getAddress(),
				product.getId(),
				product.getName(),
				product.getSlug(),
				product.getPrimaryImageUrl(),
				product.getCategory().getName(),
				product.getDeliveryGroup(),
				sku.getId(),
				sku.getSkuCode(),
				sku.getVariantName(),
				sku.getUnit(),
				product.getSlug(),
				product.getStatus() == ProductStatus.ACTIVE,
				validCertifications,
				activeLogs,
				historyByGroup
		);
	}

	@Transactional
	public int refreshAllBatchStatuses() {
		LocalDateTime now = LocalDateTime.now(clock);
		LocalDate today = now.toLocalDate();
		List<ProductBatch> candidates = productBatchRepository.findAllNotInStatusesWithProduct(TERMINAL_STATUSES);

		int updated = 0;
		for (ProductBatch batch : candidates) {
			BatchStatus newStatus = batchStatusResolver.resolveStatus(
					batch, batch.getSku(), batch.getSku().getProduct(), today);
			if (newStatus != batch.getStatus()) {
				batch.setStatus(newStatus);
				batch.setUpdatedAt(now);
				productBatchRepository.save(batch);
				updated++;
			}
		}
		if (updated > 0) {
			auditService.record(
					null,
					"SYSTEM",
					"INVENTORY",
					"BATCH_STATUS_DAILY_REFRESH",
					"product_batches",
					AuditSeverity.INFO,
					"updatedCount=" + updated + ", date=" + today
			);
		}
		return updated;
	}

	private ProductBatch lockBatchOrThrow(Long batchId) {
		List<ProductBatch> locked = productBatchRepository.findByIdInForUpdateOrderByIdAsc(List.of(batchId));
		if (locked.isEmpty()) {
			throw new BusinessException("BATCH_NOT_FOUND", HttpStatus.NOT_FOUND, "Không tìm thấy lô hàng");
		}
		return locked.get(0);
	}

	private String uploadEvidenceIfPresent(MultipartFile evidence) {
		if (evidence == null || evidence.isEmpty()) {
			return null;
		}
		return storageGateway.upload(evidence, "cultivation-logs");
	}

	private String generateUniqueBatchCode(LocalDate today) {
		String prefix = "AT-" + today.format(CODE_DATE_FORMAT) + "-";
		String candidate;
		do {
			candidate = prefix + UUID.randomUUID().toString().substring(0, 6).toUpperCase(Locale.ROOT);
		} while (productBatchRepository.existsByBatchCode(candidate));
		return candidate;
	}

	private String generateUniqueQrToken() {
		String candidate;
		do {
			candidate = UUID.randomUUID().toString().replace("-", "");
		} while (productBatchRepository.existsByQrToken(candidate));
		return candidate;
	}

	private String generateUniqueVoucherCode(LocalDate today) {
		String prefix = "ADJ-" + today.format(CODE_DATE_FORMAT) + "-";
		String candidate;
		do {
			candidate = prefix + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
		} while (inventoryAdjustmentRepository.existsByVoucherCode(candidate));
		return candidate;
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}

	private static String trimToNull(String value) {
		if (value == null) {
			return null;
		}
		String trimmed = value.trim();
		return trimmed.isEmpty() ? null : trimmed;
	}

	public record CreateBatchCommand(
			String batchCode,
			Long farmId,
			Long skuId,
			LocalDate harvestDate,
			LocalDate expiryDate,
			int receivedQty,
			String dataSourceLabel,
			String note
	) {
	}

	public record UpdateBatchCommand(
			Long farmId,
			Long skuId,
			LocalDate harvestDate,
			LocalDate expiryDate,
			String note
	) {
	}

	public record AppendLogCommand(
			Long batchId,
			CultivationStage stage,
			LocalDate activityDate,
			String description,
			String correctionReason
	) {
	}

	public record StockAdjustCommand(
			Long batchId,
			AdjustmentReason reason,
			int deltaQty,
			String note,
			Long relatedOrderId
	) {
	}
}
