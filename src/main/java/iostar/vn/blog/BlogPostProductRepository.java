package iostar.vn.blog;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface BlogPostProductRepository extends JpaRepository<BlogPostProduct, Long> {

	@Query("""
			SELECT bpp FROM BlogPostProduct bpp
			JOIN FETCH bpp.product
			WHERE bpp.post.id = :postId
			ORDER BY bpp.displayOrder ASC, bpp.id ASC
			""")
	List<BlogPostProduct> findByPostIdWithProductOrdered(@Param("postId") Long postId);

	List<BlogPostProduct> findByProductIdOrderByIdAsc(Long productId);

	boolean existsByPostIdAndProductId(Long postId, Long productId);

	boolean existsByProductId(Long productId);

	void deleteByPostIdAndProductId(Long postId, Long productId);

	void deleteByPostId(Long postId);
}
