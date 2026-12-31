package iostar.vn.blog;

import iostar.vn.catalog.Category;
import iostar.vn.catalog.CategoryRepository;
import iostar.vn.catalog.Product;
import iostar.vn.catalog.ProductImage;
import iostar.vn.catalog.ProductRepository;
import iostar.vn.catalog.ProductSku;
import iostar.vn.catalog.ProductStatus;
import iostar.vn.config.HybridProperties;
import iostar.vn.postpurchase.PostPurchaseDtos;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class TechnicalSeoService {

	private final CategoryRepository categoryRepository;
	private final ProductRepository productRepository;
	private final BlogPostRepository blogPostRepository;
	private final HybridProperties hybridProperties;
	private final Clock clock;

	@Transactional(readOnly = true)
	public String buildSitemapXml() {
		String baseUrl = normalizedBaseUrl();
		LocalDateTime now = LocalDateTime.now(clock);
		LocalDate today = now.toLocalDate();

		StringBuilder xml = new StringBuilder();
		xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
		xml.append("<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">\n");

		// Static public pages
		appendUrl(xml, baseUrl + "/", today);
		appendUrl(xml, baseUrl + "/san-pham", today);
		appendUrl(xml, baseUrl + "/flash-sale", today);
		appendUrl(xml, baseUrl + "/nong-trai", today);
		appendUrl(xml, baseUrl + "/truy-xuat", today);
		appendUrl(xml, baseUrl + "/blog", today);

		// Active product categories
		List<Category> categories = categoryRepository.findByActiveTrueOrderBySortOrderAscNameAsc();
		for (Category category : categories) {
			LocalDate lastMod = category.getUpdatedAt() != null ? category.getUpdatedAt().toLocalDate() : today;
			appendUrl(xml, baseUrl + "/danh-muc/" + category.getSlug(), lastMod);
		}

		// ACTIVE products in active categories (keeps out-of-stock ACTIVE products for SEO; excludes INACTIVE)
		List<Product> activeProducts = productRepository.findByStatusWithCategory(ProductStatus.ACTIVE);
		for (Product product : activeProducts) {
			if (product.getCategory() != null && !product.getCategory().isActive()) {
				continue;
			}
			LocalDate lastMod = product.getUpdatedAt() != null ? product.getUpdatedAt().toLocalDate() : today;
			appendUrl(xml, baseUrl + "/san-pham/" + product.getSlug(), lastMod);
		}

		// Public blog posts (PUBLISHED with publishedAt <= now only; excludes DRAFT/ARCHIVED/future)
		List<BlogPost> publicPosts = blogPostRepository.findAllPublicForSitemap(BlogPostStatus.PUBLISHED, now);
		for (BlogPost post : publicPosts) {
			LocalDate lastMod = post.getUpdatedAt() != null
					? post.getUpdatedAt().toLocalDate()
					: post.getPublishedAt().toLocalDate();
			appendUrl(xml, baseUrl + "/blog/" + post.getSlug(), lastMod);
		}

		xml.append("</urlset>\n");
		return xml.toString();
	}

	public String buildRobotsTxt() {
		String baseUrl = normalizedBaseUrl();
		return """
				User-agent: *
				Allow: /
				Disallow: /admin/
				Disallow: /api/
				Disallow: /tai-khoan/
				Disallow: /thanh-toan/
				Disallow: /gio-hang/
				Disallow: /dang-nhap
				Disallow: /dang-ky
				Disallow: /h2-console/

				Sitemap: %s/sitemap.xml
				""".formatted(baseUrl);
	}

	public BlogDtos.SeoMetadataDto buildProductSeo(
			Product product,
			List<ProductImage> images,
			ProductSku defaultSku,
			int defaultSkuAvailableQty,
			PostPurchaseDtos.PublicReviewPageDto reviewSummary
	) {
		String baseUrl = normalizedBaseUrl();
		String canonicalUrl = baseUrl + "/san-pham/" + product.getSlug();
		String title = product.getName();
		String description = resolveProductMetaDescription(product);
		List<String> imageUrls = resolveProductImageUrls(baseUrl, product, images);
		String ogImageUrl = imageUrls.isEmpty() ? null : imageUrls.get(0);

		Map<String, Object> productNode = new LinkedHashMap<>();
		productNode.put("@type", "Product");
		productNode.put("name", product.getName());
		productNode.put("url", canonicalUrl);
		if (!isBlank(description)) {
			productNode.put("description", description);
		}
		if (!imageUrls.isEmpty()) {
			productNode.put("image", imageUrls);
		}
		if (defaultSku != null && !isBlank(defaultSku.getSkuCode())) {
			productNode.put("sku", defaultSku.getSkuCode());
		}
		if (product.getCategory() != null && !isBlank(product.getCategory().getName())) {
			productNode.put("category", product.getCategory().getName());
		}

		if (defaultSku != null) {
			Map<String, Object> offer = new LinkedHashMap<>();
			offer.put("@type", "Offer");
			offer.put("url", canonicalUrl);
			offer.put("priceCurrency", "VND");
			offer.put("price", defaultSku.getPriceVnd());
			offer.put("availability", defaultSkuAvailableQty > 0
					? "https://schema.org/InStock"
					: "https://schema.org/OutOfStock");
			offer.put("itemCondition", "https://schema.org/NewCondition");
			offer.put("seller", Map.of("@type", "Organization", "name", "AgriTrace"));
			productNode.put("offers", offer);
		}

		if (reviewSummary != null && reviewSummary.totalReviews() > 0) {
			Map<String, Object> rating = new LinkedHashMap<>();
			rating.put("@type", "AggregateRating");
			rating.put("ratingValue", reviewSummary.averageRating());
			rating.put("reviewCount", reviewSummary.totalReviews());
			rating.put("bestRating", 5);
			rating.put("worstRating", 1);
			productNode.put("aggregateRating", rating);
		}

		List<Map<String, Object>> breadcrumbs = new ArrayList<>();
		int pos = 1;
		breadcrumbs.add(breadcrumbItem(pos++, "Trang chủ", baseUrl + "/"));
		if (product.getCategory() != null) {
			breadcrumbs.add(breadcrumbItem(
					pos++,
					product.getCategory().getName(),
					baseUrl + "/danh-muc/" + product.getCategory().getSlug()));
		}
		breadcrumbs.add(breadcrumbItem(pos, product.getName(), canonicalUrl));

		Map<String, Object> breadcrumbNode = new LinkedHashMap<>();
		breadcrumbNode.put("@type", "BreadcrumbList");
		breadcrumbNode.put("itemListElement", breadcrumbs);

		Map<String, Object> jsonLd = new LinkedHashMap<>();
		jsonLd.put("@context", "https://schema.org");
		jsonLd.put("@graph", List.of(productNode, breadcrumbNode));

		return new BlogDtos.SeoMetadataDto(
				title,
				description,
				canonicalUrl,
				"product",
				title + " | AgriTrace",
				description,
				ogImageUrl,
				jsonLd
		);
	}

	private static Map<String, Object> breadcrumbItem(int position, String name, String itemUrl) {
		Map<String, Object> entry = new LinkedHashMap<>();
		entry.put("@type", "ListItem");
		entry.put("position", position);
		entry.put("name", name);
		entry.put("item", itemUrl);
		return entry;
	}

	private static String resolveProductMetaDescription(Product product) {
		if (!isBlank(product.getShortDescription())) {
			return truncateText(normalizeWhitespace(product.getShortDescription()), 160);
		}
		if (!isBlank(product.getDescription())) {
			String plain = normalizeWhitespace(product.getDescription().replaceAll("<[^>]+>", " "));
			if (!plain.isBlank()) {
				return truncateText(plain, 160);
			}
		}
		String originPart = !isBlank(product.getOrigin()) ? " từ " + product.getOrigin().trim() : "";
		return "Mua " + product.getName() + originPart + " sạch, minh bạch nguồn gốc truy xuất QR tại AgriTrace.";
	}

	private static List<String> resolveProductImageUrls(String baseUrl, Product product, List<ProductImage> images) {
		Set<String> urls = new LinkedHashSet<>();
		String primary = toAbsoluteUrl(baseUrl, product.getPrimaryImageUrl());
		if (primary != null) {
			urls.add(primary);
		}
		if (images != null) {
			for (ProductImage img : images) {
				String abs = toAbsoluteUrl(baseUrl, img.getImageUrl());
				if (abs != null) {
					urls.add(abs);
				}
			}
		}
		return new ArrayList<>(urls);
	}

	private static String toAbsoluteUrl(String baseUrl, String path) {
		if (isBlank(path)) {
			return null;
		}
		String trimmed = path.trim();
		if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
			return trimmed;
		}
		return trimmed.startsWith("/") ? baseUrl + trimmed : baseUrl + "/" + trimmed;
	}

	private static String normalizeWhitespace(String value) {
		return value.replaceAll("\\s+", " ").trim();
	}

	private static String truncateText(String value, int maxLen) {
		if (value.length() <= maxLen) {
			return value;
		}
		return value.substring(0, maxLen - 3).trim() + "...";
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}

	private String normalizedBaseUrl() {
		String base = hybridProperties.getBaseUrl();
		if (base == null || base.isBlank()) {
			return "http://localhost:8080";
		}
		return base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
	}

	private static void appendUrl(StringBuilder xml, String loc, LocalDate lastMod) {
		xml.append("  <url>\n");
		xml.append("    <loc>").append(escapeXml(loc)).append("</loc>\n");
		if (lastMod != null) {
			xml.append("    <lastmod>").append(lastMod).append("</lastmod>\n");
		}
		xml.append("  </url>\n");
	}

	private static String escapeXml(String value) {
		return value
				.replace("&", "&amp;")
				.replace("<", "&lt;")
				.replace(">", "&gt;")
				.replace("\"", "&quot;")
				.replace("'", "&apos;");
	}
}
