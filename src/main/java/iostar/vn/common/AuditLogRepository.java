package iostar.vn.common;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

	List<AuditLog> findByModuleOrderByCreatedAtDesc(String module);

	List<AuditLog> findTop100ByOrderByCreatedAtDesc();

	@Query("""
			SELECT a.module, COUNT(a.id)
			FROM AuditLog a
			WHERE a.createdAt >= :start
			  AND a.createdAt < :endExclusive
			GROUP BY a.module
			ORDER BY COUNT(a.id) DESC
			""")
	List<Object[]> countByModuleBetween(
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive
	);

	@Query("""
			SELECT a.severity, COUNT(a.id)
			FROM AuditLog a
			WHERE a.createdAt >= :start
			  AND a.createdAt < :endExclusive
			GROUP BY a.severity
			""")
	List<Object[]> countBySeverityBetween(
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive
	);

	@Query("""
			SELECT a
			FROM AuditLog a
			WHERE a.createdAt >= :start
			  AND a.createdAt < :endExclusive
			  AND (:module IS NULL OR LOWER(a.module) = LOWER(:module))
			  AND (:severity IS NULL OR a.severity = :severity)
			ORDER BY a.createdAt DESC, a.id DESC
			""")
	List<AuditLog> findRecentFiltered(
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("module") String module,
			@Param("severity") AuditSeverity severity,
			Pageable pageable
	);

	@Query("SELECT DISTINCT a.module FROM AuditLog a ORDER BY a.module ASC")
	List<String> findDistinctModules();
}
