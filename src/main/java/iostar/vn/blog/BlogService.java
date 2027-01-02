package iostar.vn.blog;

import iostar.vn.auth.User;
import iostar.vn.auth.UserRepository;
import iostar.vn.catalog.Product;
import iostar.vn.catalog.ProductRepository;
import iostar.vn.catalog.ProductSku;
import iostar.vn.catalog.ProductSkuRepository;
import iostar.vn.catalog.ProductStatus;
import iostar.vn.catalog.StorageGateway;
import iostar.vn.common.AuditService;
import iostar.vn.common.AuditSeverity;
import iostar.vn.common.BusinessException;
import iostar.vn.common.SlugUtil;
import iostar.vn.config.HybridProperties;
import iostar.vn.inventory.InventoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class BlogService {

	private static final int DEFAULT_PAGE_SIZE = 10;
	private static final int MAX_PAGE_SIZE = 50;
	private static final String OUT_OF_STOCK_LABEL = "Tạm hết hàng";
	private static final String IN_STOCK_LABEL = "Còn hàng";
	private static final String INACTIVE_LABEL = "Ngừng kinh doanh";

	private final BlogCategoryRepository blogCategoryRepository;
	private final BlogPostRepository blogPostRepository;
	private final BlogPostProductRepository blogPostProductRepository;
	private final UserRepository userRepository;
	private final ProductRepository productRepository;
	private final ProductSkuRepository productSkuRepository;
	private final InventoryService inventoryService;
	private final StorageGateway storageGateway;
	private final AuditService auditService;
	private final HybridProperties hybridProperties;
	private final Clock clock;

	// --- Categories ---

	@Transactional(readOnly = true)
	public List<BlogDtos.CategoryDto> listCategories(boolean activeOnly) {
		List<BlogCategory> categories = activeOnly
				? blogCategoryRepository.findByActiveTrueOrderByNameAsc()
				: blogCategoryRepository.findAllByOrderByNameAsc();
		return categories.stream().map(BlogService::toCategoryDto).toList();
	}

	@Transactional
	public BlogDtos.CategoryDto createCategory(BlogDtos.CategoryRequest req, Long actorId, String actorEmail) {
		String name = requireCleanText(req != null ? req.name() : null, "INVALID_BLOG_CATEGORY_NAME",
				"Tên chuyên mục Blog không được để trống");
		String slugSource = isBlank(req.slug()) ? name : req.slug();
		String slug = generateUniqueCategorySlug(slugSource, null);
		LocalDateTime now = LocalDateTime.now(clock);

		BlogCategory saved = blogCategoryRepository.save(BlogCategory.builder()
				.name(name)
				.slug(slug)
				.description(BlogHtmlSanitizer.sanitizePlainText(req.description()))
				.active(req.active() == null || req.active())
				.createdAt(now)
				.updatedAt(now)
				.build());

		auditService.record(actorId, actorEmail, "BLOG", "BLOG_CATEGORY_CREATE",
				"blog_category:" + saved.getId(), AuditSeverity.INFO,
				"slug=" + saved.getSlug() + ", name=" + saved.getName());
		return toCategoryDto(saved);
	}

	@Transactional
	public BlogDtos.CategoryDto updateCategory(Long id, BlogDtos.CategoryRequest req, Long actorId, String actorEmail) {
		BlogCategory category = blogCategoryRepository.findById(id)
				.orElseThrow(() -> new BusinessException("BLOG_CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy chuyên mục Blog"));
		String name = requireCleanText(req != null ? req.name() : null, "INVALID_BLOG_CATEGORY_NAME",
				"Tên chuyên mục Blog không được để trống");
		String slugSource = isBlank(req.slug()) ? name : req.slug();
		String slug = generateUniqueCategorySlug(slugSource, id);

		category.setName(name);
		category.setSlug(slug);
		category.setDescription(BlogHtmlSanitizer.sanitizePlainText(req.description()));
		if (req.active() != null) {
			category.setActive(req.active());
		}
		category.setUpdatedAt(LocalDateTime.now(clock));

		BlogCategory saved = blogCategoryRepository.save(category);
		auditService.record(actorId, actorEmail, "BLOG", "BLOG_CATEGORY_UPDATE",
				"blog_category:" + saved.getId(), AuditSeverity.INFO,
				"slug=" + saved.getSlug() + ", active=" + saved.isActive());
		return toCategoryDto(saved);
	}

	@Transactional
	public void deleteCategory(Long id, Long actorId, String actorEmail) {
		BlogCategory category = blogCategoryRepository.findById(id)
				.orElseThrow(() -> new BusinessException("BLOG_CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy chuyên mục Blog"));
		if (blogPostRepository.existsByCategoryId(id)) {
			throw new BusinessException("BLOG_CATEGORY_IN_USE", HttpStatus.CONFLICT,
					"Không thể xóa chuyên mục đang có bài viết tham chiếu");
		}
		blogCategoryRepository.delete(category);
		auditService.record(actorId, actorEmail, "BLOG", "BLOG_CATEGORY_DELETE",
				"blog_category:" + id, AuditSeverity.WARNING, "slug=" + category.getSlug());
	}

	// --- Admin Posts ---

	@Transactional(readOnly = true)
	public BlogDtos.PostPageDto listAdminPosts(
			BlogPostStatus status,
			Long categoryId,
			BlogPostType postType,
			Integer page,
			Integer size
	) {
		Page<BlogPost> result = blogPostRepository.findByFilters(
				status, categoryId, postType, toPageRequest(page, size));
		return toPostPageDto(result);
	}

	@Transactional(readOnly = true)
	public BlogDtos.PostDetailDto getAdminPost(Long id) {
		BlogPost post = blogPostRepository.findById(id)
				.orElseThrow(() -> new BusinessException("BLOG_POST_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy bài viết"));
		return toPostDetailDto(post, true);
	}

	@Transactional
	public BlogDtos.PostDetailDto createPost(BlogDtos.PostRequest req, Long authorId, String actorEmail) {
		User author = userRepository.findById(authorId)
				.orElseThrow(() -> new BusinessException("AUTHOR_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy tài khoản tác giả"));
		LocalDateTime now = LocalDateTime.now(clock);
		BlogPost post = BlogPost.builder()
				.author(author)
				.createdAt(now)
				.build();

		applyPostRequest(post, req, null, now);
		BlogPost saved = blogPostRepository.save(post);
		if (req.relatedProducts() != null) {
			syncRelatedProducts(saved, req.relatedProducts());
		}

		auditService.record(authorId, actorEmail, "BLOG", "BLOG_POST_CREATE",
				"blog_post:" + saved.getId(), AuditSeverity.INFO,
				"slug=" + saved.getSlug() + ", type=" + saved.getPostType() + ", status=" + saved.getStatus());
		return toPostDetailDto(saved, true);
	}

	@Transactional
	public BlogDtos.PostDetailDto updatePost(Long id, BlogDtos.PostRequest req, Long actorId, String actorEmail) {
		BlogPost post = blogPostRepository.findById(id)
				.orElseThrow(() -> new BusinessException("BLOG_POST_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy bài viết"));
		LocalDateTime now = LocalDateTime.now(clock);

		applyPostRequest(post, req, id, now);
		BlogPost saved = blogPostRepository.save(post);
		if (req.relatedProducts() != null) {
			syncRelatedProducts(saved, req.relatedProducts());
		}

		auditService.record(actorId, actorEmail, "BLOG", "BLOG_POST_UPDATE",
				"blog_post:" + saved.getId(), AuditSeverity.INFO,
				"slug=" + saved.getSlug() + ", type=" + saved.getPostType() + ", status=" + saved.getStatus());
		return toPostDetailDto(saved, true);
	}

	@Transactional
	public BlogDtos.PostDetailDto publishPost(Long id, Long actorId, String actorEmail) {
		BlogPost post = blogPostRepository.findById(id)
				.orElseThrow(() -> new BusinessException("BLOG_POST_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy bài viết"));
		validatePublishRequirements(post);

		LocalDateTime now = LocalDateTime.now(clock);
		post.setStatus(BlogPostStatus.PUBLISHED);
		if (post.getPublishedAt() == null) {
			post.setPublishedAt(now);
		}
		post.setUpdatedAt(now);
		BlogPost saved = blogPostRepository.save(post);

		auditService.record(actorId, actorEmail, "BLOG", "BLOG_POST_PUBLISH",
				"blog_post:" + saved.getId(), AuditSeverity.INFO,
				"slug=" + saved.getSlug() + ", publishedAt=" + saved.getPublishedAt());
		return toPostDetailDto(saved, true);
	}

	@Transactional
	public BlogDtos.PostDetailDto archivePost(Long id, Long actorId, String actorEmail) {
		BlogPost post = blogPostRepository.findById(id)
				.orElseThrow(() -> new BusinessException("BLOG_POST_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy bài viết"));
		post.setStatus(BlogPostStatus.ARCHIVED);
		post.setUpdatedAt(LocalDateTime.now(clock));
		BlogPost saved = blogPostRepository.save(post);

		auditService.record(actorId, actorEmail, "BLOG", "BLOG_POST_ARCHIVE",
				"blog_post:" + saved.getId(), AuditSeverity.WARNING,
				"slug=" + saved.getSlug());
		return toPostDetailDto(saved, true);
	}

	@Transactional
	public String uploadCoverImage(MultipartFile file, Long actorId, String actorEmail) {
		if (file == null || file.isEmpty()) {
			throw new BusinessException("INVALID_COVER_IMAGE", HttpStatus.BAD_REQUEST,
					"Vui lòng chọn ảnh đại diện hợp lệ");
		}
		String url = storageGateway.upload(file, "blog");
		auditService.record(actorId, actorEmail, "BLOG", "BLOG_COVER_UPLOAD",
				url, AuditSeverity.INFO, "Tải lên ảnh đại diện bài viết");
		return url;
	}

	// --- Public Posts (Published only, publishedAt <= now) ---

	@Transactional(readOnly = true)
	public BlogDtos.PostPageDto listPublicPosts(
			String categorySlug,
			BlogPostType postType,
			Integer page,
			Integer size
	) {
		PageRequest pageRequest = toPageRequest(page, size);
		Long categoryId = null;
		if (!isBlank(categorySlug)) {
			BlogCategory category = blogCategoryRepository.findBySlug(categorySlug.trim())
					.orElse(null);
			if (category == null || !category.isActive()) {
				return new BlogDtos.PostPageDto(
						List.of(), pageRequest.getPageNumber(), pageRequest.getPageSize(), 0, 0, false, false);
			}
			categoryId = category.getId();
		}

		LocalDateTime now = LocalDateTime.now(clock);
		Page<BlogPost> result = blogPostRepository.findPublicPosts(
				BlogPostStatus.PUBLISHED, now, categoryId, postType, pageRequest);
		return toPostPageDto(result);
	}

	@Transactional(readOnly = true)
	public BlogDtos.PostDetailDto getPublicPostBySlug(String slug) {
		if (isBlank(slug)) {
			throw new BusinessException("BLOG_POST_NOT_FOUND", HttpStatus.NOT_FOUND, "Không tìm thấy bài viết");
		}
		LocalDateTime now = LocalDateTime.now(clock);
		BlogPost post = blogPostRepository.findPublicBySlug(slug.trim(), BlogPostStatus.PUBLISHED, now)
				.orElseThrow(() -> new BusinessException("BLOG_POST_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy bài viết"));
		return toPostDetailDto(post, false);
	}

	@Transactional(readOnly = true)
	public List<BlogDtos.PostSummaryDto> listPublicPostsByProduct(Long productId) {
		LocalDateTime now = LocalDateTime.now(clock);
		return blogPostRepository.findPublicPostsByProductId(productId, BlogPostStatus.PUBLISHED, now)
				.stream()
				.map(BlogService::toPostSummaryDto)
				.toList();
	}

	// --- Internal Helpers (kept simple & readable) ---

	private void applyPostRequest(BlogPost post, BlogDtos.PostRequest req, Long currentId, LocalDateTime now) {
		if (req == null) {
			throw new BusinessException("INVALID_BLOG_REQUEST", HttpStatus.BAD_REQUEST, "Dữ liệu bài viết không hợp lệ");
		}
		if (req.categoryId() == null) {
			throw new BusinessException("INVALID_BLOG_CATEGORY", HttpStatus.BAD_REQUEST, "Vui lòng chọn chuyên mục Blog");
		}
		BlogCategory category = blogCategoryRepository.findById(req.categoryId())
				.orElseThrow(() -> new BusinessException("BLOG_CATEGORY_NOT_FOUND", HttpStatus.NOT_FOUND,
						"Không tìm thấy chuyên mục Blog"));

		String title = requireCleanText(req.title(), "INVALID_BLOG_TITLE", "Tiêu đề bài viết không được để trống");
		String cleanContent = BlogHtmlSanitizer.sanitizeHtml(req.content());
		if (isBlank(cleanContent)) {
			throw new BusinessException("INVALID_BLOG_CONTENT", HttpStatus.BAD_REQUEST,
					"Nội dung bài viết không được để trống");
		}

		String slugSource = isBlank(req.slug()) ? title : req.slug();
		String uniqueSlug = generateUniquePostSlug(slugSource, currentId);

		BlogPostType postType = req.postType() != null ? req.postType() : BlogPostType.ARTICLE;
		BlogPostStatus targetStatus = req.status() != null ? req.status() : BlogPostStatus.DRAFT;

		post.setCategory(category);
		post.setTitle(title);
		post.setSlug(uniqueSlug);
		post.setExcerpt(BlogHtmlSanitizer.sanitizePlainText(req.excerpt()));
		post.setContent(cleanContent);
		post.setCoverImageUrl(validateOptionalUrl(req.coverImageUrl()));
		post.setCoverImageAlt(BlogHtmlSanitizer.sanitizePlainText(req.coverImageAlt()));
		post.setPostType(postType);
		post.setRecipeData(postType == BlogPostType.ARTICLE ? null : sanitizeRecipeData(req.recipeData()));
		post.setStatus(targetStatus);
		post.setSeoTitle(BlogHtmlSanitizer.sanitizePlainText(req.seoTitle()));
		post.setMetaDescription(BlogHtmlSanitizer.sanitizePlainText(req.metaDescription()));
		post.setUpdatedAt(now);

		if (req.publishedAt() != null) {
			post.setPublishedAt(req.publishedAt());
		} else if (targetStatus == BlogPostStatus.PUBLISHED && post.getPublishedAt() == null) {
			post.setPublishedAt(now);
		}

		if (targetStatus == BlogPostStatus.PUBLISHED) {
			validatePublishRequirements(post);
		}
	}

	private void validatePublishRequirements(BlogPost post) {
		if (post.getPostType() != BlogPostType.RECIPE) {
			return;
		}
		RecipeData recipe = post.getRecipeData();
		if (recipe == null) {
			throw new BusinessException("INVALID_RECIPE_DATA", HttpStatus.BAD_REQUEST,
					"Bài viết công thức nấu ăn cần có recipeData hợp lệ trước khi xuất bản");
		}
		if (recipe.getServings() == null || recipe.getServings() <= 0) {
			throw new BusinessException("INVALID_RECIPE_SERVINGS", HttpStatus.BAD_REQUEST,
					"Khẩu phần (servings) phải lớn hơn 0 khi xuất bản công thức");
		}
		if (recipe.getPrepTimeMinutes() == null || recipe.getPrepTimeMinutes() < 0
				|| recipe.getCookTimeMinutes() == null || recipe.getCookTimeMinutes() < 0) {
			throw new BusinessException("INVALID_RECIPE_TIME", HttpStatus.BAD_REQUEST,
					"Thời gian chuẩn bị và nấu không được âm");
		}
		if (recipe.getIngredients() == null || recipe.getIngredients().isEmpty()) {
			throw new BusinessException("INVALID_RECIPE_INGREDIENTS", HttpStatus.BAD_REQUEST,
					"Danh sách nguyên liệu không được để trống khi xuất bản công thức");
		}
		if (recipe.getInstructions() == null || recipe.getInstructions().isEmpty()) {
			throw new BusinessException("INVALID_RECIPE_INSTRUCTIONS", HttpStatus.BAD_REQUEST,
					"Danh sách bước chế biến không được để trống khi xuất bản công thức");
		}
		if (isBlank(post.getCoverImageUrl())) {
			throw new BusinessException("INVALID_RECIPE_COVER", HttpStatus.BAD_REQUEST,
					"Bài viết công thức nấu ăn cần có ảnh đại diện hợp lệ để hỗ trợ Recipe SEO");
		}
	}

	private static RecipeData sanitizeRecipeData(RecipeData raw) {
		if (raw == null) {
			return null;
		}
		List<String> cleanIngredients = cleanStringList(raw.getIngredients());
		List<String> cleanInstructions = cleanStringList(raw.getInstructions());
		return RecipeData.builder()
				.servings(raw.getServings())
				.prepTimeMinutes(raw.getPrepTimeMinutes())
				.cookTimeMinutes(raw.getCookTimeMinutes())
				.ingredients(cleanIngredients)
				.instructions(cleanInstructions)
				.build();
	}

	private static List<String> cleanStringList(List<String> items) {
		List<String> result = new ArrayList<>();
		if (items == null) {
			return result;
		}
		for (String item : items) {
			String clean = BlogHtmlSanitizer.sanitizePlainText(item);
			if (clean != null) {
				result.add(clean);
			}
		}
		return result;
	}

	private void syncRelatedProducts(BlogPost post, List<BlogDtos.PostProductLinkRequest> links) {
		blogPostProductRepository.deleteByPostId(post.getId());
		blogPostProductRepository.flush();

		Set<Long> seenProductIds = new HashSet<>();
		List<BlogPostProduct> toSave = new ArrayList<>();
		int defaultOrder = 0;

		for (BlogDtos.PostProductLinkRequest link : links) {
			if (link == null || link.productId() == null) {
				continue;
			}
			if (!seenProductIds.add(link.productId())) {
				throw new BusinessException("DUPLICATE_BLOG_PRODUCT", HttpStatus.BAD_REQUEST,
						"Sản phẩm #" + link.productId() + " bị trùng trong danh sách liên kết");
			}
			Product product = productRepository.findById(link.productId())
					.orElseThrow(() -> new BusinessException("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND,
							"Không tìm thấy sản phẩm #" + link.productId()));
			int order = link.displayOrder() != null ? link.displayOrder() : defaultOrder;
			toSave.add(BlogPostProduct.builder()
					.post(post)
					.product(product)
					.displayOrder(order)
					.build());
			defaultOrder++;
		}

		if (!toSave.isEmpty()) {
			blogPostProductRepository.saveAll(toSave);
		}
	}

	private BlogDtos.PostDetailDto toPostDetailDto(BlogPost post, boolean includeInactiveProducts) {
		List<BlogDtos.RelatedProductDto> related = loadRelatedProducts(post.getId(), includeInactiveProducts);
		BlogDtos.SeoMetadataDto seo = buildSeoMetadata(post);
		Integer totalTime = post.getRecipeData() != null ? post.getRecipeData().totalTimeMinutes() : null;

		return new BlogDtos.PostDetailDto(
				post.getId(),
				post.getTitle(),
				post.getSlug(),
				post.getExcerpt(),
				post.getContent(),
				post.getCoverImageUrl(),
				post.getCoverImageAlt(),
				post.getPostType().name(),
				post.getRecipeData(),
				totalTime,
				post.getStatus().name(),
				post.getCategory().getId(),
				post.getCategory().getName(),
				post.getCategory().getSlug(),
				post.getAuthor().getId(),
				post.getAuthor().getFullName(),
				post.getCreatedAt(),
				post.getUpdatedAt(),
				post.getPublishedAt(),
				seo,
				related
		);
	}

	private List<BlogDtos.RelatedProductDto> loadRelatedProducts(Long postId, boolean includeInactiveProducts) {
		List<BlogPostProduct> links = blogPostProductRepository.findByPostIdWithProductOrdered(postId);
		if (links.isEmpty()) {
			return List.of();
		}

		// Filter INACTIVE products out of public views; keep ACTIVE out-of-stock products visible
		List<BlogPostProduct> visibleLinks = new ArrayList<>();
		List<Long> activeProductIds = new ArrayList<>();
		for (BlogPostProduct link : links) {
			Product product = link.getProduct();
			if (product.getStatus() == ProductStatus.ACTIVE) {
				visibleLinks.add(link);
				activeProductIds.add(product.getId());
			} else if (includeInactiveProducts) {
				visibleLinks.add(link);
			}
		}

		if (visibleLinks.isEmpty()) {
			return List.of();
		}

		// Reuse existing ProductSkuRepository + InventoryService without rebuilding inventory logic
		Map<Long, List<ProductSku>> skusByProduct = new HashMap<>();
		List<Long> allSkuIds = new ArrayList<>();
		if (!activeProductIds.isEmpty()) {
			for (ProductSku sku : productSkuRepository.findByProductIdInAndActiveTrue(activeProductIds)) {
				skusByProduct.computeIfAbsent(sku.getProduct().getId(), k -> new ArrayList<>()).add(sku);
				allSkuIds.add(sku.getId());
			}
		}
		Map<Long, Integer> availableBySku = allSkuIds.isEmpty()
				? Map.of()
				: inventoryService.getRegularAvailableMapForSkus(allSkuIds);

		List<BlogDtos.RelatedProductDto> result = new ArrayList<>(visibleLinks.size());
		for (BlogPostProduct link : visibleLinks) {
			Product product = link.getProduct();
			boolean isActive = product.getStatus() == ProductStatus.ACTIVE;

			Long minPrice = null;
			int availableQty = 0;
			if (isActive) {
				for (ProductSku sku : skusByProduct.getOrDefault(product.getId(), List.of())) {
					if (minPrice == null || sku.getPriceVnd() < minPrice) {
						minPrice = sku.getPriceVnd();
					}
					availableQty += Math.max(0, availableBySku.getOrDefault(sku.getId(), 0));
				}
			}

			boolean outOfStock = !isActive || availableQty <= 0;
			String stockLabel;
			if (!isActive) {
				stockLabel = INACTIVE_LABEL;
			} else if (outOfStock) {
				stockLabel = OUT_OF_STOCK_LABEL;
			} else {
				stockLabel = IN_STOCK_LABEL;
			}

			result.add(new BlogDtos.RelatedProductDto(
					product.getId(),
					product.getName(),
					product.getSlug(),
					product.getPrimaryImageUrl(),
					minPrice,
					availableQty,
					outOfStock,
					stockLabel,
					isActive && !outOfStock,
					product.getStatus().name(),
					link.getDisplayOrder()
			));
		}
		return result;
	}

	private BlogDtos.SeoMetadataDto buildSeoMetadata(BlogPost post) {
		String baseUrl = normalizedBaseUrl();
		String canonicalUrl = baseUrl + "/blog/" + post.getSlug();
		String seoTitle = !isBlank(post.getSeoTitle()) ? post.getSeoTitle() : post.getTitle();
		String description = !isBlank(post.getMetaDescription()) ? post.getMetaDescription() : post.getExcerpt();
		String ogImage = toAbsoluteUrl(baseUrl, post.getCoverImageUrl());

		Map<String, Object> jsonLd = new LinkedHashMap<>();
		jsonLd.put("@context", "https://schema.org");

		if (post.getPostType() == BlogPostType.RECIPE && post.getRecipeData() != null) {
			RecipeData recipe = post.getRecipeData();
			jsonLd.put("@type", "Recipe");
			jsonLd.put("name", post.getTitle());
			if (!isBlank(description)) {
				jsonLd.put("description", description);
			}
			if (ogImage != null) {
				jsonLd.put("image", List.of(ogImage));
			}
			jsonLd.put("author", Map.of("@type", "Person", "name", post.getAuthor().getFullName()));
			if (post.getPublishedAt() != null) {
				jsonLd.put("datePublished", post.getPublishedAt().toLocalDate().toString());
			}
			if (recipe.getServings() != null) {
				jsonLd.put("recipeYield", recipe.getServings() + " khẩu phần");
			}
			if (recipe.getPrepTimeMinutes() != null) {
				jsonLd.put("prepTime", "PT" + recipe.getPrepTimeMinutes() + "M");
			}
			if (recipe.getCookTimeMinutes() != null) {
				jsonLd.put("cookTime", "PT" + recipe.getCookTimeMinutes() + "M");
			}
			Integer totalMinutes = recipe.totalTimeMinutes();
			if (totalMinutes != null) {
				jsonLd.put("totalTime", "PT" + totalMinutes + "M");
			}
			if (recipe.getIngredients() != null && !recipe.getIngredients().isEmpty()) {
				jsonLd.put("recipeIngredient", recipe.getIngredients());
			}
			if (recipe.getInstructions() != null && !recipe.getInstructions().isEmpty()) {
				List<Map<String, String>> steps = new ArrayList<>();
				for (String step : recipe.getInstructions()) {
					steps.add(Map.of("@type", "HowToStep", "text", step));
				}
				jsonLd.put("recipeInstructions", steps);
			}
		} else {
			jsonLd.put("@type", "BlogPosting");
			jsonLd.put("headline", post.getTitle());
			if (!isBlank(description)) {
				jsonLd.put("description", description);
			}
			if (ogImage != null) {
				jsonLd.put("image", List.of(ogImage));
			}
			jsonLd.put("author", Map.of("@type", "Person", "name", post.getAuthor().getFullName()));
			if (post.getPublishedAt() != null) {
				jsonLd.put("datePublished", post.getPublishedAt().toLocalDate().toString());
			}
			jsonLd.put("dateModified", post.getUpdatedAt().toLocalDate().toString());
			jsonLd.put("mainEntityOfPage", canonicalUrl);
		}

		return new BlogDtos.SeoMetadataDto(
				seoTitle,
				description,
				canonicalUrl,
				"article",
				seoTitle,
				description,
				ogImage,
				jsonLd
		);
	}

	private String generateUniqueCategorySlug(String source, Long currentId) {
		String base = SlugUtil.toSlug(source);
		if (base.isBlank()) {
			throw new BusinessException("INVALID_SLUG", HttpStatus.BAD_REQUEST, "Không thể tạo đường dẫn từ tên chuyên mục");
		}
		String candidate = base;
		int suffix = 2;
		while (currentId == null
				? blogCategoryRepository.existsBySlugIgnoreCase(candidate)
				: blogCategoryRepository.existsBySlugIgnoreCaseAndIdNot(candidate, currentId)) {
			candidate = base + "-" + suffix++;
		}
		return candidate;
	}

	private String generateUniquePostSlug(String source, Long currentId) {
		String base = SlugUtil.toSlug(source);
		if (base.isBlank()) {
			throw new BusinessException("INVALID_SLUG", HttpStatus.BAD_REQUEST, "Không thể tạo đường dẫn từ tiêu đề bài viết");
		}
		String candidate = base;
		int suffix = 2;
		while (currentId == null
				? blogPostRepository.existsBySlugIgnoreCase(candidate)
				: blogPostRepository.existsBySlugIgnoreCaseAndIdNot(candidate, currentId)) {
			candidate = base + "-" + suffix++;
		}
		return candidate;
	}

	private String validateOptionalUrl(String rawUrl) {
		if (isBlank(rawUrl)) {
			return null;
		}
		String clean = BlogHtmlSanitizer.sanitizeUrl(rawUrl);
		if (clean == null) {
			throw new BusinessException("INVALID_IMAGE_URL", HttpStatus.BAD_REQUEST,
					"Đường dẫn ảnh không hợp lệ (chỉ chấp nhận URL http/https hoặc đường dẫn nội bộ)");
		}
		return clean;
	}

	private String normalizedBaseUrl() {
		String base = hybridProperties.getBaseUrl();
		if (base == null || base.isBlank()) {
			return "http://localhost:8080";
		}
		return base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
	}

	private static String toAbsoluteUrl(String baseUrl, String pathOrUrl) {
		if (isBlank(pathOrUrl)) {
			return null;
		}
		if (pathOrUrl.startsWith("http://") || pathOrUrl.startsWith("https://")) {
			return pathOrUrl;
		}
		return baseUrl + (pathOrUrl.startsWith("/") ? pathOrUrl : "/" + pathOrUrl);
	}

	private static PageRequest toPageRequest(Integer page, Integer size) {
		int safePage = (page == null || page < 0) ? 0 : page;
		int safeSize = (size == null || size <= 0) ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);
		return PageRequest.of(safePage, safeSize);
	}

	private static BlogDtos.CategoryDto toCategoryDto(BlogCategory c) {
		return new BlogDtos.CategoryDto(
				c.getId(), c.getName(), c.getSlug(), c.getDescription(),
				c.isActive(), c.getCreatedAt(), c.getUpdatedAt()
		);
	}

	private static BlogDtos.PostSummaryDto toPostSummaryDto(BlogPost p) {
		return new BlogDtos.PostSummaryDto(
				p.getId(),
				p.getTitle(),
				p.getSlug(),
				p.getExcerpt(),
				p.getCoverImageUrl(),
				p.getCoverImageAlt(),
				p.getPostType().name(),
				p.getStatus().name(),
				p.getCategory().getId(),
				p.getCategory().getName(),
				p.getCategory().getSlug(),
				p.getAuthor().getFullName(),
				p.getPublishedAt(),
				p.getUpdatedAt()
		);
	}

	private static BlogDtos.PostPageDto toPostPageDto(Page<BlogPost> page) {
		List<BlogDtos.PostSummaryDto> items = page.getContent().stream()
				.map(BlogService::toPostSummaryDto)
				.toList();
		return new BlogDtos.PostPageDto(
				items,
				page.getNumber(),
				page.getSize(),
				page.getTotalElements(),
				page.getTotalPages(),
				page.hasNext(),
				page.hasPrevious()
		);
	}

	private static String requireCleanText(String raw, String code, String message) {
		String clean = BlogHtmlSanitizer.sanitizePlainText(raw);
		if (isBlank(clean)) {
			throw new BusinessException(code, HttpStatus.BAD_REQUEST, message);
		}
		return clean;
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}
}
