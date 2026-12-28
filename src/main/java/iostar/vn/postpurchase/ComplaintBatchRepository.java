package iostar.vn.postpurchase;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ComplaintBatchRepository extends JpaRepository<ComplaintBatch, ComplaintBatchId> {

	@Query("""
			select cb
			from ComplaintBatch cb
			join fetch cb.allocation a
			join fetch a.batch b
			where cb.complaint.id = :complaintId
			order by a.id asc
			""")
	List<ComplaintBatch> findByComplaintIdWithAllocationAndBatch(@Param("complaintId") Long complaintId);

	List<ComplaintBatch> findByAllocationId(Long allocationId);

	long countByComplaintId(Long complaintId);
}
