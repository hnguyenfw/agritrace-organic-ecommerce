package iostar.vn.blog;

import iostar.vn.auth.AuthService;
import iostar.vn.auth.CustomUserDetails;
import iostar.vn.auth.User;
import iostar.vn.catalog.Category;
import iostar.vn.catalog.CategoryRepository;
import iostar.vn.catalog.DeliveryGroup;
import iostar.vn.catalog.Product;
import iostar.vn.catalog.ProductRepository;
import iostar.vn.catalog.ProductSku;
import iostar.vn.catalog.ProductSkuRepository;
import iostar.vn.catalog.ProductStatus;
import iostar.vn.catalog.StorageGateway;
import iostar.vn.farm.Farm;
import iostar.vn.farm.FarmRepository;
import iostar.vn.inventory.BatchStatus;
import iostar.vn.inventory.ProductBatch;
import iostar.vn.inventory.ProductBatchRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class BlogManagementAndSeoTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ObjectMapper objectMapper;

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
	private FarmRepository farmRepository;

	@Autowired
	private ProductBatchRepository productBatchRepository;

	@Autowired
	private Clock clock;

	@MockitoBean
	private StorageGateway storageGateway;

	private CustomUserDetails adminPrincipal;
	private CustomUserDetails customerPrincipal;
	private BlogDtos.CategoryDto recipeCategory;
	private BlogDtos.CategoryDto guideCategory;
	private Product activeInStockProduct;
	private Product activeOutOfStockProduct;
	private Product inactiveProduct;
	private LocalDateTime now;

	@BeforeEach
	void setUp() {
		now = LocalDateTime.now(clock).withNano(0);
		LocalDate today = now.toLocalDate();
		String sfx = UUID.randomUUID().toString().substring(0, 6);

		User admin = authService.createAdminUser(
				"Admin Blog", "admin-blog-" + sfx + "@agritrace.vn", "Admin@123", null, "SYSTEM");
		User customer = authService.register(
				"Customer Blog", "cust-blog-" + sfx + "@agritrace.vn", "User@123", "User@123");
		adminPrincipal = CustomUserDetails.from(admin);
		customerPrincipal = CustomUserDetails.from(customer);

		recipeCategory = blogService.createCategory(
				new BlogDtos.CategoryRequest("Công thức " + sfx, "cong-thuc-" + sfx, "Món ngon", true),
				admin.getId(), admin.getEmail());
		guideCategory = blogService.createCategory(
				new BlogDtos.CategoryRequest("Cẩm nang " + sfx, "cam-nang-" + sfx, "Kiến thức", true),
				admin.getId(), admin.getEmail());

		Category prodCat = categoryRepository.save(Category.builder()
				.name("Rau củ " + sfx)
				.slug("rau-cu-blog-" + sfx)
				.sortOrder(1)
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());

		Farm farm = farmRepository.save(Farm.builder()
				.code("FRM-BLOG-" + sfx)
				.name("Nông trại Blog " + sfx)
				.province("Lâm Đồng")
				.address("Đà Lạt")
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());

		// 1. ACTIVE product with available stock
		activeInStockProduct = saveProduct(prodCat, "Xà lách hữu cơ " + sfx, "xa-lach-blog-" + sfx, ProductStatus.ACTIVE);
		ProductSku inStockSku = saveSku(activeInStockProduct, "BLOG-XL-" + sfx, 35000);
		productBatchRepository.save(ProductBatch.builder()
				.batchCode("LOT-BLOG-" + sfx)
				.qrToken("QR-BLOG-" + sfx)
				.farm(farm)
				.sku(inStockSku)
				.harvestDate(today.minusDays(1))
				.expiryDate(today.plusDays(6))
				.receivedQty(50)
				.onHandQty(20)
				.reservedQty(2)
				.issuedQty(30)
				.status(BatchStatus.SAFE)
				.createdAt(now)
				.updatedAt(now)
				.build());

		// 2. ACTIVE product with 0 stock (out-of-stock must remain visible with label "Tạm hết hàng")
		activeOutOfStockProduct = saveProduct(prodCat, "Bắp cải tím " + sfx, "bap-cai-blog-" + sfx, ProductStatus.ACTIVE);
		saveSku(activeOutOfStockProduct, "BLOG-BC-" + sfx, 42000);

		// 3. INACTIVE product (must be hidden from public blog & sitemap)
		inactiveProduct = saveProduct(prodCat, "Cà phê mùa cũ " + sfx, "ca-phe-cu-blog-" + sfx, ProductStatus.INACTIVE);
		saveSku(inactiveProduct, "BLOG-CP-" + sfx, 120000);
	}

	@Test
	void adminEndpointsRequireAdminRoleWhilePublicBlogAndSeoAreAccessible() throws Exception {
		mockMvc.perform(get("/api/admin/blog/posts"))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(get("/api/admin/blog/posts").with(user(customerPrincipal)))
				.andExpect(status().isForbidden());
		mockMvc.perform(get("/api/admin/blog/posts").with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true));

		mockMvc.perform(get("/api/blog/categories"))
				.andExpect(status().isOk());
		mockMvc.perform(get("/api/blog/posts"))
				.andExpect(status().isOk());
		mockMvc.perform(get("/sitemap.xml"))
				.andExpect(status().isOk());
		mockMvc.perform(get("/robots.txt"))
				.andExpect(status().isOk());
	}

	@Test
	void storedXssIsSanitizedSlugIsUniqueAndCategoryInUseCannotBeDeleted() throws Exception {
		BlogDtos.PostRequest xssRequest = new BlogDtos.PostRequest(
				guideCategory.id(),
				"<b>Mẹo bảo quản rau</b><script>alert(1)</script>",
				null,
				"<script>evil()</script>Tóm tắt an toàn",
				"<p onclick=\"alert('xss')\">Nội dung sạch</p><script>stealCookie()</script><a href=\"javascript:alert(2)\">Xem</a>",
				"/images/blog/guide.jpg",
				"<img src=x onerror=alert(1)>Ảnh rau",
				BlogPostType.ARTICLE,
				null,
				BlogPostStatus.PUBLISHED,
				null,
				null,
				now.minusHours(1),
				List.of()
		);

		MvcResult firstRes = mockMvc.perform(post("/api/admin/blog/posts")
						.with(csrf())
						.with(user(adminPrincipal))
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(xssRequest)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.title").value("Mẹo bảo quản rau"))
				.andExpect(jsonPath("$.data.excerpt").value("Tóm tắt an toàn"))
				.andReturn();

		String responseBody = firstRes.getResponse().getContentAsString();
		assertThat(responseBody)
				.doesNotContain("<script>")
				.doesNotContain("stealCookie")
				.doesNotContain("onclick")
				.doesNotContain("javascript:alert");

		// Creating another post with same title auto-generates unique slug (-2)
		mockMvc.perform(post("/api/admin/blog/posts")
						.with(csrf())
						.with(user(adminPrincipal))
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(xssRequest)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.slug").value(org.hamcrest.Matchers.endsWith("-2")));

		// Category referenced by posts cannot be deleted -> 409 Conflict
		mockMvc.perform(delete("/api/admin/blog/categories/" + guideCategory.id())
						.with(csrf())
						.with(user(adminPrincipal)))
				.andExpect(status().isConflict());
	}

	@Test
	void recipeValidationPublicVisibilityRelatedProductStatesAndSeoWorkEndToEnd() throws Exception {
		// 1. Publishing RECIPE without valid recipeData -> 400 Bad Request
		BlogDtos.PostRequest invalidRecipe = new BlogDtos.PostRequest(
				recipeCategory.id(),
				"Salad thiếu dữ liệu",
				null,
				"Mô tả ngắn",
				"<p>Giới thiệu món ăn</p>",
				"/images/blog/salad.jpg",
				"Salad",
				BlogPostType.RECIPE,
				RecipeData.builder().servings(0).prepTimeMinutes(10).cookTimeMinutes(0).build(),
				BlogPostStatus.PUBLISHED,
				null,
				null,
				null,
				List.of()
		);
		mockMvc.perform(post("/api/admin/blog/posts")
						.with(csrf())
						.with(user(adminPrincipal))
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(invalidRecipe)))
				.andExpect(status().isBadRequest());

		// 2. Create valid PUBLISHED RECIPE linked to ACTIVE in-stock, ACTIVE out-of-stock, and INACTIVE products
		RecipeData validRecipeData = RecipeData.builder()
				.servings(2)
				.prepTimeMinutes(10)
				.cookTimeMinutes(5)
				.ingredients(List.of("200g xà lách hữu cơ", "100g bắp cải tím"))
				.instructions(List.of("Rửa sạch rau.", "Trộn đều với sốt mè rang."))
				.build();

		BlogDtos.PostDetailDto publishedRecipe = blogService.createPost(
				new BlogDtos.PostRequest(
						recipeCategory.id(),
						"Salad rau củ hữu cơ sốt mè rang",
						null,
						"Món salad giòn ngọt chuẩn vị nhà làm",
						"<p>Thích hợp cho bữa trưa thanh đạm.</p>",
						"/images/blog/salad-me.jpg",
						"Đĩa salad rau củ",
						BlogPostType.RECIPE,
						validRecipeData,
						BlogPostStatus.PUBLISHED,
						"Salad rau củ sốt mè rang | AgriTrace",
						"Công thức làm salad rau củ hữu cơ trong 15 phút.",
						now.minusHours(2),
						List.of(
								new BlogDtos.PostProductLinkRequest(activeOutOfStockProduct.getId(), 2),
								new BlogDtos.PostProductLinkRequest(activeInStockProduct.getId(), 1),
								new BlogDtos.PostProductLinkRequest(inactiveProduct.getId(), 3)
						)
				),
				adminPrincipal.getId(), adminPrincipal.getEmail()
		);

		// 3. Create DRAFT and future-dated PUBLISHED posts (must NOT appear publicly or in sitemap)
		BlogDtos.PostDetailDto draftPost = blogService.createPost(
				new BlogDtos.PostRequest(
						guideCategory.id(),
						"Bài nháp chưa công khai",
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
				adminPrincipal.getId(), adminPrincipal.getEmail()
		);

		BlogDtos.PostDetailDto futurePost = blogService.createPost(
				new BlogDtos.PostRequest(
						guideCategory.id(),
						"Bài hẹn giờ ngày mai",
						null,
						null,
						"<p>Chưa tới giờ</p>",
						null,
						null,
						BlogPostType.ARTICLE,
						null,
						BlogPostStatus.PUBLISHED,
						null,
						null,
						now.plusDays(1),
						List.of()
				),
				adminPrincipal.getId(), adminPrincipal.getEmail()
		);

		// Public detail hides DRAFT and future posts -> 404
		mockMvc.perform(get("/api/blog/posts/" + draftPost.slug()))
				.andExpect(status().isNotFound());
		mockMvc.perform(get("/api/blog/posts/" + futurePost.slug()))
				.andExpect(status().isNotFound());

		// Public detail of published RECIPE:
		// - JSON-LD @type = Recipe, totalTime = PT15M
		// - Related products ordered by displayOrder: activeInStock (1, purchasable=true), activeOutOfStock (2, outOfStock=true, "Tạm hết hàng")
		// - INACTIVE product is completely filtered out!
		mockMvc.perform(get("/api/blog/posts/" + publishedRecipe.slug()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalTimeMinutes").value(15))
				.andExpect(jsonPath("$.data.seo.jsonLd['@type']").value("Recipe"))
				.andExpect(jsonPath("$.data.seo.jsonLd.totalTime").value("PT15M"))
				.andExpect(jsonPath("$.data.relatedProducts.length()").value(2))
				.andExpect(jsonPath("$.data.relatedProducts[0].productId").value(activeInStockProduct.getId()))
				.andExpect(jsonPath("$.data.relatedProducts[0].outOfStock").value(false))
				.andExpect(jsonPath("$.data.relatedProducts[0].purchasable").value(true))
				.andExpect(jsonPath("$.data.relatedProducts[1].productId").value(activeOutOfStockProduct.getId()))
				.andExpect(jsonPath("$.data.relatedProducts[1].outOfStock").value(true))
				.andExpect(jsonPath("$.data.relatedProducts[1].stockLabel").value("Tạm hết hàng"))
				.andExpect(jsonPath("$.data.relatedProducts[1].purchasable").value(false));

		// Public list pagination & filter by categorySlug + postType
		mockMvc.perform(get("/api/blog/posts")
						.param("categorySlug", recipeCategory.slug())
						.param("postType", "RECIPE")
						.param("page", "0")
						.param("size", "5"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.items[0].slug").value(publishedRecipe.slug()));

		// Reverse lookup by productId
		mockMvc.perform(get("/api/blog/products/" + activeInStockProduct.getId() + "/posts"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(1))
				.andExpect(jsonPath("$.data[0].slug").value(publishedRecipe.slug()));

		// Sitemap XML: includes published recipe + ACTIVE products (including out-of-stock), excludes DRAFT/future/INACTIVE
		String sitemap = mockMvc.perform(get("/sitemap.xml"))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString();
		assertThat(sitemap)
				.contains("/blog/" + publishedRecipe.slug())
				.contains("/san-pham/" + activeInStockProduct.getSlug())
				.contains("/san-pham/" + activeOutOfStockProduct.getSlug())
				.doesNotContain("/blog/" + draftPost.slug())
				.doesNotContain("/blog/" + futurePost.slug())
				.doesNotContain("/san-pham/" + inactiveProduct.getSlug());

		// Robots.txt
		String robots = mockMvc.perform(get("/robots.txt"))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString();
		assertThat(robots)
				.contains("Disallow: /admin/")
				.contains("Sitemap:")
				.contains("/sitemap.xml");
	}

	@Test
	void coverImageUploadReusesStorageGateway() throws Exception {
		when(storageGateway.upload(any(), eq("blog"))).thenReturn("/uploads/blog/cover-123.jpg");

		MockMultipartFile file = new MockMultipartFile(
				"file", "cover.jpg", MediaType.IMAGE_JPEG_VALUE, new byte[] { 1, 2, 3, 4 });

		mockMvc.perform(multipart("/api/admin/blog/upload-cover")
						.file(file)
						.with(csrf())
						.with(user(adminPrincipal)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.url").value("/uploads/blog/cover-123.jpg"));
	}

	@Test
	void unknownCategorySlugPreservesNormalizedRequestedPageAndSize() throws Exception {
		mockMvc.perform(get("/api/blog/posts")
						.param("categorySlug", "khong-ton-tai-slug")
						.param("page", "2")
						.param("size", "5"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.page").value(2))
				.andExpect(jsonPath("$.data.size").value(5))
				.andExpect(jsonPath("$.data.items.length()").value(0));
	}

	private Product saveProduct(Category category, String name, String slug, ProductStatus status) {
		return productRepository.save(Product.builder()
				.category(category)
				.name(name)
				.slug(slug)
				.deliveryGroup(DeliveryGroup.FRESH)
				.status(status)
				.featured(false)
				.createdAt(now)
				.updatedAt(now)
				.build());
	}

	private ProductSku saveSku(Product product, String skuCode, long priceVnd) {
		return productSkuRepository.save(ProductSku.builder()
				.product(product)
				.skuCode(skuCode)
				.variantName("Gói 500g")
				.unit("Gói")
				.priceVnd(priceVnd)
				.weightGrams(500)
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());
	}
}
