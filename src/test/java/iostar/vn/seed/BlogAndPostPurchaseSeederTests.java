package iostar.vn.seed;

import iostar.vn.blog.BlogCategoryRepository;
import iostar.vn.blog.BlogPostProductRepository;
import iostar.vn.blog.BlogPostRepository;
import iostar.vn.postpurchase.ComplaintBatchRepository;
import iostar.vn.postpurchase.OrderComplaintRepository;
import iostar.vn.postpurchase.ProductReviewRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
		"spring.datasource.url=jdbc:h2:mem:agritrace_blog_seed;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;TIME ZONE=+07:00"
})
@Transactional
class BlogAndPostPurchaseSeederTests {

	@Autowired
	private DataSeeder dataSeeder;
	@Autowired
	private BlogAndPostPurchaseSeeder blogAndPostPurchaseSeeder;
	@Autowired
	private BlogCategoryRepository blogCategoryRepository;
	@Autowired
	private BlogPostRepository blogPostRepository;
	@Autowired
	private BlogPostProductRepository blogPostProductRepository;
	@Autowired
	private ProductReviewRepository reviewRepository;
	@Autowired
	private OrderComplaintRepository complaintRepository;
	@Autowired
	private ComplaintBatchRepository complaintBatchRepository;

	@Test
	void seedIfEmptyPopulatesBlogReviewsComplaintsAndIsIdempotent() {
		dataSeeder.seedIfEmpty();
		blogAndPostPurchaseSeeder.seedIfEmpty();

		long catCount = blogCategoryRepository.count();
		long postCount = blogPostRepository.count();
		long postProductCount = blogPostProductRepository.count();
		long reviewCount = reviewRepository.count();
		long complaintCount = complaintRepository.count();
		long complaintBatchCount = complaintBatchRepository.count();

		assertThat(catCount).isEqualTo(4);
		assertThat(postCount).isEqualTo(6);
		assertThat(postProductCount).isGreaterThan(0);
		assertThat(reviewCount).isGreaterThanOrEqualTo(2);
		assertThat(complaintCount).isGreaterThanOrEqualTo(2);
		assertThat(complaintBatchCount).isGreaterThanOrEqualTo(complaintCount);

		// Calling again must be completely idempotent
		blogAndPostPurchaseSeeder.seedIfEmpty();
		assertThat(blogCategoryRepository.count()).isEqualTo(catCount);
		assertThat(blogPostRepository.count()).isEqualTo(postCount);
		assertThat(reviewRepository.count()).isEqualTo(reviewCount);
		assertThat(complaintRepository.count()).isEqualTo(complaintCount);
	}
}
