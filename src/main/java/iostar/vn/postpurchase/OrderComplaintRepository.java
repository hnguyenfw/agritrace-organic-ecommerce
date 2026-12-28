package iostar.vn.postpurchase;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface OrderComplaintRepository extends JpaRepository<OrderComplaint, Long> {

	Optional<OrderComplaint> findByComplaintCode(String complaintCode);

	boolean existsByComplaintCode(String complaintCode);

	boolean existsByOrderItemIdAndStatusIn(Long orderItemId, Collection<ComplaintStatus> statuses);

	List<OrderComplaint> findByOrderItemIdOrderByCreatedAtDesc(Long orderItemId);

	@Query("""
			select c
			from OrderComplaint c
			join fetch c.orderItem oi
			join fetch oi.order o
			where o.user.id = :customerId
			order by c.createdAt desc
			""")
	List<OrderComplaint> findByCustomerIdWithOrderItem(@Param("customerId") Long customerId);

	Page<OrderComplaint> findByOrderItemOrderUserIdOrderByCreatedAtDesc(Long customerId, Pageable pageable);

	List<OrderComplaint> findByOrderItemOrderIdOrderByCreatedAtDesc(Long orderId);

	Page<OrderComplaint> findByStatusOrderByCreatedAtDesc(ComplaintStatus status, Pageable pageable);

	Page<OrderComplaint> findAllByOrderByCreatedAtDesc(Pageable pageable);
}
