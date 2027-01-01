package iostar.vn.voucher;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface VoucherRepository extends JpaRepository<Voucher, Long> {

	Optional<Voucher> findByCodeIgnoreCase(String code);

	boolean existsByCodeIgnoreCase(String code);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT v FROM Voucher v WHERE UPPER(v.code) = UPPER(:code)")
	Optional<Voucher> findByCodeIgnoreCaseForUpdate(@Param("code") String code);

	@Query("""
			SELECT v FROM Voucher v
			WHERE v.active = true
			  AND v.startAt <= :now
			  AND v.endAt >= :now
			  AND v.usedCount < v.totalQuota
			ORDER BY v.endAt ASC, v.id ASC
			""")
	List<Voucher> findAllCurrentlyAvailable(@Param("now") LocalDateTime now);
}
