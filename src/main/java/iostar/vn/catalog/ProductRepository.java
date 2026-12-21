package iostar.vn.catalog;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ProductRepository extends JpaRepository<Product, Long> {

	@Query("SELECT p FROM Product p JOIN FETCH p.category WHERE p.id = :id")
	Optional<Product> findByIdWithCategory(@Param("id") Long id);

	@Query("SELECT p FROM Product p JOIN FETCH p.category WHERE p.slug = :slug")
	Optional<Product> findBySlugWithCategory(@Param("slug") String slug);

	@Query("SELECT p FROM Product p JOIN FETCH p.category WHERE p.status = :status")
	List<Product> findByStatusWithCategory(@Param("status") ProductStatus status);

	@Query("SELECT p FROM Product p JOIN FETCH p.category ORDER BY p.createdAt DESC, p.id DESC")
	List<Product> findAllWithCategory();

	boolean existsBySlug(String slug);

	boolean existsBySlugAndIdNot(String slug, Long id);
}
