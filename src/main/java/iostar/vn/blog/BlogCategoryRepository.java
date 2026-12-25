package iostar.vn.blog;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BlogCategoryRepository extends JpaRepository<BlogCategory, Long> {

	Optional<BlogCategory> findBySlug(String slug);

	boolean existsBySlugIgnoreCase(String slug);

	boolean existsBySlugIgnoreCaseAndIdNot(String slug, Long id);

	List<BlogCategory> findByActiveTrueOrderByNameAsc();

	List<BlogCategory> findAllByOrderByNameAsc();
}
