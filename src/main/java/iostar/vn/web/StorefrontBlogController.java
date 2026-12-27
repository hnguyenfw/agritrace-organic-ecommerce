package iostar.vn.web;

import iostar.vn.blog.BlogDtos;
import iostar.vn.blog.BlogPostType;
import iostar.vn.blog.BlogService;
import iostar.vn.catalog.CatalogService;
import iostar.vn.catalog.Category;
import iostar.vn.common.BusinessException;
import iostar.vn.config.HybridProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Controller
@RequestMapping("/blog")
@RequiredArgsConstructor
public class StorefrontBlogController {

	private static final int DEFAULT_LIST_SIZE = 9;

	private final BlogService blogService;
	private final CatalogService catalogService;
	private final HybridProperties hybridProperties;
	private final ObjectMapper objectMapper;

	@GetMapping
	public String listBlogPosts(
			@RequestParam(required = false) String category,
			@RequestParam(required = false) BlogPostType type,
			@RequestParam(defaultValue = "0") Integer page,
			@RequestParam(defaultValue = "9") Integer size,
			Model model
	) {
		String cleanCategory = (category != null && !category.isBlank()) ? category.trim() : null;
		int safePage = (page == null || page < 0) ? 0 : page;
		int safeSize = (size == null || size <= 0) ? DEFAULT_LIST_SIZE : size;

		List<BlogDtos.CategoryDto> categories = blogService.listCategories(true);
		BlogDtos.PostPageDto postPage = blogService.listPublicPosts(cleanCategory, type, safePage, safeSize);

		String viewMode = resolveViewMode(cleanCategory, type, safePage);
		BlogDtos.CategoryDto currentCategory = findCategoryBySlug(categories, cleanCategory);
		BlogDtos.SeoMetadataDto listSeo = buildListSeo(viewMode, currentCategory);

		model.addAttribute("pageTitle", listSeo.title());
		model.addAttribute("seo", listSeo);
		model.addAttribute("categories", categories);
		model.addAttribute("currentCategory", currentCategory);
		model.addAttribute("postPage", postPage);
		model.addAttribute("selectedCategory", cleanCategory);
		model.addAttribute("selectedType", type);
		model.addAttribute("postTypes", BlogPostType.values());
		model.addAttribute("viewMode", viewMode);

		if ("BLOG_HOME".equals(viewMode)) {
			populateBlogHomeModel(categories, postPage, model);
		} else if ("RECIPE_HUB".equals(viewMode)) {
			populateRecipeHubModel(postPage, model);
		}

		return "storefront/blog-list";
	}

	@GetMapping("/{slug}")
	public String blogPostDetail(@PathVariable String slug, Model model) {
		BlogDtos.PostDetailDto post;
		try {
			post = blogService.getPublicPostBySlug(slug);
		} catch (BusinessException ex) {
			throw new ResponseStatusException(ex.getStatus(), ex.getMessage(), ex);
		}

		BlogDtos.SeoMetadataDto seo = post.seo();
		String jsonLdScript = serializeJsonLd(seo);

		model.addAttribute("pageTitle", resolvePageTitle(seo, post.title()));
		model.addAttribute("seo", seo);
		model.addAttribute("jsonLdScript", jsonLdScript);
		model.addAttribute("post", post);
		model.addAttribute("recipe", post.recipeData());
		model.addAttribute("relatedProducts", post.relatedProducts());
		model.addAttribute("categories", blogService.listCategories(true));
		return "storefront/blog-detail";
	}

	private void populateBlogHomeModel(
			List<BlogDtos.CategoryDto> categories,
			BlogDtos.PostPageDto latestPostsPage,
			Model model
	) {
		BlogDtos.PostPageDto recentRecipes = blogService.listPublicPosts(null, BlogPostType.RECIPE, 0, 1);
		BlogDtos.PostSummaryDto featuredRecipe = recentRecipes.items().isEmpty()
				? null
				: recentRecipes.items().get(0);

		Map<String, String> categoryCovers = new LinkedHashMap<>();
		List<BlogDtos.CategoryDto> topicCategories = new ArrayList<>();
		for (BlogDtos.CategoryDto cat : categories) {
			if (topicCategories.size() >= 4) {
				break;
			}
			topicCategories.add(cat);
			BlogDtos.PostPageDto catPosts = blogService.listPublicPosts(cat.slug(), null, 0, 1);
			if (!catPosts.items().isEmpty()) {
				String cover = catPosts.items().get(0).coverImageUrl();
				if (cover != null && !cover.isBlank()) {
					categoryCovers.put(cat.slug(), cover);
				}
			}
		}

		model.addAttribute("featuredRecipePost", featuredRecipe);
		model.addAttribute("topicCategories", topicCategories);
		model.addAttribute("categoryCovers", categoryCovers);
		model.addAttribute("latestPosts", latestPostsPage.items());
	}

