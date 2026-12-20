package iostar.vn.common;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

	List<AuditLog> findByModuleOrderByCreatedAtDesc(String module);

	List<AuditLog> findTop100ByOrderByCreatedAtDesc();
}
