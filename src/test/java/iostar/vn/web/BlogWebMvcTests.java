package iostar.vn.web;

import iostar.vn.auth.AuthService;
import iostar.vn.auth.CustomUserDetails;
import iostar.vn.auth.User;
import iostar.vn.blog.BlogDtos;
import iostar.vn.blog.BlogPostStatus;
import iostar.vn.blog.BlogPostType;
import iostar.vn.blog.BlogService;
import iostar.vn.blog.RecipeData;
import iostar.vn.catalog.Category;
import iostar.vn.catalog.CategoryRepository;
import iostar.vn.catalog.DeliveryGroup;
import iostar.vn.catalog.Product;
import iostar.vn.catalog.ProductRepository;
import iostar.vn.catalog.ProductSku;
import iostar.vn.catalog.ProductSkuRepository;
import iostar.vn.catalog.ProductStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class BlogWebMvcTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private AuthService authService;

	@Autowired
	private BlogService blogService;

	@Autowired
	private CategoryRepository categoryRepository;

	@Autowired
	private ProductRepository productRepository;

	@Autowired
	private ProductSkuRepository productSkuRepository;

	@Autowired
	private Clock clock;

	private CustomUserDetails adminPrincipal;
	private CustomUserDetails customerPrincipal;
	private BlogDtos.PostDetailDto publishedRecipe;
	private BlogDtos.PostDetailDto draftPost;

	@BeforeEach
	void setUp() {
		LocalDateTime now = LocalDateTime.now(clock).withNano(0);
		String sfx = UUID.randomUUID().toString().substring(0, 6);

		User admin = authService.createAdminUser(
				"Admin Blog MVC", "admin-blogmvc-" + sfx + "@agritrace.vn", "Admin@123", null, "SYSTEM");
		User customer = authService.register(
				"Customer Blog MVC", "cust-blogmvc-" + sfx + "@agritrace.vn", "User@123", "User@123");
		adminPrincipal = CustomUserDetails.from(admin);
		customerPrincipal = CustomUserDetails.from(customer);

		BlogDtos.CategoryDto cat = blogService.createCategory(
				new BlogDtos.CategoryRequest("Công thức " + sfx, "cong-thuc-mvc-" + sfx, "Mô tả", true),
				admin.getId(), admin.getEmail());

		Category prodCat = categoryRepository.save(Category.builder()
				.name("Rau củ " + sfx)
				.slug("rau-cu-mvc-" + sfx)
				.sortOrder(1)
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());

		Product outOfStockActive = productRepository.save(Product.builder()
				.category(prodCat)
				.name("Xà lách MVC " + sfx)
				.slug("xa-lach-mvc-" + sfx)
				.deliveryGroup(DeliveryGroup.FRESH)
				.status(ProductStatus.ACTIVE)
				.featured(false)
				.createdAt(now)
				.updatedAt(now)
				.build());
		productSkuRepository.save(ProductSku.builder()
				.product(outOfStockActive)
				.skuCode("MVC-XL-" + sfx)
				.variantName("Gói 300g")
				.unit("Gói")
				.priceVnd(35000)
				.weightGrams(300)
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());

		publishedRecipe = blogService.createPost(
				new BlogDtos.PostRequest(
						cat.id(),
						"Salad MVC chuẩn SEO",
						null,
						"Tóm tắt món salad",
						"<p>Hướng dẫn chi tiết món salad tươi.</p>",
						"/images/blog/salad-mvc.jpg",
						"Ảnh salad MVC",
						BlogPostType.RECIPE,
						RecipeData.builder()
								.servings(2)
								.prepTimeMinutes(10)
								.cookTimeMinutes(5)
								.ingredients(List.of("200g xà lách MVC"))
								.instructions(List.of("Rửa sạch và trộn đều."))
								.build(),
						BlogPostStatus.PUBLISHED,
						"Salad MVC chuẩn SEO | AgriTrace",
						"Mô tả SEO cho món salad MVC.",
						now.minusHours(1),
						List.of(new BlogDtos.PostProductLinkRequest(outOfStockActive.getId(), 1))
				),
				admin.getId(), admin.getEmail()
		);

		draftPost = blogService.createPost(
				new BlogDtos.PostRequest(
						cat.id(),
						"Bài nháp MVC",
						null,
						null,
						"<p>Nháp</p>",
						null,
						null,
						BlogPostType.ARTICLE,
						null,
						BlogPostStatus.DRAFT,
						null,
						null,
						null,
						List.of()
				),
				admin.getId(), admin.getEmail()
		);
	}

	@Test
	void publicBlogListAndDetailRenderSeoMetadataJsonLdRecipeAndRelatedProducts() throws Exception {
		String listHtml = mockMvc.perform(get("/blog"))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString();
		assertThat(listHtml)
				.contains("Chuyện bếp và nông trại")
				.contains("Salad MVC chuẩn SEO")
				.doesNotContain("Bài nháp MVC");

		String recipeHubHtml = mockMvc.perform(get("/blog").param("type", "RECIPE"))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString();
		assertThat(recipeHubHtml)
				.contains("Hôm nay nấu gì?")
				.contains("Món ngon từ nông sản Việt")
				.contains("Salad MVC chuẩn SEO");

		String detailHtml = mockMvc.perform(get("/blog/" + publishedRecipe.slug()))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString();
		assertThat(detailHtml)
				.contains("rel=\"canonical\"")
				.contains("property=\"og:title\"")
				.contains("application/ld+json")
				.contains("\"@type\":\"Recipe\"")
				.contains("200g xà lách MVC")
				.contains("#related-products")
				.contains("Tạm hết hàng")
				.contains("at-share-bar__label")
				.doesNotContain("style=\"color:#174b3b\"");

		mockMvc.perform(get("/blog/" + draftPost.slug()))
				.andExpect(status().isNotFound());

		mockMvc.perform(get("/css/v2/blog.css")).andExpect(status().isOk());
		mockMvc.perform(get("/js/admin-blog.js")).andExpect(status().isOk());
	}

	@Test
	void adminBlogViewRequiresAdminRole() throws Exception {
		mockMvc.perform(get("/admin/blog").with(user(customerPrincipal)))
				.andExpect(status().isForbidden());

		String adminHtml = mockMvc.perform(get("/admin/blog").with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString();
		assertThat(adminHtml)
				.contains("Salad MVC chuẩn SEO")
				.contains("Bài nháp MVC");
	}
}