	private void populateRecipeHubModel(BlogDtos.PostPageDto recipePage, Model model) {
		List<BlogDtos.PostSummaryDto> items = recipePage.items();

		List<BlogDtos.PostSummaryDto> quickRecipes = sliceList(items, 0, 3);
		BlogDtos.PostSummaryDto storyRecipe = items.isEmpty() ? null : items.get(0);

		List<BlogDtos.PostSummaryDto> favoriteRecipes;
		if (items.size() > 1) {
			favoriteRecipes = sliceList(items, 1, 4);
		} else {
			favoriteRecipes = sliceList(items, 0, 1);
		}

		List<Category> productCategories = catalogService.listCategories(true);
		List<Category> seasonalCategories = productCategories.size() > 4
				? productCategories.subList(0, 4)
				: productCategories;

		model.addAttribute("quickRecipes", quickRecipes);
		model.addAttribute("storyRecipe", storyRecipe);
		model.addAttribute("favoriteRecipes", favoriteRecipes);
		model.addAttribute("seasonalCategories", seasonalCategories);
		model.addAttribute("latestRecipes", items);
	}

	private List<BlogDtos.PostSummaryDto> sliceList(List<BlogDtos.PostSummaryDto> source, int fromIndex, int toIndex) {
		if (source == null || source.isEmpty() || fromIndex >= source.size()) {
			return List.of();
		}
		int end = Math.min(toIndex, source.size());
		return source.subList(fromIndex, end);
	}

	private String resolveViewMode(String category, BlogPostType type, int page) {
		if (type == BlogPostType.RECIPE) {
			return "RECIPE_HUB";
		}
		if (category == null && type == null && page == 0) {
			return "BLOG_HOME";
		}
		return "ARTICLE_LIST";
	}

	private BlogDtos.CategoryDto findCategoryBySlug(List<BlogDtos.CategoryDto> categories, String slug) {
		if (slug == null) {
			return null;
		}
		for (BlogDtos.CategoryDto cat : categories) {
			if (slug.equalsIgnoreCase(cat.slug())) {
				return cat;
			}
		}
		return null;
	}

	private BlogDtos.SeoMetadataDto buildListSeo(String viewMode, BlogDtos.CategoryDto currentCategory) {
		String baseUrl = normalizedBaseUrl();
		String title;
		String description;
		String canonicalUrl = baseUrl + "/blog";

		if ("RECIPE_HUB".equals(viewMode)) {
			title = "Công Thức Nấu Ăn từ Nông Sản Việt";
			description = "Gợi ý các công thức món ngon, dễ nấu từ nông sản sạch, minh bạch nguồn gốc trên AgriTrace.";
			canonicalUrl = baseUrl + "/blog?type=RECIPE";
		} else if (currentCategory != null) {
			title = currentCategory.name();
			description = currentCategory.description() != null && !currentCategory.description().isBlank()
					? currentCategory.description()
					: "Tuyển tập bài viết chuyên mục " + currentCategory.name() + " tại AgriTrace.";
			canonicalUrl = baseUrl + "/blog?category=" + currentCategory.slug();
		} else {
			title = "Blog Nông Sản & Công Thức Nấu Ăn";
			description = "Khám phá cẩm nang bảo quản nông sản sạch và công thức món ngon mỗi ngày từ AgriTrace.";
		}

		return new BlogDtos.SeoMetadataDto(
				title,
				description,
				canonicalUrl,
				"website",
				title + " | AgriTrace",
				description,
				null,
				null
		);
	}

	private String resolvePageTitle(BlogDtos.SeoMetadataDto seo, String fallbackTitle) {
		String title = (seo != null && seo.title() != null && !seo.title().isBlank())
				? seo.title().trim()
				: fallbackTitle;
		if (title != null && title.endsWith(" | AgriTrace")) {
			return title.substring(0, title.length() - " | AgriTrace".length());
		}
		return title;
	}

	private String serializeJsonLd(BlogDtos.SeoMetadataDto seo) {
		if (seo == null || seo.jsonLd() == null || seo.jsonLd().isEmpty()) {
			return null;
		}
		try {
			return objectMapper.writeValueAsString(seo.jsonLd());
		} catch (Exception ex) {
			return null;
		}
	}

	private String normalizedBaseUrl() {
		String base = hybridProperties.getBaseUrl();
		if (base == null || base.isBlank()) {
			return "http://localhost:8080";
		}
		return base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
	}
}
