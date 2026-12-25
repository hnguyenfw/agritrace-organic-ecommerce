package iostar.vn.blog;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface BlogPostRepository extends JpaRepository<BlogPost, Long> {

	Optional<BlogPost> findBySlug(String slug);

	boolean existsBySlugIgnoreCase(String slug);

	boolean existsBySlugIgnoreCaseAndIdNot(String slug, Long id);

	boolean existsByCategoryId(Long categoryId);

	boolean existsByAuthorId(Long authorId);

	@Query("""
			SELECT p FROM BlogPost p
			JOIN FETCH p.category
			JOIN FETCH p.author
			WHERE p.slug = :slug
			  AND p.status = :publishedStatus
			  AND p.publishedAt IS NOT NULL
			  AND p.publishedAt <= :now
			""")
	Optional<BlogPost> findPublicBySlug(
			@Param("slug") String slug,
			@Param("publishedStatus") BlogPostStatus publishedStatus,
			@Param("now") LocalDateTime now
	);

	@Query("""
			SELECT p FROM BlogPost p
			WHERE p.status = :publishedStatus
			  AND p.publishedAt IS NOT NULL
			  AND p.publishedAt <= :now
			  AND (:categoryId IS NULL OR p.category.id = :categoryId)
			  AND (:postType IS NULL OR p.postType = :postType)
			ORDER BY p.publishedAt DESC, p.id DESC
			""")
	Page<BlogPost> findPublicPosts(
			@Param("publishedStatus") BlogPostStatus publishedStatus,
			@Param("now") LocalDateTime now,
			@Param("categoryId") Long categoryId,
			@Param("postType") BlogPostType postType,
			Pageable pageable
	);

	@Query("""
			SELECT p FROM BlogPost p
			WHERE (:status IS NULL OR p.status = :status)
			  AND (:categoryId IS NULL OR p.category.id = :categoryId)
			  AND (:postType IS NULL OR p.postType = :postType)
			ORDER BY p.updatedAt DESC, p.id DESC
			""")
	Page<BlogPost> findByFilters(
			@Param("status") BlogPostStatus status,
			@Param("categoryId") Long categoryId,
			@Param("postType") BlogPostType postType,
			Pageable pageable
	);

	@Query("""
			SELECT p FROM BlogPost p
			WHERE p.status = :publishedStatus
			  AND p.publishedAt IS NOT NULL
			  AND p.publishedAt <= :now
			ORDER BY p.publishedAt DESC, p.id DESC
			""")
	List<BlogPost> findAllPublicForSitemap(
			@Param("publishedStatus") BlogPostStatus publishedStatus,
			@Param("now") LocalDateTime now
	);

	@Query("""
			SELECT DISTINCT p FROM BlogPost p
			JOIN BlogPostProduct bpp ON bpp.post = p
			WHERE bpp.product.id = :productId
			  AND p.status = :publishedStatus
			  AND p.publishedAt IS NOT NULL
			  AND p.publishedAt <= :now
			ORDER BY p.publishedAt DESC, p.id DESC
			""")
	List<BlogPost> findPublicPostsByProductId(
			@Param("productId") Long productId,
			@Param("publishedStatus") BlogPostStatus publishedStatus,
			@Param("now") LocalDateTime now
	);
}
