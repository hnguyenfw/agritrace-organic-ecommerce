package iostar.vn.blog;

import iostar.vn.catalog.Category;
import iostar.vn.catalog.CategoryRepository;
import iostar.vn.catalog.Product;
import iostar.vn.catalog.ProductRepository;
import iostar.vn.catalog.ProductStatus;
import iostar.vn.config.HybridProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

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

		// ACTIVE products (keeps out-of-stock ACTIVE products for SEO; excludes INACTIVE)
		List<Product> activeProducts = productRepository.findByStatusWithCategory(ProductStatus.ACTIVE);
		for (Product product : activeProducts) {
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
