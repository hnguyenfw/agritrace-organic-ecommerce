package iostar.vn.postpurchase;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ProductReviewRepository extends JpaRepository<ProductReview, Long> {

	boolean existsByCustomerIdAndProductId(Long customerId, Long productId);

	Optional<ProductReview> findByCustomerIdAndProductId(Long customerId, Long productId);

	Page<ProductReview> findByProductIdAndStatusOrderByCreatedAtDesc(
			Long productId,
			ReviewStatus status,
			Pageable pageable
	);

	Page<ProductReview> findByProductIdOrderByCreatedAtDesc(Long productId, Pageable pageable);

	List<ProductReview> findByCustomerIdOrderByCreatedAtDesc(Long customerId);

	List<ProductReview> findByCustomerIdAndStatusInOrderByCreatedAtDesc(
			Long customerId,
			Collection<ReviewStatus> statuses
	);

	Page<ProductReview> findByStatusOrderByCreatedAtDesc(ReviewStatus status, Pageable pageable);

	Page<ProductReview> findAllByOrderByCreatedAtDesc(Pageable pageable);

	long countByProductIdAndStatus(Long productId, ReviewStatus status);

	@Query("""
			select avg(r.rating)
			from ProductReview r
			where r.product.id = :productId
			  and r.status = :status
			""")
	Double findAverageRatingByProductIdAndStatus(
			@Param("productId") Long productId,
			@Param("status") ReviewStatus status
	);
}
