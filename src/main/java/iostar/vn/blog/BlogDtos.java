package iostar.vn.blog;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public final class BlogDtos {

	private BlogDtos() {
	}

	public record CategoryRequest(
			String name,
			String slug,
			String description,
			Boolean active
	) {
	}

	public record CategoryDto(
			Long id,
			String name,
			String slug,
			String description,
			boolean active,
			LocalDateTime createdAt,
			LocalDateTime updatedAt
	) {
	}

	public record PostProductLinkRequest(
			Long productId,
			Integer displayOrder
	) {
	}

	public record PostRequest(
			Long categoryId,
			String title,
			String slug,
			String excerpt,
			String content,
			String coverImageUrl,
			String coverImageAlt,
			BlogPostType postType,
			RecipeData recipeData,
			BlogPostStatus status,
			String seoTitle,
			String metaDescription,
			LocalDateTime publishedAt,
			List<PostProductLinkRequest> relatedProducts
	) {
	}

	public record RelatedProductDto(
			Long productId,
			String name,
			String slug,
			String primaryImageUrl,
			Long minPriceVnd,
			int availableQty,
			boolean outOfStock,
			String stockLabel,
			boolean purchasable,
			String productStatus,
			int displayOrder
	) {
	}

	public record SeoMetadataDto(
			String title,
			String description,
			String canonicalUrl,
			String ogType,
			String ogTitle,
			String ogDescription,
			String ogImageUrl,
			Map<String, Object> jsonLd
	) {
	}

	public record PostSummaryDto(
			Long id,
			String title,
			String slug,
			String excerpt,
			String coverImageUrl,
			String coverImageAlt,
			String postType,
			String status,
			Long categoryId,
			String categoryName,
			String categorySlug,
			String authorName,
			LocalDateTime publishedAt,
			LocalDateTime updatedAt
	) {
	}

	public record PostDetailDto(
			Long id,
			String title,
			String slug,
			String excerpt,
			String content,
			String coverImageUrl,
			String coverImageAlt,
			String postType,
			RecipeData recipeData,
			Integer totalTimeMinutes,
			String status,
			Long categoryId,
			String categoryName,
			String categorySlug,
			Long authorId,
			String authorName,
			LocalDateTime createdAt,
			LocalDateTime updatedAt,
			LocalDateTime publishedAt,
			SeoMetadataDto seo,
			List<RelatedProductDto> relatedProducts
	) {
	}

	public record PostPageDto(
			List<PostSummaryDto> items,
			int page,
			int size,
			long totalElements,
			int totalPages,
			boolean hasNext,
			boolean hasPrevious
	) {
	}
}
