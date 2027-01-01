package iostar.vn.analytics;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface AnalyticsEventRepository extends JpaRepository<AnalyticsEvent, Long> {

	boolean existsByEventTypeAndOrderId(AnalyticsEventType eventType, Long orderId);

	boolean existsBySimulatedTrue();

	Optional<AnalyticsEvent> findFirstByEventTypeAndSessionIdAndOrderIdIsNullOrderByCreatedAtDescIdDesc(
			AnalyticsEventType eventType,
			String sessionId
	);

	Optional<AnalyticsEvent> findFirstByEventTypeAndOrderIdOrderByCreatedAtDescIdDesc(
			AnalyticsEventType eventType,
			Long orderId
	);

	@Query("""
			SELECT e FROM AnalyticsEvent e
			WHERE e.createdAt >= :start
			  AND e.createdAt < :endExclusive
			  AND (:utmSource IS NULL OR LOWER(e.utmSource) = LOWER(:utmSource))
			  AND (:simulated IS NULL OR e.simulated = :simulated)
			ORDER BY e.createdAt ASC, e.id ASC
			""")
	List<AnalyticsEvent> findFilteredEvents(
			@Param("start") LocalDateTime start,
			@Param("endExclusive") LocalDateTime endExclusive,
			@Param("utmSource") String utmSource,
			@Param("simulated") Boolean simulated
	);

	@Query("SELECT DISTINCT e.utmSource FROM AnalyticsEvent e ORDER BY e.utmSource ASC")
	List<String> findDistinctUtmSources();
}
