package iostar.vn.blog;

import iostar.vn.auth.Role;
import iostar.vn.auth.User;
import iostar.vn.auth.UserRepository;
import iostar.vn.catalog.Category;
import iostar.vn.catalog.CategoryRepository;
import iostar.vn.catalog.DeliveryGroup;
import iostar.vn.catalog.Product;
import iostar.vn.catalog.ProductRepository;
import iostar.vn.catalog.ProductStatus;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class BlogPersistenceTests {

	@Autowired
	private BlogCategoryRepository blogCategoryRepository;

	@Autowired
	private BlogPostRepository blogPostRepository;

	@Autowired
	private BlogPostProductRepository blogPostProductRepository;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private CategoryRepository categoryRepository;

	@Autowired
	private ProductRepository productRepository;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private Clock clock;

	private User author;
	private BlogCategory recipeCategory;
	private BlogCategory guideCategory;
	private Product lettuce;
	private Product tomato;
	private Product cucumber;
	private LocalDateTime now;

	@BeforeEach
	void setUp() {
		now = LocalDateTime.now(clock).withNano(0);
		String suffix = UUID.randomUUID().toString().substring(0, 6);

		author = userRepository.save(User.builder()
				.fullName("Biên tập viên AgriTrace")
				.email("editor-" + suffix + "@agritrace.vn")
				.passwordHash("encoded-hash")
				.role(Role.ROLE_ADMIN)
				.locked(false)
				.sessionVersion(1)
				.createdAt(now)
				.updatedAt(now)
				.build());

		recipeCategory = blogCategoryRepository.save(BlogCategory.builder()
				.name("Công thức nấu ăn " + suffix)
				.slug("cong-thuc-nau-an-" + suffix)
				.description("Món ngon từ nông sản sạch")
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());

		guideCategory = blogCategoryRepository.save(BlogCategory.builder()
				.name("Cẩm nang nông sản " + suffix)
				.slug("cam-nang-nong-san-" + suffix)
				.description("Kiến thức bảo quản và chọn rau củ")
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());

		Category productCategory = categoryRepository.save(Category.builder()
				.name("Rau củ " + suffix)
				.slug("rau-cu-" + suffix)
				.sortOrder(1)
				.active(true)
				.createdAt(now)
				.updatedAt(now)
				.build());

		lettuce = saveProduct(productCategory, "Xà lách hữu cơ " + suffix, "xa-lach-" + suffix);
		tomato = saveProduct(productCategory, "Cà chua bi " + suffix, "ca-chua-bi-" + suffix);
		cucumber = saveProduct(productCategory, "Dưa leo sạch " + suffix, "dua-leo-" + suffix);
	}

	@Test
	void articleAndRecipeJsonRoundTripPreservesVietnameseAndNull() {
		// 1. ARTICLE with recipe_data = NULL
		BlogPost article = blogPostRepository.save(BlogPost.builder()
				.author(author)
				.category(guideCategory)
				.title("Cách bảo quản rau hữu cơ tươi lâu")
				.slug("cach-bao-quan-rau-huu-co-" + UUID.randomUUID().toString().substring(0, 6))
				.excerpt("Mẹo giữ rau củ sạch tươi giòn trong tủ lạnh 5 ngày.")
				.content("Rửa nhẹ, để ráo hoàn toàn và bọc giấy thấm ẩm trước khi cho vào ngăn mát.")
				.postType(BlogPostType.ARTICLE)
				.recipeData(null)
				.status(BlogPostStatus.PUBLISHED)
				.seoTitle("Cách bảo quản rau hữu cơ tươi lâu | AgriTrace")
				.metaDescription("Hướng dẫn bảo quản rau hữu cơ đúng cách giữ nguyên dinh dưỡng.")
				.createdAt(now)
				.updatedAt(now)
				.publishedAt(now.minusHours(2))
				.build());

		// 2. RECIPE with Vietnamese JSON payload
		RecipeData saladRecipe = RecipeData.builder()
				.servings(2)
				.prepTimeMinutes(10)
				.cookTimeMinutes(0)
				.ingredients(List.of(
						"200g xà lách hữu cơ",
						"150g cà chua bi",
						"100g dưa leo",
						"2 thìa dầu olive"
				))
				.instructions(List.of(
						"Rửa sạch rau củ.",
						"Cắt nguyên liệu thành miếng vừa ăn.",
						"Trộn đều với dầu olive và gia vị."
				))
				.build();

		BlogPost recipe = blogPostRepository.save(BlogPost.builder()
				.author(author)
				.category(recipeCategory)
				.title("Salad xà lách cà chua bi dầu olive")
				.slug("salad-xa-lach-ca-chua-bi-" + UUID.randomUUID().toString().substring(0, 6))
				.excerpt("Món salad thanh mát chế biến trong 10 phút.")
				.content("Món khai vị giàu chất xơ phù hợp bữa trưa nhẹ nhàng.")
				.coverImageUrl("/images/blog/salad.jpg")
				.coverImageAlt("Đĩa salad xà lách cà chua bi tươi")
				.postType(BlogPostType.RECIPE)
				.recipeData(saladRecipe)
				.status(BlogPostStatus.PUBLISHED)
				.createdAt(now)
				.updatedAt(now)
				.publishedAt(now.minusHours(1))
				.build());

		// 3. RECIPE DRAFT with recipe_data = NULL (allowed for DRAFT)
		BlogPost recipeDraft = blogPostRepository.save(BlogPost.builder()
				.author(author)
				.category(recipeCategory)
				.title("Sinh tố dâu tây Đà Lạt (Bản nháp)")
				.slug("sinh-to-dau-tay-nhap-" + UUID.randomUUID().toString().substring(0, 6))
				.content("Đang hoàn thiện công thức.")
				.postType(BlogPostType.RECIPE)
				.recipeData(null)
				.status(BlogPostStatus.DRAFT)
				.createdAt(now)
				.updatedAt(now)
				.build());

		entityManager.flush();
		entityManager.clear();

		BlogPost reloadedArticle = blogPostRepository.findById(article.getId()).orElseThrow();
		assertThat(reloadedArticle.getPostType()).isEqualTo(BlogPostType.ARTICLE);
		assertThat(reloadedArticle.getRecipeData()).isNull();

		BlogPost reloadedRecipe = blogPostRepository.findById(recipe.getId()).orElseThrow();
		assertThat(reloadedRecipe.getPostType()).isEqualTo(BlogPostType.RECIPE);
		assertThat(reloadedRecipe.getRecipeData()).isNotNull();
		assertThat(reloadedRecipe.getRecipeData().getServings()).isEqualTo(2);
		assertThat(reloadedRecipe.getRecipeData().getPrepTimeMinutes()).isEqualTo(10);
		assertThat(reloadedRecipe.getRecipeData().getCookTimeMinutes()).isZero();
		assertThat(reloadedRecipe.getRecipeData().totalTimeMinutes()).isEqualTo(10);
		assertThat(reloadedRecipe.getRecipeData().getIngredients())
				.containsExactly("200g xà lách hữu cơ", "150g cà chua bi", "100g dưa leo", "2 thìa dầu olive");
		assertThat(reloadedRecipe.getRecipeData().getInstructions())
				.containsExactly("Rửa sạch rau củ.", "Cắt nguyên liệu thành miếng vừa ăn.", "Trộn đều với dầu olive và gia vị.");

		BlogPost reloadedDraft = blogPostRepository.findById(recipeDraft.getId()).orElseThrow();
		assertThat(reloadedDraft.getStatus()).isEqualTo(BlogPostStatus.DRAFT);
		assertThat(reloadedDraft.getRecipeData()).isNull();
	}

	@Test
	void uniqueSlugAndUniquePostProductConstraintsAreEnforced() {
		// Duplicate category slug
		assertThatThrownBy(() -> {
			blogCategoryRepository.saveAndFlush(BlogCategory.builder()
					.name("Trùng slug")
					.slug(recipeCategory.getSlug())
					.active(true)
					.createdAt(now)
					.updatedAt(now)
					.build());
		}).isInstanceOf(DataIntegrityViolationException.class);
		entityManager.clear();

		// Duplicate post slug
		String sharedSlug = "bai-viet-duy-nhat-" + UUID.randomUUID().toString().substring(0, 6);
		BlogPost firstPost = blogPostRepository.saveAndFlush(buildPost(sharedSlug, recipeCategory, BlogPostStatus.DRAFT, null));
		assertThat(blogPostRepository.existsBySlugIgnoreCase(sharedSlug.toUpperCase())).isTrue();
		assertThat(blogPostRepository.existsBySlugIgnoreCaseAndIdNot(sharedSlug, firstPost.getId())).isFalse();

		assertThatThrownBy(() -> {
			blogPostRepository.saveAndFlush(buildPost(sharedSlug, recipeCategory, BlogPostStatus.DRAFT, null));
		}).isInstanceOf(DataIntegrityViolationException.class);
		entityManager.clear();

		// Duplicate (post_id, product_id) link
		BlogPost post = blogPostRepository.findById(firstPost.getId()).orElseThrow();
		Product prod = productRepository.findById(lettuce.getId()).orElseThrow();
		blogPostProductRepository.saveAndFlush(BlogPostProduct.builder()
				.post(post)
				.product(prod)
				.displayOrder(1)
				.build());

		assertThatThrownBy(() -> {
			blogPostProductRepository.saveAndFlush(BlogPostProduct.builder()
					.post(post)
					.product(prod)
					.displayOrder(2)
					.build());
		}).isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void publicQueriesHideDraftArchivedAndFuturePostsWithStableOrdering() {
		String sfx = UUID.randomUUID().toString().substring(0, 6);
		LocalDateTime t1 = now.minusDays(2);
		LocalDateTime t2 = now.minusDays(1);

		BlogPost oldestPub = blogPostRepository.save(buildPost("pub-old-" + sfx, recipeCategory, BlogPostStatus.PUBLISHED, t1));
		BlogPost sameTimeA = blogPostRepository.save(buildPost("pub-a-" + sfx, recipeCategory, BlogPostStatus.PUBLISHED, t2));
		BlogPost sameTimeB = blogPostRepository.save(buildPost("pub-b-" + sfx, guideCategory, BlogPostStatus.PUBLISHED, t2));
		BlogPost draft = blogPostRepository.save(buildPost("draft-" + sfx, recipeCategory, BlogPostStatus.DRAFT, null));
		BlogPost archived = blogPostRepository.save(buildPost("archived-" + sfx, recipeCategory, BlogPostStatus.ARCHIVED, t1));
		BlogPost futurePub = blogPostRepository.save(buildPost("future-" + sfx, recipeCategory, BlogPostStatus.PUBLISHED, now.plusDays(1)));
		BlogPost nullDatePub = blogPostRepository.save(buildPost("null-date-" + sfx, recipeCategory, BlogPostStatus.PUBLISHED, null));
		entityManager.flush();

		// Public slug lookup rejects DRAFT, ARCHIVED, future, and null publishedAt
		assertThat(blogPostRepository.findPublicBySlug(sameTimeA.getSlug(), BlogPostStatus.PUBLISHED, now)).isPresent();
		assertThat(blogPostRepository.findPublicBySlug(draft.getSlug(), BlogPostStatus.PUBLISHED, now)).isEmpty();
		assertThat(blogPostRepository.findPublicBySlug(archived.getSlug(), BlogPostStatus.PUBLISHED, now)).isEmpty();
		assertThat(blogPostRepository.findPublicBySlug(futurePub.getSlug(), BlogPostStatus.PUBLISHED, now)).isEmpty();
		assertThat(blogPostRepository.findPublicBySlug(nullDatePub.getSlug(), BlogPostStatus.PUBLISHED, now)).isEmpty();

		// Public paginated list: stable sort publishedAt DESC, id DESC
		Page<BlogPost> allPublic = blogPostRepository.findPublicPosts(
				BlogPostStatus.PUBLISHED, now, null, null, PageRequest.of(0, 10));
		assertThat(allPublic.getContent())
				.extracting(BlogPost::getId)
				.containsExactly(sameTimeB.getId(), sameTimeA.getId(), oldestPub.getId());

		// Filter by category
		Page<BlogPost> recipeCatPage = blogPostRepository.findPublicPosts(
				BlogPostStatus.PUBLISHED, now, recipeCategory.getId(), null, PageRequest.of(0, 10));
		assertThat(recipeCatPage.getContent())
				.extracting(BlogPost::getId)
				.containsExactly(sameTimeA.getId(), oldestPub.getId());

		// Sitemap list excludes non-public posts
		assertThat(blogPostRepository.findAllPublicForSitemap(BlogPostStatus.PUBLISHED, now))
				.extracting(BlogPost::getId)
				.containsExactly(sameTimeB.getId(), sameTimeA.getId(), oldestPub.getId());
	}

	@Test
	void relatedProductsRespectDisplayOrderReverseLookupAndNoCascadeDelete() {
		String sfx = UUID.randomUUID().toString().substring(0, 6);
		BlogPost pubPost = blogPostRepository.save(buildPost("rel-pub-" + sfx, recipeCategory, BlogPostStatus.PUBLISHED, now.minusHours(3)));
		BlogPost draftPost = blogPostRepository.save(buildPost("rel-draft-" + sfx, recipeCategory, BlogPostStatus.DRAFT, null));

		// Link 3 products with out-of-order displayOrder (and tie on displayOrder = 2)
		BlogPostProduct linkC = blogPostProductRepository.save(BlogPostProduct.builder()
				.post(pubPost).product(cucumber).displayOrder(2).build());
		BlogPostProduct linkA = blogPostProductRepository.save(BlogPostProduct.builder()
				.post(pubPost).product(lettuce).displayOrder(1).build());
		BlogPostProduct linkB = blogPostProductRepository.save(BlogPostProduct.builder()
				.post(pubPost).product(tomato).displayOrder(2).build());
		blogPostProductRepository.save(BlogPostProduct.builder()
				.post(draftPost).product(lettuce).displayOrder(1).build());
		entityManager.flush();
		entityManager.clear();

		// Ordered by display_order ASC, id ASC -> lettuce (1), cucumber (2, lower id), tomato (2, higher id)
		List<BlogPostProduct> ordered = blogPostProductRepository.findByPostIdWithProductOrdered(pubPost.getId());
		assertThat(ordered).extracting(bpp -> bpp.getProduct().getId())
				.containsExactly(lettuce.getId(), cucumber.getId(), tomato.getId());
		assertThat(ordered).extracting(BlogPostProduct::getId)
				.containsExactly(linkA.getId(), linkC.getId(), linkB.getId());

		// Reverse lookup by product_id returns only PUBLISHED posts
		List<BlogPost> postsForLettuce = blogPostRepository.findPublicPostsByProductId(
				lettuce.getId(), BlogPostStatus.PUBLISHED, now);
		assertThat(postsForLettuce).extracting(BlogPost::getId).containsExactly(pubPost.getId());

		// Deleting a link must NOT delete the post or the product
		blogPostProductRepository.deleteByPostIdAndProductId(pubPost.getId(), cucumber.getId());
		entityManager.flush();
		assertThat(blogPostRepository.findById(pubPost.getId())).isPresent();
		assertThat(productRepository.findById(cucumber.getId())).isPresent();

		// Deleting all links and then deleting post must NOT cascade-delete User or BlogCategory
		blogPostProductRepository.deleteByPostId(pubPost.getId());
		blogPostRepository.deleteById(pubPost.getId());
		entityManager.flush();
		assertThat(userRepository.findById(author.getId())).isPresent();
		assertThat(blogCategoryRepository.findById(recipeCategory.getId())).isPresent();
		assertThat(productRepository.findById(lettuce.getId())).isPresent();

		// Deleting a BlogCategory still referenced by draftPost must fail FK constraint (no orphan FK)
		assertThatThrownBy(() -> {
			blogCategoryRepository.deleteById(recipeCategory.getId());
			blogCategoryRepository.flush();
		}).isInstanceOf(DataIntegrityViolationException.class);
	}

	private Product saveProduct(Category category, String name, String slug) {
		return productRepository.save(Product.builder()
				.category(category)
				.name(name)
				.slug(slug)
				.deliveryGroup(DeliveryGroup.FRESH)
				.status(ProductStatus.ACTIVE)
				.featured(false)
				.createdAt(now)
				.updatedAt(now)
				.build());
	}

	private BlogPost buildPost(String slug, BlogCategory category, BlogPostStatus status, LocalDateTime publishedAt) {
		return BlogPost.builder()
				.author(author)
				.category(category)
				.title("Tiêu đề " + slug)
				.slug(slug)
				.content("Nội dung bài viết " + slug)
				.postType(BlogPostType.ARTICLE)
				.status(status)
				.createdAt(now)
				.updatedAt(now)
				.publishedAt(publishedAt)
				.build();
	}
}
