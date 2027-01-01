package iostar.vn.voucher;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.Optional;

public interface VoucherUsageRepository extends JpaRepository<VoucherUsage, Long> {

	Optional<VoucherUsage> findByOrderId(Long orderId);

	@Query("""
			SELECT COUNT(u) FROM VoucherUsage u
			WHERE u.voucher.id = :voucherId
			  AND u.userId = :userId
			  AND u.status IN :statuses
			""")
	long countByVoucherIdAndUserIdAndStatusIn(
			@Param("voucherId") Long voucherId,
			@Param("userId") Long userId,
			@Param("statuses") Collection<VoucherUsageStatus> statuses
	);
}
