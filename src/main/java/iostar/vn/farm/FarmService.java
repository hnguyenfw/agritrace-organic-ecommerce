package iostar.vn.farm;

import iostar.vn.catalog.Category;
import iostar.vn.catalog.CategoryRepository;
import iostar.vn.catalog.Product;
import iostar.vn.catalog.ProductRepository;
import iostar.vn.catalog.StorageGateway;
import iostar.vn.common.AuditService;
import iostar.vn.common.AuditSeverity;
import iostar.vn.common.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class FarmService {

	private final FarmRepository farmRepository;
	private final FarmCertificationRepository farmCertificationRepository;
	private final CategoryRepository categoryRepository;
	private final ProductRepository productRepository;
	private final StorageGateway storageGateway;
	private final AuditService auditService;
	private final Clock clock;

	@Transactional
	public Farm saveFarm(FarmCommand cmd, Long actorId, String actorEmail) {
		if (cmd == null || isBlank(cmd.code())) {
			throw new BusinessException("INVALID_FARM_CODE", HttpStatus.BAD_REQUEST, "Mã nông trại không được để trống");
		}
		if (isBlank(cmd.name())) {
			throw new BusinessException("INVALID_FARM_NAME", HttpStatus.BAD_REQUEST, "Tên nông trại không được để trống");
		}

		String normalizedCode = cmd.code().trim().toUpperCase(Locale.ROOT);
		boolean isNew = cmd.id() == null;
		boolean duplicate = isNew
				? farmRepository.existsByCode(normalizedCode)
				: farmRepository.existsByCodeAndIdNot(normalizedCode, cmd.id());
		if (duplicate) {
			throw new BusinessException("DUPLICATE_FARM_CODE", HttpStatus.CONFLICT, "Mã nông trại đã tồn tại");
		}

		LocalDateTime now = LocalDateTime.now(clock);
		Farm farm;
		if (isNew) {
			farm = Farm.builder()
					.createdAt(now)
					.build();
		} else {
			farm = farmRepository.findById(cmd.id())
					.orElseThrow(() -> new BusinessException("FARM_NOT_FOUND", HttpStatus.NOT_FOUND, "Không tìm thấy nông trại"));
		}

		farm.setCode(normalizedCode);
		farm.setName(cmd.name().trim());
		farm.setProvince(trimToNull(cmd.province()));
		farm.setAddress(trimToNull(cmd.address()));
		farm.setFarmingArea(trimToNull(cmd.farmingArea()));
		farm.setContactName(trimToNull(cmd.contactName()));
		farm.setContactPhone(trimToNull(cmd.contactPhone()));
		farm.setContactEmail(trimToNull(cmd.contactEmail()));
		farm.setDescription(trimToNull(cmd.description()));
		farm.setActive(cmd.active() != null ? cmd.active() : (isNew || farm.isActive()));
		farm.setUpdatedAt(now);

		Farm saved = farmRepository.save(farm);
		auditService.record(
				actorId,
				actorEmail,
				"FARM",
				isNew ? "FARM_CREATE" : "FARM_UPDATE",
				"farm:" + saved.getId(),
				AuditSeverity.INFO,
				"code=" + saved.getCode() + ", name=" + saved.getName() + ", active=" + saved.isActive()
		);
		return saved;
	}

	@Transactional
	public FarmCertification saveCertification(CertificationCommand cmd, Long actorId, String actorEmail) {
		return saveCertification(cmd, null, actorId, actorEmail);
	}

	@Transactional
	public FarmCertification saveCertification(
			CertificationCommand cmd,
			MultipartFile document,
			Long actorId,
			String actorEmail
	) {
		if (cmd == null || cmd.farmId() == null) {
			throw new BusinessException("INVALID_FARM", HttpStatus.BAD_REQUEST, "Vui lòng chọn nông trại");
		}
		if (cmd.type() == null) {
			throw new BusinessException("INVALID_CERT_TYPE", HttpStatus.BAD_REQUEST, "Vui lòng chọn loại chứng nhận");
		}
		if (isBlank(cmd.certificateNumber())) {
			throw new BusinessException("INVALID_CERT_NUMBER", HttpStatus.BAD_REQUEST, "Số chứng nhận không được để trống");
		}
		if (cmd.issueDate() == null || cmd.expiryDate() == null) {
			throw new BusinessException("INVALID_CERT_DATES", HttpStatus.BAD_REQUEST, "Vui lòng nhập ngày cấp và ngày hết hạn");
		}
		if (cmd.expiryDate().isBefore(cmd.issueDate())) {
			throw new BusinessException("INVALID_CERT_DATE_RANGE", HttpStatus.BAD_REQUEST,
					"Ngày hết hạn không được trước ngày cấp");
		}
		if (cmd.scopeType() == null) {
			throw new BusinessException("INVALID_CERT_SCOPE", HttpStatus.BAD_REQUEST, "Vui lòng chọn phạm vi áp dụng chứng nhận");
		}

		Farm farm = farmRepository.findById(cmd.farmId())
				.orElseThrow(() -> new BusinessException("FARM_NOT_FOUND", HttpStatus.NOT_FOUND, "Không tìm thấy nông trại"));

		Set<Category> categories = new LinkedHashSet<>();
		Set<Product> products = new LinkedHashSet<>();

		switch (cmd.scopeType()) {
			case ALL_FARM -> {
				// No category/product scope restrictions
			}
			case CATEGORY -> {
				if (cmd.categoryIds() == null || cmd.categoryIds().isEmpty()) {
					throw new BusinessException("INVALID_CERT_SCOPE_CATEGORIES", HttpStatus.BAD_REQUEST,
							"Chứng nhận theo danh mục phải chọn ít nhất một danh mục");
				}
				List<Category> found = categoryRepository.findAllById(cmd.categoryIds());
				if (found.size() != cmd.categoryIds().size()) {
					throw new BusinessException("CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND,
							"Một hoặc nhiều danh mục áp dụng không tồn tại");
				}
				categories.addAll(found);
			}
			case PRODUCT -> {
				if (cmd.productIds() == null || cmd.productIds().isEmpty()) {
					throw new BusinessException("INVALID_CERT_SCOPE_PRODUCTS", HttpStatus.BAD_REQUEST,
							"Chứng nhận theo sản phẩm phải chọn ít nhất một sản phẩm");
				}
				List<Product> found = productRepository.findAllById(cmd.productIds());
				if (found.size() != cmd.productIds().size()) {
					throw new BusinessException("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND,
							"Một hoặc nhiều sản phẩm áp dụng không tồn tại");
				}
				products.addAll(found);
			}
		}

		String documentUrl = trimToNull(cmd.documentUrl());
		if (document != null && !document.isEmpty()) {
			documentUrl = storageGateway.upload(document, "certifications");
		}

		LocalDateTime now = LocalDateTime.now(clock);
		boolean isNew = cmd.id() == null;
		FarmCertification cert;
		if (isNew) {
			cert = FarmCertification.builder()
					.status(CertificationStatus.ACTIVE)
					.createdAt(now)
					.build();
		} else {
			cert = farmCertificationRepository.findByIdWithScopes(cmd.id())
					.orElseThrow(() -> new BusinessException("CERT_NOT_FOUND", HttpStatus.NOT_FOUND, "Không tìm thấy chứng nhận"));
		}

		cert.setFarm(farm);
		cert.setType(cmd.type());
		cert.setCertificateNumber(cmd.certificateNumber().trim());
		cert.setIssuer(trimToNull(cmd.issuer()));
		cert.setIssueDate(cmd.issueDate());
		cert.setExpiryDate(cmd.expiryDate());
		cert.setScopeType(cmd.scopeType());
		if (documentUrl != null) {
			cert.setDocumentUrl(documentUrl);
		}
		cert.setNote(trimToNull(cmd.note()));
		cert.getScopedCategories().clear();
		cert.getScopedCategories().addAll(categories);
		cert.getScopedProducts().clear();
		cert.getScopedProducts().addAll(products);
		cert.setUpdatedAt(now);

		FarmCertification saved = farmCertificationRepository.save(cert);
		auditService.record(
				actorId,
				actorEmail,
				"FARM",
				isNew ? "CERT_CREATE" : "CERT_UPDATE",
				"certification:" + saved.getId(),
				AuditSeverity.INFO,
				"farmId=" + farm.getId()
						+ ", type=" + saved.getType()
						+ ", number=" + saved.getCertificateNumber()
						+ ", scope=" + saved.getScopeType()
		);
		return saved;
	}

	@Transactional
	public FarmCertification revokeCertification(Long certId, String reason, Long actorId, String actorEmail) {
		if (certId == null) {
			throw new BusinessException("INVALID_CERT_ID", HttpStatus.BAD_REQUEST, "Mã chứng nhận không hợp lệ");
		}
		if (isBlank(reason)) {
			throw new BusinessException("REVOKE_REASON_REQUIRED", HttpStatus.BAD_REQUEST, "Vui lòng nhập lý do thu hồi chứng nhận");
		}

		FarmCertification cert = farmCertificationRepository.findByIdWithScopes(certId)
				.orElseThrow(() -> new BusinessException("CERT_NOT_FOUND", HttpStatus.NOT_FOUND, "Không tìm thấy chứng nhận"));

		LocalDateTime now = LocalDateTime.now(clock);
		cert.setStatus(CertificationStatus.REVOKED);
		cert.setRevokedReason(reason.trim());
		cert.setRevokedAt(now);
		cert.setUpdatedAt(now);

		FarmCertification saved = farmCertificationRepository.save(cert);
		auditService.record(
				actorId,
				actorEmail,
				"FARM",
				"CERT_REVOKE",
				"certification:" + saved.getId(),
				AuditSeverity.WARNING,
				"number=" + saved.getCertificateNumber() + ", reason=" + saved.getRevokedReason()
		);
		return saved;
	}

	@Transactional(readOnly = true)
	public List<FarmCertification> findValidCertificationsForBatch(Farm farm, Product product, LocalDate harvestDate) {
		if (farm == null || farm.getId() == null || product == null || harvestDate == null) {
			return List.of();
		}
		List<FarmCertification> activeCerts = farmCertificationRepository
				.findByFarmIdAndStatusWithScopes(farm.getId(), CertificationStatus.ACTIVE);

		return activeCerts.stream()
				.filter(cert -> cert.getStatus() == CertificationStatus.ACTIVE)
				.filter(cert -> !harvestDate.isBefore(cert.getIssueDate()) && !harvestDate.isAfter(cert.getExpiryDate()))
				.filter(cert -> matchesScope(cert, product))
				.toList();
	}

	@Transactional(readOnly = true)
	public List<Farm> listFarms(boolean activeOnly) {
		return activeOnly
				? farmRepository.findByActiveTrueOrderByNameAsc()
				: farmRepository.findAllByOrderByNameAsc();
	}

	@Transactional(readOnly = true)
	public Farm getFarm(Long farmId) {
		return farmRepository.findById(farmId)
				.orElseThrow(() -> new BusinessException("FARM_NOT_FOUND", HttpStatus.NOT_FOUND, "Không tìm thấy nông trại"));
	}

	@Transactional(readOnly = true)
	public List<FarmCertification> listCertifications(Long farmId) {
		return farmCertificationRepository.findByFarmIdWithScopes(farmId);
	}

	private static boolean matchesScope(FarmCertification cert, Product product) {
		if (cert.getScopeType() == CertificationScopeType.ALL_FARM) {
			return true;
		}
		if (cert.getScopeType() == CertificationScopeType.CATEGORY) {
			Long categoryId = product.getCategory() != null ? product.getCategory().getId() : null;
			return categoryId != null && cert.getScopedCategories().stream()
					.anyMatch(c -> Objects.equals(c.getId(), categoryId));
		}
		if (cert.getScopeType() == CertificationScopeType.PRODUCT) {
			Long productId = product.getId();
			return productId != null && cert.getScopedProducts().stream()
					.anyMatch(p -> Objects.equals(p.getId(), productId));
		}
		return false;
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

	public record FarmCommand(
			Long id,
			String code,
			String name,
			String province,
			String address,
			String farmingArea,
			String contactName,
			String contactPhone,
			String contactEmail,
			String description,
			Boolean active
	) {
	}

	public record CertificationCommand(
			Long id,
			Long farmId,
			CertificationType type,
			String certificateNumber,
			String issuer,
			LocalDate issueDate,
			LocalDate expiryDate,
			CertificationScopeType scopeType,
			Set<Long> categoryIds,
			Set<Long> productIds,
			String documentUrl,
			String note
	) {
	}
}
