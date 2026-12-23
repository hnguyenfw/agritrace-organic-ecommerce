package iostar.vn.common;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

	List<AuditLog> findByModuleOrderByCreatedAtDesc(String module);

	List<AuditLog> findTop100ByOrderByCreatedAtDesc();

	@Query("""
			SELECT a
			FROM AuditLog a
			WHERE (:start IS NULL OR a.createdAt >= :start)
			  AND (:endExclusive IS NULL OR a.createdAt < :endExclusive)
			  AND (:module IS NULL OR LOWER(a.module) = LOWER(:module))
			  AND (:action IS NULL OR LOWER(a.action) LIKE LOWER(CONCAT('%', :action, '%')))
			  AND (:actorEmail IS NULL OR LOWER(COALESCE(a.actorEmail, '')) LIKE LOWER(CONCAT('%', :actorEmail, '%')))
			  AND (:actorUserId IS NULL OR a.actorUserId = :actorUserId)
			  AND (:severity IS NULL OR a.severity = :severity)
			  AND (:filterByActions = false OR a.action IN :actions)
			  AND (:keyword IS NULL
			       OR LOWER(COALESCE(a.targetRef, '')) LIKE LOWER(CONCAT('%', :keyword, '%'))
			       OR LOWER(COALESCE(a.details, '')) LIKE LOWER(CONCAT('%', :keyword, '%')))
			ORDER BY a.createdAt DESC, a.id DESC
			""")
	Page<AuditLog> search(
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("module") String module,
			@Param("action") String action,
			@Param("actorEmail") String actorEmail,
			@Param("actorUserId") Long actorUserId,
			@Param("severity") AuditSeverity severity,
			@Param("filterByActions") boolean filterByActions,
			@Param("actions") Collection<String> actions,
			@Param("keyword") String keyword,
			Pageable pageable
	);

	@Query("""
			SELECT a.module, COUNT(a.id)
			FROM AuditLog a
			WHERE (:start IS NULL OR a.createdAt >= :start)
			  AND (:endExclusive IS NULL OR a.createdAt < :endExclusive)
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
			WHERE (:start IS NULL OR a.createdAt >= :start)
			  AND (:endExclusive IS NULL OR a.createdAt < :endExclusive)
			GROUP BY a.severity
			""")
	List<Object[]> countBySeverityBetween(
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive
	);

	@Query("""
			SELECT COUNT(a.id)
			FROM AuditLog a
			WHERE a.action IN :actions
			  AND (:start IS NULL OR a.createdAt >= :start)
			  AND (:endExclusive IS NULL OR a.createdAt < :endExclusive)
			""")
	long countByActionInBetween(
			@Param("actions") Collection<String> actions,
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

	@Query("SELECT DISTINCT a.action FROM AuditLog a ORDER BY a.action ASC")
	List<String> findDistinctActions();
}
