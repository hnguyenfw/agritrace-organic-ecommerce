package iostar.vn.catalog;

import iostar.vn.common.AuditService;
import iostar.vn.common.AuditSeverity;
import iostar.vn.common.BusinessException;
import iostar.vn.common.SlugUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class CatalogService {

	private static final String OUT_OF_STOCK_LABEL = "Tạm hết hàng";
	private static final String IN_STOCK_LABEL = "Còn hàng";

	private final CategoryRepository categoryRepository;
	private final ProductRepository productRepository;
	private final ProductImageRepository productImageRepository;
	private final ProductSkuRepository productSkuRepository;
	private final StorageGateway storageGateway;
	private final AuditService auditService;
	private final Clock clock;

	@Transactional
	public Category saveCategory(CategoryCommand cmd, Long actorId, String actorEmail) {
		if (cmd == null || isBlank(cmd.name())) {
			throw new BusinessException("INVALID_CATEGORY_NAME", HttpStatus.BAD_REQUEST, "Tên danh mục không được để trống");
		}
		LocalDateTime now = LocalDateTime.now(clock);
		boolean isNew = cmd.id() == null;

		Category category;
		if (isNew) {
			category = Category.builder()
					.createdAt(now)
					.build();
		} else {
			category = categoryRepository.findById(cmd.id())
					.orElseThrow(() -> new BusinessException("CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND, "Không tìm thấy danh mục"));
		}

		String slugSource = isBlank(cmd.slug()) ? cmd.name() : cmd.slug();
		String uniqueSlug = generateUniqueCategorySlug(slugSource, cmd.id());

		category.setName(cmd.name().trim());
		category.setSlug(uniqueSlug);
		category.setDescription(trimToNull(cmd.description()));
		if (!isBlank(cmd.imageUrl())) {
			category.setImageUrl(cmd.imageUrl().trim());
		}
		category.setSortOrder(cmd.sortOrder() != null ? cmd.sortOrder() : (isNew ? 0 : category.getSortOrder()));
		category.setActive(cmd.active() != null ? cmd.active() : (isNew || category.isActive()));
		category.setUpdatedAt(now);

		Category saved = categoryRepository.save(category);
		auditService.record(
				actorId,
				actorEmail,
				"CATALOG",
				isNew ? "CATEGORY_CREATE" : "CATEGORY_UPDATE",
				"category:" + saved.getId(),
				AuditSeverity.INFO,
				"slug=" + saved.getSlug() + ", name=" + saved.getName() + ", active=" + saved.isActive()
		);
		return saved;
	}

	@Transactional
	public Product saveProductWithImages(ProductCommand cmd, List<MultipartFile> files, Long actorId, String actorEmail) {
		if (cmd == null || isBlank(cmd.name())) {
			throw new BusinessException("INVALID_PRODUCT_NAME", HttpStatus.BAD_REQUEST, "Tên sản phẩm không được để trống");
		}
		if (cmd.categoryId() == null) {
			throw new BusinessException("INVALID_CATEGORY", HttpStatus.BAD_REQUEST, "Vui lòng chọn danh mục sản phẩm");
		}
		if (cmd.deliveryGroup() == null) {
			throw new BusinessException("INVALID_DELIVERY_GROUP", HttpStatus.BAD_REQUEST, "Vui lòng chọn nhóm giao hàng");
		}

		Category category = categoryRepository.findById(cmd.categoryId())
				.orElseThrow(() -> new BusinessException("CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND, "Không tìm thấy danh mục"));

		LocalDateTime now = LocalDateTime.now(clock);
		boolean isNew = cmd.id() == null;

		Product product;
		if (isNew) {
			product = Product.builder()
					.createdAt(now)
					.build();
		} else {
			product = productRepository.findById(cmd.id())
					.orElseThrow(() -> new BusinessException("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND, "Không tìm thấy sản phẩm"));
		}

		String slugSource = isBlank(cmd.slug()) ? cmd.name() : cmd.slug();
		String uniqueSlug = generateUniqueProductSlug(slugSource, cmd.id());

		product.setCategory(category);
		product.setName(cmd.name().trim());
		product.setSlug(uniqueSlug);
		product.setShortDescription(trimToNull(cmd.shortDescription()));
		product.setDescription(trimToNull(cmd.description()));
		product.setOrigin(trimToNull(cmd.origin()));
		product.setDeliveryGroup(cmd.deliveryGroup());
		product.setStatus(cmd.status() != null ? cmd.status() : (isNew ? ProductStatus.ACTIVE : product.getStatus()));
		product.setFeatured(cmd.featured() != null ? cmd.featured() : (!isNew && product.isFeatured()));
		product.setUpdatedAt(now);

		Product saved = productRepository.save(product);

		int uploadedCount = 0;
		if (files != null && !files.isEmpty()) {
			int nextOrder = (int) productImageRepository.countByProductId(saved.getId());
			boolean needsPrimary = isBlank(saved.getPrimaryImageUrl());

			for (MultipartFile file : files) {
				if (file == null || file.isEmpty()) {
					continue;
				}
				String url = storageGateway.upload(file, "products");
				boolean markPrimary = needsPrimary && uploadedCount == 0;
				ProductImage image = ProductImage.builder()
						.product(saved)
						.imageUrl(url)
						.altText(saved.getName())
						.primaryImage(markPrimary)
						.sortOrder(nextOrder + uploadedCount)
						.createdAt(now)
						.build();
				productImageRepository.save(image);
				if (markPrimary) {
					saved.setPrimaryImageUrl(url);
					saved = productRepository.save(saved);
				}
				uploadedCount++;
			}
		}

		auditService.record(
				actorId,
				actorEmail,
				"CATALOG",
				isNew ? "PRODUCT_CREATE" : "PRODUCT_UPDATE",
				"product:" + saved.getId(),
				AuditSeverity.INFO,
				"slug=" + saved.getSlug()
						+ ", group=" + saved.getDeliveryGroup()
						+ ", status=" + saved.getStatus()
						+ ", imagesUploaded=" + uploadedCount
		);
		return saved;
	}

	@Transactional
	public ProductSku saveSku(SkuCommand cmd, Long actorId, String actorEmail) {
		if (cmd == null || cmd.productId() == null) {
			throw new BusinessException("INVALID_PRODUCT", HttpStatus.BAD_REQUEST, "Vui lòng chọn sản phẩm cho SKU");
		}
		if (isBlank(cmd.skuCode())) {
			throw new BusinessException("INVALID_SKU_CODE", HttpStatus.BAD_REQUEST, "Mã SKU không được để trống");
		}
		if (isBlank(cmd.variantName())) {
			throw new BusinessException("INVALID_VARIANT_NAME", HttpStatus.BAD_REQUEST, "Tên quy cách không được để trống");
		}
		if (isBlank(cmd.unit())) {
			throw new BusinessException("INVALID_UNIT", HttpStatus.BAD_REQUEST, "Đơn vị tính không được để trống");
		}
		if (cmd.priceVnd() <= 0) {
			throw new BusinessException("INVALID_PRICE", HttpStatus.BAD_REQUEST, "Giá bán phải lớn hơn 0");
		}
		if (cmd.compareAtPriceVnd() != null && cmd.compareAtPriceVnd() < cmd.priceVnd()) {
			throw new BusinessException("INVALID_COMPARE_PRICE", HttpStatus.BAD_REQUEST,
					"Giá gốc phải lớn hơn hoặc bằng giá bán");
		}
		int weightGrams = cmd.weightGrams() != null ? cmd.weightGrams() : 500;
		if (weightGrams <= 0) {
			throw new BusinessException("INVALID_WEIGHT", HttpStatus.BAD_REQUEST, "Khối lượng phải lớn hơn 0 gram");
		}

		Product product = productRepository.findById(cmd.productId())
				.orElseThrow(() -> new BusinessException("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND, "Không tìm thấy sản phẩm"));

		String normalizedCode = cmd.skuCode().trim().toUpperCase(Locale.ROOT);
		boolean isNew = cmd.id() == null;
		boolean duplicate = isNew
				? productSkuRepository.existsBySkuCode(normalizedCode)
				: productSkuRepository.existsBySkuCodeAndIdNot(normalizedCode, cmd.id());
		if (duplicate) {
			throw new BusinessException("DUPLICATE_SKU_CODE", HttpStatus.CONFLICT, "Mã SKU đã tồn tại");
		}

		LocalDateTime now = LocalDateTime.now(clock);
		ProductSku sku;
		if (isNew) {
			sku = ProductSku.builder()
					.createdAt(now)
					.build();
		} else {
			sku = productSkuRepository.findById(cmd.id())
					.orElseThrow(() -> new BusinessException("SKU_NOT_FOUND", HttpStatus.NOT_FOUND, "Không tìm thấy SKU"));
		}

		sku.setProduct(product);
		sku.setSkuCode(normalizedCode);
		sku.setVariantName(cmd.variantName().trim());
		sku.setUnit(cmd.unit().trim());
		sku.setPriceVnd(cmd.priceVnd());
		sku.setCompareAtPriceVnd(cmd.compareAtPriceVnd());
		sku.setWeightGrams(weightGrams);
		sku.setActive(cmd.active() != null ? cmd.active() : (isNew || sku.isActive()));
		sku.setUpdatedAt(now);

		ProductSku saved = productSkuRepository.save(sku);
		auditService.record(
				actorId,
				actorEmail,
				"CATALOG",
				isNew ? "SKU_CREATE" : "SKU_UPDATE",
				"sku:" + saved.getId(),
				AuditSeverity.INFO,
				"skuCode=" + saved.getSkuCode() + ", productId=" + product.getId() + ", priceVnd=" + saved.getPriceVnd()
		);
		return saved;
	}

	@Transactional(readOnly = true)
	public List<ProductCardView> searchStorefront(
			String query,
			String categorySlug,
			DeliveryGroup group,
			Long minPrice,
			Long maxPrice,
			Boolean inStockOnly,
			Map<Long, Integer> skuAvailableMap
	) {
		return searchStorefront(
				query, categorySlug, group, minPrice, maxPrice,
				inStockOnly, skuAvailableMap, Map.of());
	}

	@Transactional(readOnly = true)
	public List<ProductCardView> searchStorefront(
			String query,
			String categorySlug,
			DeliveryGroup group,
			Long minPrice,
			Long maxPrice,
			Boolean inStockOnly,
			Map<Long, Integer> skuAvailableMap,
			Map<Long, String> supplyFarmLabelByProductId
	) {
		List<Product> activeProducts = productRepository.findByStatusWithCategory(ProductStatus.ACTIVE);
		if (activeProducts.isEmpty()) {
			return List.of();
		}

		Map<Long, Integer> stockMap = skuAvailableMap != null ? skuAvailableMap : Map.of();
		List<Long> productIds = activeProducts.stream().map(Product::getId).toList();
		Map<Long, List<ProductSku>> skusByProduct = new HashMap<>();
		for (ProductSku sku : productSkuRepository.findByProductIdInAndActiveTrue(productIds)) {
			skusByProduct.computeIfAbsent(sku.getProduct().getId(), ignored -> new ArrayList<>()).add(sku);
		}

		String normalizedQuery = trimToNull(query);
		String lowerQuery = normalizedQuery != null ? normalizedQuery.toLowerCase(Locale.ROOT) : null;
		String slugQuery = normalizedQuery != null ? SlugUtil.toSlug(normalizedQuery) : null;
		String normalizedCategorySlug = trimToNull(categorySlug);

		record RankedCard(ProductCardView view, LocalDateTime createdAt) {
		}

		List<RankedCard> matched = new ArrayList<>();
		for (Product product : activeProducts) {
			if (group != null && product.getDeliveryGroup() != group) {
				continue;
			}
			if (normalizedCategorySlug != null
					&& !product.getCategory().getSlug().equalsIgnoreCase(normalizedCategorySlug)) {
				continue;
			}
			if (lowerQuery != null && !matchesQuery(product, lowerQuery, slugQuery)) {
				continue;
			}

			List<ProductSku> activeSkus = skusByProduct.getOrDefault(product.getId(), List.of());
			Long minSkuPrice = null;
			Long maxSkuPrice = null;
			boolean priceMatch = (minPrice == null && maxPrice == null);
			int availableTotal = 0;

			for (ProductSku sku : activeSkus) {
				long price = sku.getPriceVnd();
				if (minSkuPrice == null || price < minSkuPrice) {
					minSkuPrice = price;
				}
				if (maxSkuPrice == null || price > maxSkuPrice) {
					maxSkuPrice = price;
				}
				boolean gteMin = minPrice == null || price >= minPrice;
				boolean lteMax = maxPrice == null || price <= maxPrice;
				if (gteMin && lteMax) {
					priceMatch = true;
				}
				availableTotal += Math.max(0, stockMap.getOrDefault(sku.getId(), 0));
			}

			if (!priceMatch) {
				continue;
			}

			boolean outOfStock = availableTotal <= 0;
			if (Boolean.TRUE.equals(inStockOnly) && outOfStock) {
				continue;
			}

			String stockLabel = outOfStock ? OUT_OF_STOCK_LABEL : IN_STOCK_LABEL;
			String supplyFarmLabel = supplyFarmLabelByProductId != null
					? supplyFarmLabelByProductId.get(product.getId())
					: null;
			ProductCardView card = new ProductCardView(
					product.getId(),
					product.getName(),
					product.getSlug(),
					product.getShortDescription(),
					product.getCategory().getName(),
					product.getCategory().getSlug(),
					product.getOrigin(),
					supplyFarmLabel,
					product.getDeliveryGroup(),
					product.getStatus(),
					product.isFeatured(),
					product.getPrimaryImageUrl(),
					minSkuPrice,
					maxSkuPrice,
					availableTotal,
					outOfStock,
					stockLabel
			);
			matched.add(new RankedCard(card, product.getCreatedAt()));
		}

		matched.sort(Comparator
				.comparing((RankedCard r) -> r.view().outOfStock())
				.thenComparing((RankedCard r) -> !r.view().featured())
				.thenComparing(RankedCard::createdAt, Comparator.nullsLast(Comparator.reverseOrder()))
				.thenComparing((RankedCard r) -> r.view().productId(), Comparator.reverseOrder()));

		return matched.stream().map(RankedCard::view).toList();
	}

	@Transactional(readOnly = true)
	public Product getProductDetailBySlug(String slug) {
		if (isBlank(slug)) {
			throw new BusinessException("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND, "Không tìm thấy sản phẩm");
		}
		return productRepository.findBySlugWithCategory(slug.trim())
				.orElseThrow(() -> new BusinessException("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND, "Không tìm thấy sản phẩm"));
	}

	@Transactional(readOnly = true)
	public List<Category> listCategories(boolean activeOnly) {
		return activeOnly
				? categoryRepository.findByActiveTrueOrderBySortOrderAscNameAsc()
				: categoryRepository.findAllByOrderBySortOrderAscNameAsc();
	}

	@Transactional(readOnly = true)
	public List<ProductImage> listProductImages(Long productId) {
		return productImageRepository.findByProductIdOrderBySortOrderAscIdAsc(productId);
	}

	@Transactional(readOnly = true)
	public List<ProductSku> listProductSkus(Long productId, boolean activeOnly) {
		return activeOnly
				? productSkuRepository.findByProductIdAndActiveTrueOrderByPriceVndAscIdAsc(productId)
				: productSkuRepository.findByProductIdOrderByIdAsc(productId);
	}

	private String generateUniqueCategorySlug(String source, Long currentId) {
		String base = SlugUtil.toSlug(source);
		if (base.isBlank()) {
			throw new BusinessException("INVALID_SLUG", HttpStatus.BAD_REQUEST, "Không thể tạo đường dẫn từ tên danh mục");
		}
		String candidate = base;
		int suffix = 2;
		while (currentId == null
				? categoryRepository.existsBySlug(candidate)
				: categoryRepository.existsBySlugAndIdNot(candidate, currentId)) {
			candidate = base + "-" + suffix++;
		}
		return candidate;
	}

	private String generateUniqueProductSlug(String source, Long currentId) {
		String base = SlugUtil.toSlug(source);
		if (base.isBlank()) {
			throw new BusinessException("INVALID_SLUG", HttpStatus.BAD_REQUEST, "Không thể tạo đường dẫn từ tên sản phẩm");
		}
		String candidate = base;
		int suffix = 2;
		while (currentId == null
				? productRepository.existsBySlug(candidate)
				: productRepository.existsBySlugAndIdNot(candidate, currentId)) {
			candidate = base + "-" + suffix++;
		}
		return candidate;
	}

	private static boolean matchesQuery(Product product, String lowerQuery, String slugQuery) {
		String[] fields = new String[] {
				product.getName(),
				product.getShortDescription(),
				product.getOrigin(),
				product.getCategory().getName()
		};
		for (String field : fields) {
			if (field == null) {
				continue;
			}
			if (field.toLowerCase(Locale.ROOT).contains(lowerQuery)) {
				return true;
			}
			if (!slugQuery.isBlank() && SlugUtil.toSlug(field).contains(slugQuery)) {
				return true;
			}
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

	public record CategoryCommand(
			Long id,
			String name,
			String slug,
			String description,
			String imageUrl,
			Integer sortOrder,
			Boolean active
	) {
	}

	public record ProductCommand(
			Long id,
			Long categoryId,
			String name,
			String slug,
			String shortDescription,
			String description,
			String origin,
			DeliveryGroup deliveryGroup,
			ProductStatus status,
			Boolean featured
	) {
	}

	public record SkuCommand(
			Long id,
			Long productId,
			String skuCode,
			String variantName,
			String unit,
			long priceVnd,
			Long compareAtPriceVnd,
			Integer weightGrams,
			Boolean active
	) {
	}

	public record ProductCardView(
			Long productId,
			String name,
			String slug,
			String shortDescription,
			String categoryName,
			String categorySlug,
			String origin,
			String farmName,
			DeliveryGroup deliveryGroup,
			ProductStatus status,
			boolean featured,
			String primaryImageUrl,
			Long minPriceVnd,
			Long maxPriceVnd,
			int availableTotal,
			boolean outOfStock,
			String stockLabel
	) {
	}
}
