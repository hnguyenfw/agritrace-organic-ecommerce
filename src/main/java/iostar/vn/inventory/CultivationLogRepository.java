package iostar.vn.inventory;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CultivationLogRepository extends JpaRepository<CultivationLog, Long> {

	List<CultivationLog> findByBatchIdOrderByActivityDateAscLogGroupIdAscVersionAsc(Long batchId);

	List<CultivationLog> findByBatchIdAndSupersededByIdIsNullOrderByActivityDateAscIdAsc(Long batchId);

	List<CultivationLog> findByLogGroupIdOrderByVersionAsc(String logGroupId);

	Optional<CultivationLog> findTopByLogGroupIdOrderByVersionDesc(String logGroupId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT c FROM CultivationLog c WHERE c.id = :id")
	Optional<CultivationLog> findByIdForUpdate(@Param("id") Long id);
}
