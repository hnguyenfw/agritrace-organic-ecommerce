package iostar.vn.farm;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface FarmRepository extends JpaRepository<Farm, Long> {

	Optional<Farm> findByCode(String code);

	boolean existsByCode(String code);

	boolean existsByCodeAndIdNot(String code, Long id);

	List<Farm> findByActiveTrueOrderByNameAsc();

	List<Farm> findAllByOrderByNameAsc();
}
