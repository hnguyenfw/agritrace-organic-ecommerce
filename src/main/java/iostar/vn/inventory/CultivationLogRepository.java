package iostar.vn.inventory;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CultivationLogRepository extends JpaRepository<CultivationLog, Long> {

	List<CultivationLog> findByBatchIdOrderByActivityDateAscLogGroupIdAscVersionAsc(Long batchId);

	List<CultivationLog> findByBatchIdAndSupersededByIdIsNullOrderByActivityDateAscIdAsc(Long batchId);

	List<CultivationLog> findByLogGroupIdOrderByVersionAsc(String logGroupId);

	Optional<CultivationLog> findTopByLogGroupIdOrderByVersionDesc(String logGroupId);
}
