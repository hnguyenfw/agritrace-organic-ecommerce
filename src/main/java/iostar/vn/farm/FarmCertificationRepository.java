package iostar.vn.farm;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface FarmCertificationRepository extends JpaRepository<FarmCertification, Long> {

	@Query("""
			SELECT DISTINCT c FROM FarmCertification c
			LEFT JOIN FETCH c.scopedCategories
			LEFT JOIN FETCH c.scopedProducts
			WHERE c.farm.id = :farmId
			ORDER BY c.expiryDate DESC, c.id DESC
			""")
	List<FarmCertification> findByFarmIdWithScopes(@Param("farmId") Long farmId);

	@Query("""
			SELECT DISTINCT c FROM FarmCertification c
			LEFT JOIN FETCH c.scopedCategories
			LEFT JOIN FETCH c.scopedProducts
			WHERE c.farm.id = :farmId AND c.status = :status
			ORDER BY c.expiryDate DESC, c.id DESC
			""")
	List<FarmCertification> findByFarmIdAndStatusWithScopes(
			@Param("farmId") Long farmId,
			@Param("status") CertificationStatus status
	);

	@Query("""
			SELECT DISTINCT c FROM FarmCertification c
			LEFT JOIN FETCH c.scopedCategories
			LEFT JOIN FETCH c.scopedProducts
			WHERE c.id = :id
			""")
	Optional<FarmCertification> findByIdWithScopes(@Param("id") Long id);
}
